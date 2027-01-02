# EventEase: Project Story and Verified Architecture

This document describes the implementation in this repository, not every future-state statement in older planning notes. “Implemented” means present in source/configuration; “tested” means exercised by the named automated check or benchmark. A successful build does not by itself prove that a feature works end to end.

## 1. The problem and user-facing application

EventEase is a web application for discovering published events, viewing ticket types, creating bookings, attempting payment, and managing a user's bookings. Administrators manage event/catalog data and can maintain approved knowledge documents for the optional assistant.

The browser is a React 19 single-page application built with Vite. It uses React Router for pages, Axios for API calls, and Tailwind CSS for styling. The development server is separate from the backend processes.

## 2. Architecture as it exists today

```mermaid
flowchart LR
  Browser[React + Vite browser]
  API[Main Spring Boot API :8080]
  Events[Event Service :8082]
  DB[(Shared MySQL schema)]
  Redis[(Redis)]
  Kafka[(Kafka)]
  Gemini[Google Gemini API]

  Browser -->|auth, venues, bookings, payments, AI| API
  Browser -->|event and ticket catalog| Events
  API -->|bounded-time catalog reads| Events
  API --> DB
  Events --> DB
  API -->|venue cache and shared rate limits| Redis
  Events -->|shared rate limits| Redis
  API -.->|asynchronous booking/payment events| Kafka
  API -->|optional chat and embeddings| Gemini
```

There are two independently runnable Spring Boot applications, but they share the same MySQL schema. The Event Service owns event and ticket-catalog writes; the main API owns users, bookings, payments, and reservation counts. This boundary makes catalog code a separate process without pretending that storage is independently owned or that the system is a fully isolated microservice architecture. Shared-schema coupling remains a limitation.

| Component | Current responsibility |
|---|---|
| React/Vite frontend | Login/registration, event discovery/details, booking, payment status, booking history/cancellation, AI chat, and admin screens |
| Main Spring Boot application | Authentication/JWT, venue APIs, booking and payment workflows, transactional inventory, AI orchestration/knowledge APIs, rate limiting, Kafka producer/consumer |
| Event Service | Event and ticket-type APIs; admin catalog writes; paginated specification-based event search |
| MySQL | Shared durable application schema, including users, venues, events, ticket types, bookings/items, payments, inventory counters, and optional knowledge chunks |
| Redis | Shared rate-limit windows in both services; read-through caching for venue reads in the main API |
| Kafka | Asynchronous booking-created, booking-cancelled, and payment-processed messages; current consumers log receipt rather than deliver notifications |
| Google Gemini | Optional Spring AI chat and document/query embeddings; disabled unless configured |

The Event Service is called directly by the browser for catalog endpoints. The main API also calls it for bounded-time catalog reads used by application features. There is no API gateway in this repository.

## 3. Authentication and authorization

Registration and login are handled by the main API. Passwords are stored through Spring Security's password encoder; successful authentication returns a signed JWT. The browser sends it as a bearer token on authenticated requests. Both backends validate compatible JWT claims and use stateless Spring Security filter chains. The startup admin seed now requires an explicitly configured `ADMIN_PASSWORD` of at least 16 characters rather than using a known default.

Public event/ticket reads are allowed by the Event Service. Catalog writes and knowledge-document ingestion require an administrator role. Booking, payment, AI chat, and user-specific booking reads require an authenticated user or administrator, with ownership checks in the service layer where applicable. JWT signing secrets must be at least 32 UTF-8 bytes; short secrets now fail at startup instead of being padded into a predictable key.

The frontend keeps its authentication token in browser storage. This is convenient for the current SPA, but a successful cross-site-scripting attack could expose it; HttpOnly secure cookies and a production deployment threat model are not implemented here.

## 4. Event discovery and ticket availability

The browser calls the Event Service for event lists/details and ticket types. Search is pageable and supports the implemented filters, sorting, and response DTOs. Venue details are a lazy to-one relationship. The paginated specification query now declares `@EntityGraph(attributePaths = "venue")`, so the selected page includes its venue data without one additional venue SELECT per result. It does not fetch a collection and preserves the page/count queries.

