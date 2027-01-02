# EventEase Modernization Roadmap

> Status: this is a forward-looking proposal, not a description of completed work. Use [PROJECT_STORY.md](PROJECT_STORY.md) and the source code as the current implementation reference.

## Current verified baseline

- Java 21 and Spring Boot 3.5.x, with a root main API and a separately runnable Event Service.
- The two Spring applications share one MySQL schema. Event Service owns event/ticket catalog writes; the main API owns users, bookings, payments, and reservation counters.
- Redis backs shared rate limiting and main-API venue caching. Kafka publication is asynchronous and best effort; consumers only log event receipt.
- Booking inventory reservation uses a guarded atomic MySQL update in the booking transaction. Payment is simulated by `MockRazorpayService`, not a real payment provider.
- Optional Spring AI/Gemini tools use live application data; approved-document embeddings are stored as MySQL JSON and cosine-ranked in Java.
- Event search uses a venue entity graph; Hibernate batch fetching is set to 32. Synthetic MySQL benchmark evidence is in [the performance report](performance-benchmark-report.md).

This is a two-process application with a shared schema, not a single Spring application, an API-gateway architecture, or independently persisted microservices.

## Priorities for future work

### 1. Make asynchronous delivery durable

The current producer send is not atomic with the booking/payment database transaction, and the consumer does not deliver notifications. If durable downstream effects become a requirement:

1. Define versioned event payloads and stable event IDs.
2. Persist outbox rows in the same transaction as booking/payment state.
3. Publish pending outbox rows with bounded retries and observable failure handling.
4. Add consumer idempotency and, if delivery warrants it, retry/dead-letter behavior.
5. Test broker outages, replay, duplicates, and transaction rollback.

Do not describe the current direct Kafka producer as an outbox or promise exactly-once delivery.

### 2. Clarify data ownership before service extraction

Event Service and the main API still access a shared schema. A future extraction should first define schema/API ownership, migration and backfill strategy, compatibility windows, and rollback. A gateway or independent databases should be introduced only when deployment or ownership needs justify the operational cost.

### 3. Strengthen payment behavior for a real provider

The mock gateway is appropriate for demonstration but does not model signed webhooks, provider reconciliation, durable payment state transitions, or real refunds. A production integration would require a provider-specific contract, authenticated callbacks, idempotent webhook handling, reconciliation, and authorization tests. Never treat a client redirect as proof of payment.

### 4. Exercise concurrency and retry boundaries

Current booking creation reserves stock through a conditional SQL update and the cancellation/payment paths lock bookings. Add production-MySQL integration tests that coordinate concurrent requests at the database boundary and assert inventory never exceeds its total or drops below zero. Also test the frontend idempotency key across network ambiguity; the current browser-held key does not survive a reload.

### 5. Bound AI retrieval as the corpus grows

The current profile-filtered MySQL query reduces candidates, but cosine ranking still deserializes and scores candidate embeddings in Java. Measure corpus size, memory, and latency before adopting a vector index/store. Continue to keep transactional prices, availability, and booking state outside of retrieved text.

### 6. Improve test and delivery evidence

- Add browser-level tests for registration/login, event discovery, booking/payment failure, cancellation, and user ownership.
- Add deterministic MySQL concurrency and Kafka failure tests where infrastructure is available.
- Publish a CI workflow that runs root tests, Event Service tests, frontend type/build checks, and isolated integration/benchmark jobs.
- Report coverage only after generating a coverage report; none is implied by this roadmap.
- Keep benchmark claims tied to the exact fixture, environment, workload, and raw result CSV.

## Completion policy

Roadmap bullets are not evidence that a feature exists. Mark a future item complete only after code, focused automated tests, and any relevant operational verification are present and recorded.
