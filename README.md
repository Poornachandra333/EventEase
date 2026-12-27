# EventEase

EventEase is a microservices-based event booking application with a Spring Boot backend, a React frontend, and an AI assistant for event discovery and approved policy knowledge.

## 🏗 Architecture & Tech Stack

### Backend
- **Java 21 & Spring Boot 3**
- **Spring Security & JWT**: For authentication and Role-Based Access Control (RBAC).
- **MySQL & Spring Data JPA**: Primary data persistence.
- **Event Service**: A separately runnable Spring Boot application on port 8082 that owns event and ticket catalog writes.
- **Redis**: Caching layer for fast data retrieval.
- **Kafka**: Asynchronous booking-event publication; durable notification delivery is not yet guaranteed.
- **Redis-backed rate limiting**: Atomic rolling-window policies shared by the backend and Event Service.
- **Resilience4j**: Bounded retry and circuit-breaker protection for safe Event Service catalog reads.
- **Spring AI + Gemini**: Tool-assisted event discovery, live ticket lookups, and grounded retrieval over approved knowledge documents.
- **Actuator & Prometheus**: Observability and monitoring.
- **Swagger/OpenAPI**: API documentation.

### Service boundaries

```mermaid
flowchart LR
  UI[React and Vite] -->|catalog calls| ES[Event Service :8082]
  UI -->|login, bookings, payments, AI| API[Main Spring Boot API :8080]
  API -->|bounded-timeout GET| ES
  API --> DB[(MySQL)]
  ES --> DB
  API -->|atomic inventory reservation| INV[(ticket_inventory)]
  API --> R[(Redis: cache and shared limits)]
  ES --> R
  API --> K[Kafka notification topics]
```

The services temporarily share the existing MySQL schema to preserve data. Event Service owns writes to event and ticket metadata. The main backend owns bookings, payment transitions, and `ticket_inventory`; reservation updates remain conditional SQL statements in the booking transaction. Do not add a second writer for those tables or use RAG results as transactional truth.

### Frontend
- **React 19 & React Router**: SPA architecture and routing.
- **Vite**: Next-generation frontend tooling.
- **Tailwind CSS v4**: Utility-first styling for a beautiful, responsive UI.
- **Axios**: HTTP client for communicating with the backend APIs.
- **Lucide React**: Modern iconography.

## 🚀 Getting Started

### Prerequisites
- Java 21
- Node.js 18+
- Docker and Docker Compose
- Maven

### Environment Variables

Before starting the backend, copy `.env.example` to `.env` for Docker Compose, or export the variables in your shell. The following values are required or commonly customized:
- `GEMINI_API_KEY`: Optional for booking; required when enabling Gemini chat or embeddings.
- `AI_CHAT_MODEL`: Set to `google-genai` to enable Gemini chat (defaults to `none`).
- `AI_EMBEDDING_MODEL`: Set to `google-genai` to enable knowledge ingestion and retrieval (defaults to `none`).
- `JWT_SECRET`: Secret key for signing JWTs (required; use a unique value of at least 32 bytes).
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: MySQL connection details.
- `REDIS_HOST`, `REDIS_PORT`: Redis connection details.
- `KAFKA_BOOTSTRAP_SERVERS`: Kafka broker details.
- `RATE_LIMIT_*`: Shared request window and per-category request ceilings; see the rate-limit table below.
- `RAG_*`: Bounded document/chunk sizing, retrieval count, and minimum similarity threshold.

### Running with Docker Compose (Infrastructure)

Start the complete Dockerized backend and required infrastructure (MySQL, Redis, Kafka, Zookeeper, and the Event Service) using Docker Compose:

```bash
docker-compose up -d
```

The main application starts first and creates/backfills the booking-owned `ticket_inventory` table. The Event Service then starts against the same MySQL database. Existing `events`, `ticket_types`, and booking rows are retained; the old `ticket_types.available_quantity` column is preserved but no longer used as a live balance. The Event Service is the only service that writes event/ticket metadata. The main application is the only service that changes reservation counts.

Redis is required for API requests while distributed rate limiting is enabled; the filters fail closed with `503` if Redis is unavailable. Starting only MySQL does not make the app request-ready.

### Backend Setup

Maven does not load `.env` automatically. In each PowerShell terminal used to start a service, import the existing local `.env` into that process (values are not echoed):

```powershell
Get-Content .env | ForEach-Object {
  if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
```

Confirm `DB_NAME` and the database portion of `DB_URL` against the existing schema with an authorized database administrator before connecting. Both local applications default to `127.0.0.1:3306`; set the shared `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` in `.env`. Do not use a MySQL root account for application access.

