# Architecture Overview

## 1. System context
EventEase is a backend-driven event booking platform with a React frontend and a modular Spring Boot backend. The architecture currently follows a modular monolith pattern and separates responsibility across the main application, a dedicated Event Service, Redis, MySQL, Kafka, and the AI assistant layer.

## 2. High-level topology

```mermaid
flowchart LR
  UI[React + Vite frontend] -->|HTTP REST| API[Main Spring Boot API]
  UI -->|HTTP REST| ES[Event Service]
  API -->|JPA / SQL| DB[(MySQL)]
  ES -->|JPA / SQL| DB
  API -->|rate limiting + cache| REDIS[(Redis)]
  ES -->|rate limiting + cache| REDIS
  API -->|booking events| KAFKA[(Kafka)]
  API -->|AI requests| AI[Spring AI / Gemini]
  API -->|grounded docs| RAG[(Approved Knowledge Store)]
  ADMIN[Admin users] -->|manage catalog and knowledge| API
  USER[Authenticated users] -->|book, pay, manage bookings| API
```

## 3. Core components

### Frontend
- React single-page application
- Vite build pipeline
- Client-side routing and protected UI flows
- Communicates with backend APIs for auth, event browsing, bookings, and AI assistance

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
- event catalog writes
- published/unpublished event lifecycle management
- ticket type and inventory metadata for event listings
- catalog read APIs for the frontend and backend callers
- strict separation of write ownership from the booking service for better domain boundaries

### MySQL database
- source of truth for transactional state
- ownership split between domain services where possible
- schema includes users, events, ticket types, bookings, payments, and AI knowledge data

### Redis
- temporary rate-limit counters
- cached read-through results
- shared coordination state for distributed protection

### Kafka
- event distribution for async processing and integration triggers
- idempotent consumers and deduplicated downstream handling

### AI / knowledge layer
- Spring AI integration with Gemini
- document ingestion and knowledge retrieval from approved sources
- tool-assisted responses that combine real-time event status with grounded policy retrieval

## 4. Request flows

### Authentication flow
1. Client sends login or registration request.
2. API validates credentials and issues JWT.
3. JWT is attached to subsequent calls.
4. Security filters validate claims and role-based access.

### Booking flow
1. User submits booking request with event and ticket information.
2. Server validates ticket availability and tenant ownership.
3. Booking transaction updates inventory and writes booking state.
4. Kafka event is published for downstream handling or notifications.
5. Client can query booking status and payment progress independently.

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
- Shared read access: public APIs are exposed through appropriate service boundaries
- AI knowledge store: kept separate from transactional business data to avoid coupling retrieval load with operational writes

### Async event model
The booking path uses a bounded asynchronous message mechanism for downstream concerns. The architecture intentionally avoids treating Kafka publication as a transactionally atomic replacement for the database write. Instead, persistence remains the system of record, while event publication is a later, recoverable side effect.

## 6. Failure paths and resilience

### Inventory and oversell protection
- Booking write paths use guarded update logic and domain validation before confirming inventory release.
- The application reduces oversell risk by storing inventory rules in coded transactional operations rather than trusting client-supplied counts.

### Rate limiting and traffic protection
- Shared Redis counters protect public endpoints from excessive request bursts.
- Failed dependency checks degrade safely by returning explicit server responses rather than allowing unbounded access.

### AI failure handling
- AI model or embedding failures should not destroy the last valid knowledge state.
- Ingestion should replace data safely through transactional logic and avoid partial updates.

### Kafka and duplicate processing
- Consumers must be idempotent.
- Downstream notification and processing workers should deduplicate messages by correlation key or event key.
- Processing order cannot be assumed to be fully strict across all partitions, so business logic should tolerate replay or delay.

## 7. Security boundaries
- JWT validation occurs before business logic access.
- Roles and administrative permissions separate user actions from catalog management.
- Public endpoints and authenticated endpoints are intentionally split.
- Redis-backed rate limiting and secure error handling prevent unnecessary disclosure.
- AI retrieval is grounded in approved content and tool output, not arbitrary user content.

## 8. Deployment model
The repo already supports local development with Docker Compose and a multi-service layout. The target deployment pattern is a small cloud environment with:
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
- The current architecture remains a modular monolith and is not a fully decomposed platform
- Outbox and consumer idempotency should be strengthened for production-grade event reliability
- AI retrieval is productive but should continue to be intentionally bounded to approved sources and authorized access patterns

## 10. Summary
EventEase is already close to a robust enterprise-style backend: secure auth, transactional data handling, event-driven integration, AI support, rate limiting, and local runtime orchestration are all present. The remaining work is mainly operational hardening: stronger outbox semantics, explicit consumer idempotency, and a gradual service decomposition when domain boundaries justify it.
