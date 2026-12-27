 # EventEase Upgrade Plan

## 1. Current architecture

The repository is currently a single Spring Boot application with a React + Vite frontend. The backend is organized as a modular monolith in `src/main/java/com/eventease`, with controllers, services, repositories, DTOs, entities, security, and event infrastructure all deployed together.

Observed stack:
- Java 21
- Spring Boot 3.5.x
- Spring Security + JWT + RBAC
- Spring Data JPA + MySQL
- Redis caching
- Kafka + Spring Kafka
- Resilience4j + Bucket4j
- Spring AI OpenAI integration
- Docker Compose for local infrastructure
- React 19 frontend with Vite

Key files reviewed:
- `pom.xml`
- `src/main/resources/application.yml`
- `src/main/resources/application-docker.yml`
- `docker-compose.yml`
- `.env.example`
- `frontend/package.json`
- `src/main/java/com/eventease/config/SecurityConfig.java`
- `src/main/java/com/eventease/service/impl/EventServiceImpl.java`
- `src/main/java/com/eventease/service/impl/BookingServiceImpl.java`
- `src/main/java/com/eventease/service/impl/PaymentServiceImpl.java`
- `src/main/java/com/eventease/service/AiService.java`
- `src/main/java/com/eventease/event/BookingEventProducer.java`
- `src/main/java/com/eventease/config/DataSeeder.java`

## 2. Existing working features

The repo already contains a substantial working foundation:

### Authentication and authorization
- User registration and login flows via `/api/v1/auth/register` and `/api/v1/auth/login`
- JWT generation and validation with `JwtTokenProvider`
- Role-based access through `SecurityConfig` (`ROLE_USER`, `ROLE_ADMIN`)
- Public access for auth and public event reads; admin-only management endpoints
- Rate limiting and custom access-denied handling

### Event domain
- Event creation, update, delete, and retrieval
- Event search/filtering with pagination and sorting
- Venue association and event status handling (`DRAFT`, `PUBLISHED`)
- Redis caching for event lookup paths
- Controller APIs for events and ticket types

### Booking flow
- Booking creation with ticket-type validation
- Atomic quantity decrement via repository update query to reduce overselling risk
- Booking ownership checks and cancellation workflow
- Booking history for an authenticated user
- Booking and cancellation domain events published to Kafka

### Payment flow
- Payment initiation against a gateway abstraction
- Payment status persistence and idempotent order behavior driven by `bookingReference`
- Payment success/failure handling and rollback of inventory on failed payment
- Authorization checks so users only pay or refund their own bookings

### AI / assistant support
- Spring AI OpenAI chat endpoint behind `spring.ai.openai.chat.enabled`
- Event chat service configured with tool names for event search and booking checks
- AI controller exposed under `/api/v1/ai/chat`

### Infrastructure and ops
- MySQL, Redis, and Kafka in Docker Compose
- Redis-backed cache configuration and actuator metrics
- Swagger/OpenAPI docs
- Resilience4j circuit breaker and retry on payment service

## 3. Proposed architecture

The codebase is functionally strong enough to preserve, but the current design is still a single application with mixed responsibilities.

Recommended staged target:
- Keep the existing single app as the baseline for migration and stabilization.
- Add an API Gateway layer early to standardize auth, routing, and CORS.
- Split responsibilities into independent app entry points over time:
  - API Gateway
  - Event Service
  - Booking Service
  - Notification Service
  - AI/RAG Service
- Preserve MySQL as the transactional system for core domain data while introducing a dedicated PostgreSQL + pgvector database for AI retrieval.

For this repo specifically, a full microservice split should happen incrementally rather than in one destructive rewrite. The safest path is to first stabilize the existing monolith, then separate modules by domain when boundaries and contracts are clear.

## 4. Service responsibilities

### API Gateway
Owns:
- request routing
- JWT validation and auth propagation
- CORS
- rate limits
- request timeouts
- centralized error responses