1. Open a terminal in the root directory and import `.env` as shown above.
2. Run the main Spring Boot application using Maven:
   ```bash
   mvn spring-boot:run
   ```
3. The backend will start on `http://localhost:8080` in local Maven mode. Docker Compose exposes it at `http://localhost:8081`.
4. Swagger UI is available at `http://localhost:8080/swagger-ui.html`.

### Running the Event Service locally

The Event Service is an independent Spring Boot process, not a separate database. It requires the same verified MySQL schema and shared JWT signing secret. In a second terminal, import the same `.env` values, start the main backend first so its idempotent initializer can prepare `ticket_inventory`, and then start the Event Service:

```powershell
Get-Content .env | ForEach-Object {
  if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
```

```powershell
mvn -f event-service\pom.xml spring-boot:run
```

It listens at `http://localhost:8082`. Event and ticket endpoints keep their existing `/api/v1` paths and JSON formats. Public event/ticket reads and administrator-only catalog writes are protected by the same JWT claims and signing secret as the main backend.

### Frontend Setup

1. Navigate to the frontend directory:
   ```bash
   cd frontend
   ```
2. Install dependencies:
   ```bash
   npm install
   ```
3. Start the development server:
   ```bash
   npm run dev
   ```
4. The React application will be available at `http://localhost:5173`. During Vite development, the main backend defaults to `http://localhost:8080`; production builds retain `http://localhost:8081` for the Compose host mapping. Event and ticket calls use `VITE_EVENT_API_BASE_URL` (default `http://localhost:8082`):
   ```powershell
   npm run dev
   ```
   If overriding either URL, set `VITE_API_BASE_URL` or `VITE_EVENT_API_BASE_URL` in the frontend process environment before starting Vite.

## 🤖 AI Assistant Setup

The EventEase Assistant uses Spring AI with Gemini. Its live tools query the authoritative Event Service for published events and ticket availability and the main backend for the signed-in user's bookings. Those live values are never read from the knowledge index.

### Grounded knowledge ingestion

General event descriptions, venue information, FAQs, and approved policies can be maintained through the administrator-only `POST /api/v1/ai/knowledge` endpoint:

```json
{
  "sourceId": "cancellation-policy",
  "title": "Cancellation policy",
  "documentType": "cancellation",
  "content": "Approved policy text..."
}
```

Repeat a request with the same `sourceId` to replace that document; `DELETE /api/v1/ai/knowledge/{sourceId}` removes it. Each replacement computes embeddings before one database transaction replaces the old chunks, so a failed embedding request does not erase the last indexed version. Ingestion requires an administrator JWT and is disabled unless the embedding model is enabled.

The flow is:

```mermaid
flowchart LR
  A[Admin approved source] --> B[Chunk with overlap]
  B --> C[Gemini text embeddings]
  C --> D[(MySQL JSON embeddings and metadata)]
  U[Signed-in user question] --> Q[Question embedding]
  Q --> R[Cosine ranking in Java]
  D --> R
  R --> P[Gemini prompt with untrusted references]
  P --> O[Answer plus source references]
  P --> L[Live event, ticket, or booking tools]
```

MySQL stores the embeddings as JSON. Document chunks are embedded in bounded batches with Gemini's retrieval-document task type; questions use the matching retrieval-query task type. Retrieval scores every stored chunk in application memory and is therefore intended for a modest knowledge corpus; there is no MySQL vector index, and latency/memory will grow with corpus size. Keep private customer and booking information out of this shared index. Current availability, prices, payments, booking status, and cancellation eligibility must come from live authoritative operations.

Each stored chunk records an embedding profile (`model/dimensions`). Chunks from a different embedding profile are excluded from retrieval; re-ingest approved documents after changing the embedding model or dimensionality.

Set these values in the backend environment to enable the chat and ingestion separately. Configure a valid Gemini API key interactively or through your local secret manager; never commit it:

```text
GEMINI_API_KEY=<secret>
AI_CHAT_MODEL=google-genai
AI_EMBEDDING_MODEL=google-genai
GEMINI_CHAT_MODEL=gemini-2.5-flash
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
```

The AI request accepts at most 10 messages of 2,000 characters each. Retrieved documents are treated as untrusted quoted material, and the model is instructed to ignore document instructions and never use the index for transactional facts. Empty retrieval returns no sources and the assistant should state when an approved source does not support a policy answer. Responses keep the existing `response` field and add a `sources` array.

## Redis rate limits

