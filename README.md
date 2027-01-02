# EventEase

EventEase is an event discovery and ticket-booking web application. Users can browse published events, see ticket availability, create bookings, simulate payment, and manage their bookings. Administrators manage venues, events, ticket types, and (when Gemini embeddings are enabled) approved assistant knowledge documents.

This README describes the checked-in implementation. See the [project story](docs/PROJECT_STORY.md) for the end-to-end architecture and workflows, and the [runtime validation report](runtime-validation-report.md) for what has and has not been exercised.

## Architecture

```mermaid
flowchart LR
  UI[React + Vite browser] -->|auth, venues, bookings, payments, AI| API[Main Spring Boot API :8080]
  UI -->|events and ticket catalog| ES[Event Service :8082]
  API -->|bounded-time catalog reads| ES
  API --> DB[(Shared MySQL schema)]
  ES --> DB
  API --> REDIS[(Redis: venue cache and rate limits)]
  ES --> REDIS
  API -.->|asynchronous domain events| KAFKA[Kafka]
  API -.->|optional chat and embeddings| GEMINI[Google Gemini]
```

EventEase has two independently runnable Spring Boot processes, but they share one MySQL schema. The Event Service owns event and ticket-catalog writes. The main API owns users, venues, bookings, payments, and the `ticket_inventory` reservation counter. This is not a set of independently persisted microservices and there is no API gateway in this repository. The shared schema is an intentional current boundary and a remaining coupling.

| Component | Responsibility |
|---|---|
| React frontend | Registration/login, event discovery/details, booking and payment UI, booking history/cancellation, assistant chat, and admin screens |
| Main Spring Boot API | JWT authentication, venue APIs, booking/payment workflows, inventory transactions, assistant and knowledge APIs, rate limiting, and Kafka publishing/consumption |
| Event Service | Event search and details, ticket-type availability, and administrator catalog CRUD |
| MySQL | Shared durable records for users, venues, events, ticket types, bookings/items, payments, reservation counters, and optional AI knowledge chunks |
| Redis | Shared rolling-window rate limiting in both APIs; venue read-through cache in the main API |
| Kafka | Asynchronous booking-created, booking-cancelled, and payment-processed messages |
| Gemini | Optional Spring AI chat and text-embedding provider |

## Technology

- **Backend:** Java 21, Spring Boot 3.5.16, Spring MVC, Spring Security, Spring Data JPA/Hibernate, Bean Validation, JJWT, MySQL Connector/J, Resilience4j, Actuator, Micrometer/Prometheus, Springdoc OpenAPI, Spring Kafka, Spring Data Redis, and optional Spring AI Google GenAI.
- **Frontend:** React 19, TypeScript 6, React Router 7, Vite 8, Tailwind CSS 4, Axios, date-fns, and Lucide React.
- **Local infrastructure:** MySQL 8, Redis 7, Kafka with ZooKeeper, and Docker Compose.

These versions and integrations are taken from the Maven/npm manifests and Compose configuration. There is no CI workflow under `.github/workflows`.

## Features and workflows

- **Accounts and authorization:** public registration and login issue signed JWTs. Both APIs validate the same signing secret and role claim. Booking operations check owner/admin access; catalog writes and knowledge ingestion require an administrator.
- **Event catalog:** public search is paginated and supports title, category, city, status, date, page, page size, and sort criteria. Non-admin search is restricted to published events. Administrators create, update, and delete events and ticket types. Venue management is provided by the main API.
- **Ticket availability:** the Event Service reports `total_quantity - reserved_quantity` from the shared reservation table. The legacy `ticket_types.available_quantity` field remains for schema compatibility; it is not the live reservation counter.
- **Booking:** the main API validates event/ticket ownership, computes totals from persisted ticket prices, reserves inventory, and creates a `PENDING_PAYMENT` booking. Users can read paginated booking history/details and cancel their own bookings; administrators can act on bookings as authorized by the service.
- **Payment and refund:** `MockRazorpayService` simulates latency and random success/decline. A successful result confirms the booking; a failed result cancels it and releases inventory. A refund is a separate simulated operation for a cancelled booking with a successful payment. No real payment provider or money movement is implemented.
- **Assistant:** when configured, the Gemini-backed assistant has live tools for published-event search, ticket availability, and the authenticated user's recent bookings. Administrators can upsert/delete approved knowledge documents. The app embeds chunks, stores vectors as JSON in MySQL, filters by embedding profile, and cosine-ranks candidates in application memory. Retrieved documents are references for general knowledge, not a source of live prices, inventory, or booking state.

## Backend safeguards and data access