Ticket catalog quantity and booking reservation state are different concerns. The main API's `ticket_inventory.reserved_quantity` is the live reservation counter. Booking creation reserves with a guarded atomic MySQL update that succeeds only when the requested quantity fits within `ticket_types.total_quantity`. The Event Service reports remaining quantity from total minus reserved. The legacy `ticket_types.available_quantity` column is retained for compatibility but is not the live reservation source of truth.

## 5. Booking, payment, and cancellation

```mermaid
sequenceDiagram
  actor User
  participant UI as React browser
  participant API as Main API
  participant DB as MySQL
  participant Gateway as Mock payment gateway
  participant K as Kafka

  User->>UI: Select event, ticket type, quantity
  UI->>API: POST booking with JWT and request key
  API->>DB: Validate event/ticket and atomically reserve inventory
  API->>DB: Save PENDING_PAYMENT booking and items
  API-->>UI: Booking response
  API-)K: Publish booking-created (async, best-effort)
  UI->>API: Initiate payment
  API->>DB: Lock booking and create/update payment
  API->>Gateway: Simulated payment request
  alt mock result is successful
    API->>DB: Mark payment SUCCESS and booking CONFIRMED
  else mock result is declined/unavailable
    API->>DB: Mark payment FAILED, cancel booking, release inventory
  end
  API-)K: Publish payment-processed (async, best-effort)
```

Booking creation is transactional. The server validates the event and each ticket type, calculates the price from persisted ticket data rather than trusting a client amount, performs an atomic inventory reservation, and writes the booking/items. The booking begins in `PENDING_PAYMENT`.

The backend supports request-key deduplication when a caller supplies a stable idempotency key; the key is scoped with user, event, and item/quantity data. The browser now creates and reuses a random key while the booking page remains mounted, so retrying an ambiguous request from that page does not normally create a second booking. Without a caller key, the backend generates a random key and cannot identify a later retry as the same intent. The client key is not persisted across a page reload.

Payment is a demonstration implementation, not a real payment-provider integration. `MockRazorpayService` simulates 200–500 ms latency and randomized success/failure. Resilience4j retries transient exceptions and applies a circuit breaker; an ordinary simulated decline is a result, not a transient exception. On a failed result, `PaymentServiceImpl` cancels the booking and releases its reserved inventory in the transaction. The UI now displays success only when the returned booking is confirmed and payment succeeded; cancelled bookings cannot be retried as if still payable. Refund behavior is also simulated, and no real money is moved.

Cancellation takes a pessimistic write lock on the booking before checking its state and releasing inventory. That serializes concurrent cancellation attempts for that booking; after the first commits, a second attempt sees `CANCELLED` and does not release the same quantities again. The guarded inventory release also refuses to decrement below zero. These controls are not a substitute for a concurrency/load test against production MySQL settings.

## 6. Query performance work and measured evidence

Two Hibernate read-path optimizations are implemented:

1. **Event search:** the `venue` to-one association is included in the paginated specification query through an entity graph. Under the isolated 50-result benchmark, statement count was **52 to 2 per request**, and venue SELECTs **50 to 0**. The two remaining statements serve page results and total count.
2. **Booking history:** Hibernate's default lazy batch-fetch size is **32**. In a 100-booking page with 100 distinct events/ticket types, the benchmark measured **303 to 15 prepared statements** per service call, with entity fetches **200 to 8** and collection fetches **100 to 4**. Relationships remain lazy.

The current benchmark harness runs two invocations of each revision, with 20 warm-ups per invocation. It compares parent `ac3f90c9f63d6b09820e9b46cc93c482eae4d795` and optimization commit `7814cd758bbac53f13da10557f7960cf118f5c1e` against the same isolated MySQL fixture. Event requests alternate pages 0 and 1. Latest invocation means were lower for the optimized code, but baseline timings varied substantially between runs and other Docker workloads were present; no general latency percentage is claimed. Exact per-run measurements and the limitations of the synthetic, sequential workload are in [the benchmark report](performance-benchmark-report.md), [the results table](performance/RESULTS.md), and [the raw CSV](performance/results.csv).

An additional local experiment filters AI knowledge chunks by embedding profile in the database. In the measured 1,000-row fixture, the query returned 110 rows and the existing case-sensitive Java check retained the same 100 exact matches. This is a working-tree query-path experiment, not part of the two-commit comparison.