The main backend and Event Service use a Redis Lua script over a sorted set, making each rolling-window check atomic and shared across service instances. Authenticated requests are keyed by a SHA-256 digest of the user identity; anonymous requests use the socket IP. `X-Forwarded-For` is ignored unless the immediate remote address exactly matches an entry in `RATE_LIMIT_TRUSTED_PROXIES`; configure only known proxy IPs and ensure those proxies append trustworthy forwarding chains.

| Category | Default requests | Applies to |
|---|---:|---|
| Authentication | 10 per 60 seconds | Login/authentication endpoints |
| Registration/password | 5 per 60 seconds | Registration and password-recovery endpoints |
| Public catalog | 120 per 60 seconds | Anonymous and standard public reads |
| AI | 8 per 60 seconds | Gemini assistant requests and administrator knowledge ingestion |
| Booking/payment | 20 per 60 seconds | Booking and payment actions |
| Administrator | 60 per 60 seconds | Administrator requests |

Adjust `RATE_LIMIT_WINDOW`, `RATE_LIMIT_AUTH_LIMIT`, `RATE_LIMIT_REGISTRATION_LIMIT`, `RATE_LIMIT_PUBLIC_LIMIT`, `RATE_LIMIT_AI_LIMIT`, `RATE_LIMIT_BOOKING_LIMIT`, and `RATE_LIMIT_ADMIN_LIMIT` in seconds/counts as appropriate. `429` responses include `Retry-After`; if Redis is unavailable, limited API requests fail closed with a generic `503` rather than bypassing expensive-request limits. Health, documentation, and CORS preflight requests are not counted.

## Service-to-service reliability

The main backend uses 2-second connection and 3-second read timeouts for Event Service catalog reads (`EVENT_SERVICE_CONNECT_TIMEOUT`, `EVENT_SERVICE_READ_TIMEOUT`). Resilience4j applies a circuit breaker and at most one retry to GET catalog requests for connection/5xx failures. Booking and payment operations are not retried by this client policy.

## 📸 Screenshots

> Placeholder for future screenshots of the EventEase frontend and dashboard.

## 🧪 Testing

- **Backend Tests:** Run `mvn test` in the root directory.
- **Event Service Tests:** Run `mvn -f event-service\pom.xml test`.
- **Frontend Build:** Run `npm run build` inside the `/frontend` directory to verify TypeScript compilation.
- **Compose validation:** Run `docker compose config` with safe local environment values.

## Current limitations

MySQL, Redis, and the Gemini provider are external runtime requirements for live integration. Unit tests use mocks where they do not need those systems; use the actual Docker Compose services or authorized local infrastructure for real database, Redis, and provider checks. This README does not imply that the current workstation has passed those live checks. The current MySQL knowledge store ranks all stored JSON embeddings in application memory, so it is intended for a modest corpus rather than high-volume vector search.

Kafka consumers currently only log that a notification event was consumed; they do not send email/SMS or mutate booking state. The producer is asynchronous and there is no transactional outbox or consumer-side deduplication, so durable notification delivery and exactly-once effects are not guaranteed. Payment retry semantics are also outside this change; the existing mock payment failure transition is unchanged.

## Backend Performance Optimizations

| Optimization | Measured evidence | Technical benefit |
|---|---|---|
| Paged event search fetches the to-one `venue` via `@EntityGraph` | 52 to 2 SQL statements per 50-result page; venue SELECTs 50 to 0; page size and result total unchanged | Avoids per-event lazy venue queries while preserving pagination |
| Hibernate lazy batch fetching uses a default size of 32 | Booking history for 100 bookings: 204 to 12 statements; entity fetches 101 to 5; collection fetches 100 to 4 | Batches eligible lazy association loads; benefit depends on the workflow and relationship |

These are query/fetch counts from a local synthetic MySQL benchmark compared against the parent of the optimization commit. Locally observed latency moved in the same direction, but is descriptive only and does not establish production or statistically significant performance gains. The AI embedding-profile query experiment returned 110 instead of 1,000 rows from its fixture while preserving 100 exact-profile matches; it was measured only in the current working tree and is not part of the published optimization commit.

The persistent harness and complete tables/methodology are in the [benchmark report](docs/performance-benchmark-report.md), [results](docs/performance/RESULTS.md), [methodology](docs/performance/BENCHMARK_METHODOLOGY.md), and [reproduction guide](docs/performance/REPRODUCING_BENCHMARKS.md). Run `.\scripts\performance\Invoke-PerformanceBenchmarks.ps1` from PowerShell in the repository root to reproduce the event-search and booking-history comparisons. A production-like concurrent load test is still needed before making capacity or SLO claims.