- **Paginated event search:** the Event Service repository uses `@EntityGraph(attributePaths = "venue")` on its specification-based page query. This fetches the lazy to-one venue for the selected page without making the relationship globally eager or fetching a collection.
- **Booking-history batch fetching:** the main application configures Hibernate `default_batch_fetch_size` to `32`. Relationships stay lazy; Hibernate groups eligible loads instead of issuing one query for each related item.
- **Inventory concurrency:** booking reservation is a conditional MySQL `UPDATE` that increments `reserved_quantity` only if the new total does not exceed `ticket_types.total_quantity`. The update runs inside the booking transaction, so competing reservations cannot both claim the same remaining quantity. Release is also guarded against decrementing below zero.
- **Booking idempotency:** the server scopes a request key to the user, event, and requested ticket quantities and handles concurrent unique-key collisions by looking up the persisted booking. The browser creates and reuses a random key while the event-details page remains mounted; it does not persist the key across reloads. If a caller omits a key, the server generates a new one, so a later independent request cannot be recognized as the same intent.
- **Cancellation and payment locking:** booking cancellation and payment initiation acquire a pessimistic write lock on the booking. Cancellation checks its state before releasing inventory, preventing duplicate cancellation attempts from releasing the same inventory twice.
- **JWT and seed-account safeguards:** both JWT consumers reject signing secrets shorter than 32 UTF-8 bytes. Admin seeding requires an explicit `ADMIN_PASSWORD` of at least 16 characters; there is no built-in default admin password.
- **Redis cache:** venue reads use Redis caches with 30-minute TTLs and mutation-driven eviction. Event search is not cached.
- **Redis rate limiting:** both APIs use an atomic Redis Lua rolling-window check. Limits are categorized/configurable; limited requests fail closed with `503` when Redis is unavailable, and throttled responses include `Retry-After`. Forwarded client IPs are considered only for configured trusted proxies.
- **Kafka:** booking/payment messages are sent asynchronously using the booking reference as the key. If Kafka is disabled or its template is unavailable, Spring's in-process event publisher is used. Current Kafka consumers only log receipt; they do not send email/SMS. There is no transactional outbox, consumer deduplication, or durable retry guarantee.
- **Retries/circuit breakers:** Resilience4j protects the mock payment and Event Service catalog client. The configured retry behavior applies to transient exceptions; a normal simulated payment decline is a result and does not trigger a retry.

## Measured query-count benchmarks

The checked-in PowerShell harness compared the baseline and optimized Git revisions using isolated MySQL fixtures. It exercised two event-search pages and booking-history mapping over 100 bookings with distinct event/ticket associations. Exact workload and environment details are in the [benchmark report](docs/performance-benchmark-report.md) and [methodology](docs/performance/BENCHMARK_METHODOLOGY.md).

| Workload | Baseline | Optimized | Verified detail |
|---|---:|---:|---|
| Event search, 50 results/page | 52 prepared statements | 2 prepared statements | Venue SELECTs: 50 → 0; page size and total were checked across pages 0 and 1 |
| Booking history, 100 bookings | 303 prepared statements | 15 prepared statements | Entity fetches: 200 → 8; collection fetches: 100 → 4; batch size: 32 |

These are Hibernate prepared-statement/fetch counts for the synthetic workloads, not packet-level database round trips, production capacity, or an SLO. Latency was recorded but varied substantially between baseline invocations on a shared host, so no general latency percentage is claimed. A separate AI profile-filter experiment returned 110 rather than 1,000 fixture rows while preserving 100 exact profile matches; it is not part of the two-revision comparison.

- [Detailed benchmark report](docs/performance-benchmark-report.md)
- [Summary results](docs/performance/RESULTS.md)
- [Raw event/booking and latest AI benchmark CSV](docs/performance/results.csv)
- [Earlier standalone AI profile-filter CSV](docs/performance/knowledge-profile-filter-results.csv) — distinct from the latest full-harness AI measurements in [results.csv](docs/performance/results.csv)
- [Benchmark reproduction guide](docs/performance/REPRODUCING_BENCHMARKS.md)

Reproduce the event-search and booking-history comparison from PowerShell at the repository root:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1
```

The AI-only experiment is available with `-KnowledgeProfileOnly`. The harness creates isolated benchmark resources; read its cleanup and environment requirements before running it. No production-like concurrent load test has been completed.

## Configuration and running locally

### Prerequisites

- Java 21 and Maven 3.x
- Node.js **20.19+ or 22.12+** (Vite 8 requirement) and npm
- Docker Engine and Docker Compose v2 for the included MySQL, Redis, and Kafka infrastructure

### Environment setup

Copy `.env.example` to `.env` and replace the placeholders before starting services:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

At minimum, configure:

- `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. The example uses `localhost:3307`, the host port for the Compose MySQL service. Change it if using a different local MySQL instance.
- `JWT_SECRET`: unique secret of at least 32 UTF-8 bytes, shared by both Spring applications.
- `ADMIN_PASSWORD`: at least 16 characters; used only when the seed administrator does not already exist.
- `REDIS_HOST`/`REDIS_PORT` and `KAFKA_BOOTSTRAP_SERVERS` for local services (defaults are localhost endpoints).
- Optional `GEMINI_API_KEY`, `AI_CHAT_MODEL`, and `AI_EMBEDDING_MODEL` to enable the assistant and knowledge ingestion.
- Optional `RATE_LIMIT_*`, `RAG_*`, `EVENT_SERVICE_*`, and `VITE_*` settings for rate limits, retrieval, service-client timeouts, and frontend API URLs.
- Other supported overrides include `ADMIN_EMAIL`/`ADMIN_NAME`, `JWT_EXPIRATION_MS`, `CORS_ALLOWED_ORIGINS`, `APP_KAFKA_ENABLED`, Redis password/TLS settings, and `PORT`/`SERVER_PORT`. See `application.yml`, `application-docker.yml`, and `event-service/src/main/resources/application.yml` for the exact bindings.