### Event Service
Owns:
- events, venues, categories, dates, ticket types
- event publish/draft lifecycle
- event search and metadata APIs
- event-related domain events

### Booking Service
Owns:
- booking creation and cancellation
- availability checks
- inventory protection
- payment orchestration dependencies
- idempotent booking/payment semantics
- transactional outbox and booked-event publication

### Notification Service
Owns:
- consumer for booking-related Kafka topics
- email/notification delivery
- deduplication and dead-letter handling
- no notification when the transaction fails

### AI/RAG Service
Owns:
- vector ingestion
- semantic search
- grounded question answering
- safe policy retrieval and authorization-aware prompt construction
- event recommendations based on evidence, not guesses

## 5. API contracts (current state and migration direction)

Current protected/authenticated API surface:
- `POST /api/v1/auth/register`
- `POST /api/v1/auth/login`
- `GET /api/v1/events`
- `GET /api/v1/events/{eventId}`
- `POST /api/v1/events`
- `PUT /api/v1/events/{eventId}`
- `DELETE /api/v1/events/{eventId}`
- `POST /api/v1/events/{eventId}/ticket-types`
- `PUT /api/v1/ticket-types/{ticketTypeId}`
- `DELETE /api/v1/ticket-types/{ticketTypeId}`
- `POST /api/v1/bookings`
- `GET /api/v1/bookings/my`
- `GET /api/v1/bookings/{bookingId}`
- `PUT /api/v1/bookings/{bookingId}/cancel`
- `POST /api/v1/payments/{bookingId}/initiate` (or equivalent payment path depending on final route naming)
- `POST /api/v1/ai/chat`

Planned migration direction:
- Keep the public URL contracts stable through the gateway where possible.
- Expose a small, explicit front-door contract for client apps.
- Make internal service-to-service APIs versioned and explicit.
- Avoid service bypass by locking service endpoints behind gateway or private network controls.

## 6. Database ownership and migration strategy

### Current ownership
- MySQL currently owns nearly all operational data: users, events, ticket types, bookings, payments, venues.
- Redis holds cache data and temporary user/session-style data.
- Kafka carries asynchronous booking and payment events.

### Recommended ownership split
- MySQL
  - Event Service: events, venues, ticket types, admin metadata
  - Booking Service: bookings, booking items, payment records, payment status
- PostgreSQL + pgvector
  - AI/RAG Service: documents, chunks, embeddings, metadata, retrieval indexes
- Kafka
  - Booking events and payment events for asynchronous consumers

### Migration strategy
1. Keep the current monolith durable and backed by MySQL.
2. Add transaction-safe outbox tables for booking/payment success events.
3. Introduce a gateway and route internal requests to service-specific endpoints.
4. Move event and booking persistence to separate service-owned schemas or databases.
5. Keep the AI vector store separate from the transactional database to prevent AI load from affecting payment or event operations.
6. Use idempotent event keys and dedupe logic in notification consumers.

## 7. Risks and compatibility issues

### 1) Current booking safety is good but not complete
- `TicketTypeRepository.decreaseAvailableQuantity` protects against overselling under concurrency.
- However, duplicate concurrent booking requests are not fully deduplicated at the API layer.
- The code publishes Kafka events after the database transaction; this is pragmatic but still vulnerable to message loss or partial consumer failure unless an outbox pattern is introduced.

### 2) AI implementation is not yet a true RAG pipeline
- `AiService` is a simple OpenAI chat wrapper with default tool names but no actual retrieval implementation, metadata filtering, or vector-store layer.
- There is no secure access control for private booking content.
- There are no explicit authorization checks inside AI tools, which is contrary to the requirements described in the task brief.
- The current implementation does not make the knowledge base explicit or enforce evidence-based answers.

### 3) Kafka consumer reliability is not yet production-safe
- The producer is asynchronous and logs success/failure, but there is no dead-letter or retry policy visible in the consumer path.
- Notification service behavior is not implemented as a separate service yet.
- There is no outbox/consumer-reconciliation pattern to guarantee no notification is sent for failed bookings.

