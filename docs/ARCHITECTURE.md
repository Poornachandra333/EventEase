# Architecture Overview

## 1. System context
EventEase is a React SPA backed by two independently runnable Spring Boot applications: the main API and a dedicated Event Service. They have separate process boundaries and catalog/transaction responsibilities, but currently share one MySQL schema. This is not a fully isolated microservices architecture and there is no API gateway.

## 2. High-level topology

```mermaid
flowchart LR
  UI[React + Vite frontend] -->|auth, booking, payment, venues, AI| API[Main Spring Boot API]
  UI -->|event and ticket catalog| ES[Event Service]
  API -->|bounded catalog reads| ES
  API -->|JPA / SQL| DB[(Shared MySQL schema)]
  ES -->|JPA / SQL| DB
  API -->|rate limits + venue cache| REDIS[(Redis)]
  ES -->|rate limits| REDIS
  API -.->|asynchronous messages| KAFKA[(Kafka)]
  API -->|optional chat / embeddings| AI[Spring AI / Gemini]
  API -->|approved document chunks| RAG[(MySQL JSON embeddings)]
  ADMIN[Admin users] -->|manage catalog and knowledge| API
  USER[Authenticated users] -->|book, pay, manage bookings| API
```

## 3. Core components

### Frontend
- React single-page application
- Vite build pipeline
- Client-side routing and protected UI flows
- Calls the Event Service directly for event/ticket catalog APIs and the main API for auth, venues, bookings, payments, and AI assistance

### Main backend
Responsibilities:
- user authentication and JWT validation
- bookings, payments, and user ownership rules
- inventory protection and status transitions
- rate limiting and security filters
- AI chat orchestration and tool-backed retrieval
- Kafka publication for asynchronously processed booking events

### Event Service
Responsibilities:
- event and ticket-catalog writes
- published/unpublished event lifecycle management
- ticket-type and availability reads for event listings
- catalog read APIs for the frontend and backend callers
- separate catalog write ownership, while both applications still use the shared MySQL schema

### MySQL database
- source of truth for transactional state
- shared schema includes users, venues, events, ticket types, bookings/items, payments, inventory counters, and optional AI knowledge chunks

### Redis
- shared rolling-window rate-limit state for both applications
- venue-read cache in the main API

### Kafka
- asynchronous booking-created, booking-cancelled, and payment-processed messages
- current consumers log receipt; actual notification delivery and consumer deduplication are not implemented

### AI / knowledge layer
- Spring AI integration with Gemini
- approved document ingestion and profile-filtered retrieval
- live event, ticket-availability, and authenticated-user booking tools
- MySQL JSON embeddings and in-process cosine ranking for a modest-size corpus, not a vector database

## 4. Request flows

### Authentication flow
1. Client sends login or registration request.
2. API validates credentials and issues JWT.
3. The frontend attaches the bearer token to authenticated calls.
4. Stateless JWT filters validate claims; service and method security enforce role and resource ownership.

### Booking flow
1. User submits event/ticket quantities with an idempotency key.
2. The API validates the event and ticket types, then reserves quantity with a guarded atomic MySQL update.
3. The same transaction saves the pending booking and its items.
4. Payment takes a pessimistic booking lock and calls a mock gateway; success confirms, failure cancels and releases inventory.
5. The client can read booking status and cancel a booking.
6. Kafka events are sent asynchronously, but publication is not transactionally atomic with the database write.

### AI-assisted troubleshooting flow
1. User sends a question to the AI endpoint.
2. The controller identifies the request context.
3. Relevant documents are retrieved from approved knowledge sources.
4. Current event and booking information is fetched from live services when needed.
5. A grounded response is generated and returned to the user.

## 5. Event flows and data ownership

### Data ownership model
- Event catalog writes: Event Service
- Booking and payment ownership: Main backend
- Inventory reservations and availability counter: main backend through `ticket_inventory`
- Shared-schema access: both applications connect to the same MySQL database
- AI knowledge chunks: optional rows in that same database, not a separate vector store

### Async event model
The booking/payment path invokes an asynchronous Kafka producer from the request transaction. The send future is observed for logging but is not awaited, and there is no transactional outbox. MySQL remains the system of record, but a successful database commit does not guarantee message delivery. The current consumer only logs receipt; it does not perform a notification side effect.

## 6. Failure paths and resilience

### Inventory and oversell protection
- Booking creation uses an atomic conditional inventory reservation inside a transaction.
- Cancellation locks the booking before checking its state and releasing quantities; the inventory release is also guarded against decrementing below zero.
- These mechanisms reduce oversell/double-release risk but do not replace dedicated production concurrency testing.

### Rate limiting and traffic protection
- Shared Redis counters protect public endpoints from excessive request bursts.
- Failed dependency checks degrade safely by returning explicit server responses rather than allowing unbounded access.

### AI failure handling
- AI model or embedding failures occur before replacing the prior document chunks.
- A database transaction deletes and replaces chunks for one source ID. Retrieval is limited to approved, administrator-ingested documents and the configured profile/score/limit.

### Kafka delivery
- An outbox, durable publisher recovery, consumer deduplication, retry policy, and dead-letter handling are not implemented.
- The current consumer logs event receipt only. Do not claim reliable notification delivery or exactly-once effects.

## 7. Security boundaries
- JWT validation occurs before business logic access.
- Roles and administrative permissions separate user actions from catalog management.
- Public endpoints and authenticated endpoints are intentionally split.
- Redis-backed rate limiting and secure error handling prevent unnecessary disclosure.
- AI retrieval is grounded in approved content and tool output, not arbitrary user content.

## 8. Deployment model
The repository includes Docker Compose configuration for local infrastructure and both Spring applications. It exposes a multi-process local layout; the Compose file does not start the React development server. The following is a possible future deployment, not provisioned infrastructure:
- application runtime services for the API and event service
- managed MySQL or equivalent relational persistence
- managed Redis for cache and limits
- Kafka broker for streaming
- a lightweight AI provider integration behind the application

The architecture supports a gradual split into distinct services without an all-at-once rewrite.

## 9. Architectural trade-offs

### Strengths
- Clear separation between domain write ownership and read flows
- Good use of a transactionally safe relational database as the source of truth
- Redis provides shared distributed protection without forcing a distributed database model
- Kafka allows asynchronous processing and easier decoupling
- Spring AI keeps chat and retrieval specialist logic isolated

### Current limitations
- The two applications still share one schema; their process boundary is not full database/service isolation
- Outbox and consumer idempotency should be strengthened for production-grade event reliability
- AI retrieval is productive but should continue to be intentionally bounded to approved sources and authorized access patterns

## 10. Summary
EventEase has implemented stateless JWT auth, transactional booking state, atomic inventory reservation, Redis rate limiting, asynchronous Kafka publication, optional AI tools/retrieval, and local Compose configuration. Important limitations remain: shared database ownership, mock payments, best-effort Kafka publication, logging-only consumers, and no browser E2E or production-like concurrency benchmark.