## 7. Redis, Kafka, and AI

**Redis.** Both applications use a Redis Lua script and sorted sets for atomic, shared rolling-window rate limits. Categories have configurable limits; restricted requests fail closed with `503` if Redis is unavailable. The main API also caches venue reads with a TTL. Event search is not Redis-cached. Cache invalidation and production Redis failover have not been load-tested.

**Kafka.** The main API publishes keyed booking-created, booking-cancelled, and payment-processed messages asynchronously. If Kafka is disabled or its template is unavailable, a Spring in-process event path is used. The current Kafka consumer logs receipt; it does not send email/SMS. The producer does not wait for Kafka acknowledgement in the transaction and there is no transactional outbox, so database commit and message delivery are not atomic. Delivery can be lost, and consumer deduplication/retry/dead-letter handling is not demonstrated.

**AI assistant.** When enabled with Gemini credentials, Spring AI provides chat plus tools for published-event search, live ticket availability, and the signed-in user's own recent bookings. Administrators can ingest approved knowledge documents. The application chunks text, requests Gemini embeddings, stores embedding arrays as JSON in MySQL, selects chunks by embedding profile, computes cosine similarity in Java, and supplies only top matches as untrusted references. This is a small-corpus RAG-style implementation, not a vector database/index. Live event, price, booking, and payment facts come from application tools, not retrieved document text. AI calls and Gemini availability were not exercised in the local benchmark run.

## 8. Docker Compose and local development

`docker-compose.yml` starts MySQL, Redis, Zookeeper, Kafka, the main API, and Event Service. Both APIs connect to the same MySQL schema; the main app is started before the Event Service. Host ports include MySQL `3307`, main API `8081`, Event Service `8082`, Redis `6379`, and Kafka `9092`. The Compose stack does not include the React development server; run that from `frontend` with `npm run dev`.

Compose configuration syntax was checked with process-only dummy required values. This is not evidence that the full set of containers starts successfully. Configure a unique `JWT_SECRET` of at least 32 bytes, `DB_PASSWORD`, and `ADMIN_PASSWORD` (at least 16 characters) locally; do not commit actual secrets. The optional AI chat/embedding providers need a Gemini API key.

## 9. Testing performed and remaining gaps

- Final verification: the root Maven suite passed 28 tests and the Event Service suite passed 25 tests; the frontend TypeScript/Vite production build passed. `docker compose config --quiet` passed with required variables supplied. These are test/build/config checks, not proof of a full Compose startup or browser E2E flow.
- The benchmark script starts disposable MySQL and executes the dedicated `*BenchmarkIT` workloads against both Git revisions.
- The frontend has no browser E2E suite in the repository; a successful TypeScript/Vite build does not verify browser journeys.
- No automated CI workflow was found in `.github/workflows`.
- No coverage report or coverage percentage was produced.
- Compose configuration validation is not a full application startup test.
- The `com.eventease.job` package contains standalone scheduling classes with no controller/service/runtime wiring; it is not an active job-processing workflow and is not covered by the current test suites.

See [the architecture reference](ARCHITECTURE.md), [design decisions](DECISIONS.md), and [the modernization roadmap](UPGRADE_PLAN.md). Roadmap items are proposals, not claims about current implementation.

## 10. Interview explanation

“EventEase is a React event-booking SPA backed by two Spring Boot processes. The main API owns users, bookings, payment state, and a MySQL inventory counter; a separate Event Service owns catalog writes, although both still share one MySQL schema. A booking checks persisted event/ticket data, reserves stock with one conditional SQL update inside a transaction, then records a pending booking. Payment is currently simulated, and failure cancels the booking and releases inventory. Redis backs cross-instance rate limits and venue caching; Kafka carries asynchronous domain events, but consumers currently only log and the publish path has no outbox guarantee. Optional Spring AI/Gemini combines live application tools with admin-approved, small-corpus document retrieval. I also measured two Hibernate improvements: a venue entity graph removes the event-search N+1, and batch size 32 reduces booking-history lazy-fetch queries. The measurements are isolated synthetic benchmarks, not production-scale load claims.”