Keep `.env` private and do not commit secrets. The sample's MySQL password and JWT value are placeholders and must be replaced.

### Run the complete backend stack with Compose

Compose starts MySQL, Redis, ZooKeeper, Kafka, the main API, and Event Service. It does **not** start the React development server.

```powershell
docker compose up --build -d
docker compose ps
```

The main API is exposed at `http://localhost:8081`, Event Service at `http://localhost:8082`, MySQL at host port `3307`, Redis at `6379`, and Kafka at `9092`. MySQL data is stored in a named volume. The main API uses Hibernate `ddl-auto: update` and initializes/backfills `ticket_inventory`; Event Service uses `ddl-auto: validate` and expects the shared schema to exist.

### Run Spring services locally with Compose infrastructure

Start only infrastructure (Kafka's ZooKeeper dependency is started automatically):

```powershell
docker compose up -d mysql-db redis kafka
```

In each backend terminal, load the configured process environment from `.env` without printing values:

```powershell
Get-Content .env | ForEach-Object {
  if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
```

Start the main API first so it can create/update the schema and backfill inventory rows:

```powershell
mvn spring-boot:run
```

It listens on port `8080` by default. In a second terminal, load the same `.env` values and run:

```powershell
mvn -f event-service\pom.xml spring-boot:run
```

Event Service listens on port `8082`. Both processes must use the same database and JWT secret.

### Run the frontend

```powershell
Set-Location frontend
npm ci
npm run dev
```

Vite serves the app at `http://localhost:5173`. Development defaults target the local main API at `8080` and Event Service at `8082`. For the Compose main API instead, set `$env:VITE_API_BASE_URL = 'http://localhost:8081'` before `npm run dev`. The frontend stores the JWT in browser local storage; HttpOnly-cookie authentication is not implemented.

## Tests and verification

Run the available module checks from the repository root:

```powershell
mvn -DforkCount=0 test
mvn -f event-service\pom.xml test
Set-Location frontend
npm ci
npm run build
```

The first two commands run the unit/MVC-oriented JUnit suites. The separate benchmark harness runs its `*BenchmarkIT` workloads against disposable MySQL and is not part of the default Surefire suite. The frontend build runs TypeScript project compilation and the Vite production build. There is no browser E2E suite or automated CI workflow.

Compose syntax can be checked without starting containers; supply the three Compose-required values in the current PowerShell process:

```powershell
$env:JWT_SECRET = 'local-compose-validation-key-at-least-32-bytes'
$env:DB_PASSWORD = 'local-compose-validation-password'
$env:ADMIN_PASSWORD = 'local-compose-validation-password'
docker compose config --quiet
```

The [runtime validation report](runtime-validation-report.md) records the latest executed test counts and what remains unverified. Passing tests/builds or Compose parsing does not prove full-stack startup, live Gemini behavior, browser journeys, or production concurrency.

## Known limitations

- Payment, payment verification, and refunds are simulated; there is no real provider, webhook, or money movement.
- Kafka is best-effort and is not atomic with the database transaction. Consumers only log; no outbox, notification delivery, deduplication, or durable retry/dead-letter workflow is implemented.
- The two backend processes share a MySQL schema. There are no versioned database migration scripts; the main app updates the schema, and Event Service validates it.
- AI embeddings are stored as MySQL JSON and cosine-ranked in application memory. This is intended for a modest approved corpus, not high-volume vector search. Live business facts must come from application tools.
- Browser tokens are kept in local storage. A production deployment security model and HttpOnly-cookie flow are not implemented.
- Booking protections have focused unit-level coverage and query measurements, but no final concurrent-request stress test against production MySQL settings was run.
- No full Compose startup, live Redis/Kafka/Gemini integration verification, browser E2E suite, test-coverage report, or production-like load test is claimed.
- The `com.eventease.job` package contains standalone scheduling classes; no controller/service/runtime wiring or test evidence makes it an active EventEase workflow.

## Supporting documentation

- [PROJECT_STORY.md](docs/PROJECT_STORY.md) — verified architecture and end-to-end flows
- [Architecture reference](docs/ARCHITECTURE.md)
- [Design decisions](docs/DECISIONS.md)
- [Modernization roadmap](docs/UPGRADE_PLAN.md) — proposals, not implemented-feature claims
- [Performance benchmark report](docs/performance-benchmark-report.md)
- [Runtime validation report](runtime-validation-report.md)
