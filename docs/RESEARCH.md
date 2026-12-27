# Research and Compatibility Notes

## Scope
This document captures the technical research used to validate the EventEase architecture and the operating assumptions behind the current implementation. The project already follows a modern Java 21 / Spring Boot 3 stack and uses MySQL, Redis, Kafka, and Spring AI as the key runtime components.

## Verified platform choices

### Java and Spring Boot
- Target runtime: Java 21
- Framework: Spring Boot 3.5.16
- Dependency model: Maven with Spring Boot parent BOM
- Rationale: Java 21 provides virtual threads, structured concurrency improvements, long-term support, and modern JVM capabilities, while Spring Boot 3.x aligns with Jakarta EE 10 and the Spring 6 ecosystem.

### Persistence and transactions
- Primary database: MySQL
- Persistence layer: Spring Data JPA + Hibernate
- Design pattern in use: transaction-scoped write paths with explicit inventory-safe update patterns to reduce oversell risk.
- Production guidance: keep the transactional boundary limited to the core domain changes, then publish side effects using async events or an outbox mechanism rather than relying on non-transactional side effects.

### Cache, rate limiting, and coordination
- Cache/coordination layer: Redis
- Use cases in this project:
  - request throttling
  - short-lived shared rate-limit counters
  - cache-backed catalog lookups and eviction-friendly reads
- Production guidance: Redis is appropriate for coordination, but it should not be treated as the source of truth for transactional state.

### Event streaming
- Platform: Kafka with Spring Kafka
- Use cases in this project:
  - booking-related event publication
  - async notification or integration triggers
  - decoupled downstream processing without blocking the booking API
- Design assumption: Kafka provides at-least-once delivery semantics, not exactly-once business execution. Consumers must be idempotent.

### AI and RAG
- AI stack: Spring AI with Google GenAI starter
- Use cases:
  - assistant Q&A
  - grounded retrieval over approved knowledge sources
  - tool-assisted event discovery and booking support
- Design assumption: retrieval is grounded in approved documents and tool outputs; live catalog reads remain authoritative and are not replaced by vector retrieval.

## Compatibility and design decisions

### 1. Java 21 + Spring Boot 3.5.x
Compatibility is well supported in the Spring ecosystem. The repo intentionally avoids premature major-version upgrades and remains aligned with the current supported Spring Boot baseline. This is the correct balance for a production-quality backend with stable developer tooling and a large ecosystem.

### 2. Spring AI / Google GenAI
Spring AI supports model adapters through the BOM; the project uses the Google GenAI starter and keeps the AI layer behind explicit application boundaries. This allows model integration without embedding AI concerns directly into domain logic. Retrieval is kept separate from transactional write paths and uses approved knowledge sources.

### 3. Kafka delivery semantics
Kafka provides durable, ordered streams with replay capability, but not magic exactly-once business outcomes. Consumers must validate duplicates, enforce idempotent processing, and avoid side effects that are not safe to repeat. Each downstream effect must be modeled as explicitly replayable or deduplicated.

### 4. Transactional outbox pattern
The project design emphasizes atomic database state changes and then asynchronous publication. This is the correct starting point for reliability. A true outbox is safer than publishing to Kafka directly from within a request transaction because the event publication and persistence are separated into a durable, replayable pattern.

### 5. Redis rate limiting
The current Redis-backed rate limiter is appropriate for shared cross-instance throttling because it enforces the limit across multiple service instances. The design should fail closed when Redis is unavailable, producing 429 or 503 responses rather than silently permitting unbounded traffic.

## Operational constraints and monitoring
- Actuator endpoints give health and metrics visibility.
- Micrometer can be used to emit application metrics to Prometheus.
- API and service boundaries are intentionally explicit so operational telemetry and failure handling remain understandable.

## Architectural direction
The codebase already represents a modular monolith with explicit service boundaries. The production evolution path should be:
1. stabilize the current implementation
2. make security and rate-limit enforcement consistent across service boundaries
3. add an outbox pattern for async publication
4. segregate question-answering and retrieval concerns from transactional services
5. continue splitting into smaller services only where domain boundaries are clear and operationally justified

## Key design principles
- Transactions own the source of truth.
- Async workflows are best-effort and must be idempotent.
- Security boundaries are enforced at the edge and at the service layer.
- Live availability checks must use fresh data, not cached assumptions.
- AI outputs should never become the deterministic source of business truth when a transactional system already exists.

## References to keep in mind
- Spring Boot 3 docs: supported Java versions, actuator, security, data access, and testing
- Spring AI docs: model adapters, document ingestion, and retrieval patterns
- Kafka docs: consumer groups, at-least-once delivery, offset commit semantics, producer durability
- Redis docs: atomic counters, expiring keys, and distributed rate limiting patterns
- MySQL docs: transaction isolation, locking, and idempotent update patterns
