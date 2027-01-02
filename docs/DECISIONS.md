# Key Design Decisions

## Decision 1: Java 21 + Spring Boot 3.5.x
Problem: The project needs a modern Java runtime with strong ecosystem support, secure defaults, and good developer ergonomics.

Selected approach: Use Java 21 and Spring Boot 3.5.x with Maven and the standard Spring ecosystem.

Why this is appropriate:
- modern JVM features and long-term project health
- strong compatibility with Spring Security, Data JPA, and Actuator
- stable support for testing, dependency management, and enterprise-style APIs

Trade-offs:
- requires a modern local runtime and explicit environment validation
- upgrading framework versions later may have compatibility impacts if not planned carefully

Alternatives considered:
- older Java/Spring combinations would reduce ability to use modern platform features
- a non-Spring stack would complicate integration with the existing ecosystem and production patterns already in use

## Decision 2: MySQL as the transactional system of record
Problem: Event and booking data must remain correct, auditable, and safe under concurrency.

Selected approach: Use MySQL with Spring Data JPA/Hibernate as the transaction boundary for user, event, ticket, booking, and payment state.

Why this is appropriate:
- relational data is a natural fit for aggregated booking and inventory state
- JPA/ORM patterns fit the current application structure and domain model
- transactional safety is essential for inventory and booking correctness

Trade-offs:
- relational stores impose schema design discipline
- they can become a bottleneck if the system grows to a high-traffic distributed platform without further domain segmentation

Alternatives considered:
- distributed event stores would weaken consistency guarantees required by transactional booking logic
- document-only databases would not fit the existing structured ownership model as cleanly

## Decision 3: Redis for rate limiting and shared short-lived state
Problem: The system must prevent abuse and allow protection across multiple application instances while keeping latency low.

Selected approach: Use Redis-backed counters and short-lived windows for rate limits and shared protection.

Why this is appropriate:
- distributed throttling yields better protection than in-memory counters on a single node
- atomically incrementing requests across nodes is easier with Redis primitives
- cache and request control are already supported by the current architecture

Trade-offs:
- Redis becomes a critical dependency for traffic safety
- if it is unavailable, fail-closed behavior must be designed intentionally

Alternatives considered:
- local in-memory rate limiting would not scale across instances
- heavier distributed coordination systems would add unnecessary operational complexity for the current use case

## Decision 4: Kafka for asynchronous processing (best-effort publication)
Problem: The application needs asynchronous downstream actions without blocking the user request path.

Selected approach in the current code: Booking and payment flows invoke a Kafka producer asynchronously from the request transaction. The producer logs send completion/failure but does not await the broker acknowledgement. The consumer currently logs message receipt only.

Why this is appropriate:
- keeps the request path from waiting for the send future
- provides a topic-based integration boundary for future consumers
- aligns with event-driven integration patterns used in enterprise systems

Trade-offs:
- message publication is not atomic with the MySQL commit and can be lost
- no real email/SMS delivery, outbox, consumer deduplication, retry, or dead-letter processing is implemented

Alternatives considered:
- synchronous processing would increase latency and create tighter coupling
- direct database triggers would be harder to operate and reason about in a distributed system

## Decision 5: Transactional outbox (proposed; not implemented)
Problem: If a database transaction succeeds but the Kafka event is not published, the system creates silent data loss for downstream consumers.

Proposed approach: Keep the transactional database as the system of record and publish through an outbox pattern that is safe to retry. This is a future reliability improvement; the current source publishes directly through the asynchronous producer described in Decision 4.

Why this is appropriate:
- it keeps the business write atomic and the event publication recoverable
- it creates a durable audit trail of pending work
- it reduces the risk of missing follow-up notifications or downstream processing

Trade-offs:
- requires additional operational and implementation discipline
- event ordering or replay semantics must be designed deliberately

Alternatives considered:
- direct transactional publication would overstate the strength of the guarantees
- pure polling without durable records would be less robust and harder to reason about

## Decision 6: AI assistance must be grounded and bounded
Problem: AI responses can be inaccurate, ungrounded, or potentially expose data beyond the user’s authorization context.

Selected approach: Use Spring AI with explicit retrieval over approved documents and live service context, while keeping transactional data and domain decisions outside of the model’s authority.

Why this is appropriate:
- AI is useful as a support layer for troubleshooting, discovery, and grounded documentation access
- retrieval can be constrained to approved content and current system state
- the business system remains the source of truth for booking and payment decisions

Trade-offs:
- AI adds complexity and operational dependency on external model providers
- retrieval quality depends on document quality and application context design

Alternatives considered:
- allowing unrestricted model output as the source of truth would be unsafe and non-deterministic
- a pure keyword search without grounding would be too weak for policy and troubleshooting use cases

## Decision 7: Service boundaries should evolve gradually
Problem: Moving from a monolith to a distributed architecture can create substantial churn and instability.

Selected approach: Keep the current two-process/shared-schema arrangement stable, then consider further database or service separation only when clear domain boundaries and operational value are present.

Why this is appropriate:
- it keeps the application understandable and testable
- it avoids premature decomposition before the domain and contracts are stabilized
- it creates a safer migration path than a large rewrite

Trade-offs:
- The applications share a schema and are not fully database-isolated
- some cross-component coupling remains until boundaries are formalized

Alternatives considered:
- an immediate split into multiple services would likely increase package complexity and deployment risk without enough maturity

## Summary
The implemented choices include transactional MySQL writes, guarded inventory updates, Redis-backed rate limiting, and bounded AI retrieval. The Kafka outbox described above remains a proposal, not an implemented guarantee. Keep future improvements clearly separated from current behavior.