### 4) Security hygiene needs tightening
- A seeded admin account is created in `DataSeeder` and logs password details at startup; this is acceptable for local dev but not for production.
- `.env.example` shows placeholder secrets and should be treated as a development template only.
- `JWT_SECRET` and AI keys must be externalized and never checked into source control.

### 5) Dependency compatibility must stay disciplined
- The project already chooses Java 21, Spring Boot 3.x, and Spring AI milestone versions; future upgrades must remain aligned with the selected ecosystem.
- A production-grade pgvector integration requires compatibility validation with the exact Spring AI version in use.

## 8. Ordered implementation phases

### Phase 0 - Baseline stabilization
- Verify the app boots cleanly with local MySQL + Redis + Kafka.
- Confirm auth, event, booking, and payment flows in current code.
- Freeze the API contract and frontend assumptions.
- Review default secrets and admin seeding; document local-only settings.

### Phase 1 - Harden transactional core
- Add booking idempotency keys and deduplication checks for repeated requests.
- Add explicit validation for duplicate payment requests and retry-safe payment order behavior.
- Add outbox records for booking/payment domain events.
- Improve transaction boundaries and error handling for payment failures.

### Phase 2 - Gateway and API standardization
- Add Spring Cloud Gateway as an entry point.
- Route frontend traffic through the gateway.
- Centralize CORS, auth enforcement, timeout handling, and request security.
- Keep compatibility with existing frontend paths where possible.

### Phase 3 - Service decomposition
- Split Event Service and Booking Service into independent Spring Boot applications.
- Keep shared auth/security contracts and route them through the gateway.
- Maintain local compatibility while gradually moving API traffic.

### Phase 4 - Notification Service
- Create a dedicated Kafka consumer service.
- Handle retries, deduplication, and DLQ behavior.
- Only send notifications after the booking transaction is confirmed.

### Phase 5 - AI/RAG implementation
- Add a dedicated AI/RAG service with PostgreSQL + pgvector.
- Implement ingestion, chunking, embeddings, metadata filtering, and relevance scoring.
- Enforce permission checks before returning private or user-specific data.
- Keep the policy and system prompt separate from retrieved knowledge.

### Phase 6 - Observability and production readiness
- Add health checks, metrics, log correlation, and tracing as needed.
- Validate Docker Compose deployments and environment configuration.
- Define test strategy for API, auth, concurrency, and AI safety.

## 9. Local run and testing strategy

### Local development
- Start infrastructure:
  - `docker-compose up -d`
- Start backend:
  - `mvn spring-boot:run`
- Start frontend:
  - `cd frontend && npm install && npm run dev`

### Validation checklist
- Auth login/register works end-to-end
- Event search is filtered correctly for published events
- Booking creation respects available inventory
- Payment success/failure transitions state correctly
- Cancellation restores inventory where appropriate
- Kafka events are produced and can be consumed safely
- AI assistant returns only grounded answers when enabled

### Test focus by area
- Unit tests for services and custom validation logic
- Integration tests for JPA and repository behavior
- Concurrency tests for ticket reservation and payment retries
- API tests for auth and authorization
- End-to-end smoke tests for booking and payment flows

## 10. Recommendation

This project already has a strong base and should be upgraded incrementally rather than replaced wholesale. The immediate value is in protecting the current transaction flow, introducing a gateway and service boundaries, and then implementing a true AI/RAG architecture with explicit authorization and retrieval controls.

The most important near-term priorities are:
1. Harden booking and payment idempotency
2. Add a gateway layer and stable front-door routing
3. Separate notification and AI consumers from the core app
4. Build a proper vector-backed RAG layer with authorization-aware retrieval
5. Replace local-only configuration assumptions with environment-driven deployment settings

This path preserves existing functionality while moving toward the requested production-style architecture without introducing unnecessary risk.
