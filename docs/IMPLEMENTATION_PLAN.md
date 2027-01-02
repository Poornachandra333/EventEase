# Implementation Plan

> Status: this is a proposed execution roadmap, not proof that its tasks are implemented or complete. See [PROJECT_STORY.md](PROJECT_STORY.md) for the verified current architecture and [UPGRADE_PLAN.md](UPGRADE_PLAN.md) for source-backed limitations and future priorities.

## Goal
Propose future hardening and operational improvements for EventEase's event catalog, booking/payment flows, Redis rate limiting, and optional AI features. This is a planning document, not an implementation claim. The standalone classes under `src/main/java/com/eventease/job` are not wired into a runtime job-processing service, and no distributed scheduler or production-readiness certification is claimed.

## Phase 0: Assess and stabilize the baseline
Objectives:
- confirm framework versions, Java runtime, and dependency compatibility
- validate current build and test health
- review security configuration and role boundaries

Tasks:
- verify Java 21 and Spring Boot 3.5.x compatibility
- confirm JWT and RBAC configuration are consistent across services
- validate all major API routes and DTO validation rules
- ensure the current build passes under Maven and frontend build tooling

Acceptance criteria:
- backend builds successfully
- tests remain green
- security boundaries are clearly defined

## Phase 1: Secure the transactional core
Objectives:
- preserve domain correctness in booking and payment flows
- keep transactional state as the source of truth
- reduce oversell and invalid state transitions

Tasks:
- enforce booking ownership and validation checks
- retain atomic inventory updates and reservation logic
- confirm cancellation and payment transitions remain valid and auditable
- add clear status handling for pending, paid, cancelled, and failed flows

Acceptance criteria:
- no invalid booking or payment transitions are accepted
- inventory decreases are protected by transactional constraints
- user notifications and side effects remain secondary to database truth

## Phase 2: Harden async delivery and event handling
Objectives:
- add durable outbox-based publication for integration events
- ensure consumers are idempotent and safe to replay
- protect against duplicate processing and delayed delivery

Tasks:
- define event schema for booking and payment lifecycle events
- persist outbox records atomically with business transactions
- implement a publisher that retries pending records safely
- document consumer idempotency and deduplication rules
- add retryable and dead-letter handling for downstream consumers

Acceptance criteria:
- database writes are durable even when Kafka is unavailable
- event replay does not duplicate side effects
- consumer failure does not corrupt the domain state

## Phase 3: Strengthen rate limiting, tenancy, and access control
Objectives:
- enforce fairness and isolation across users and resource usage
- prevent a single high-volume tenant or actor from monopolizing service capacity
- maintain clean operational boundaries between admin and user actions

Tasks:
- keep Redis-backed shared throttling enabled for distributed protection
- validate role-based access for admin-only catalog and knowledge endpoints
- enforce tenant-aware request validation and ownership rules
- add explicit authorization checks around AI-driven data access

Acceptance criteria:
- request bursts are throttled consistently
- user actions remain scoped to their own tenant and data
- admin actions are isolated from normal user flows

## Phase 4: AI and retrieval hardening
Objectives:
- maintain grounded answers with high visibility into retrieval sources
- prevent unapproved or unsafe content from influencing business decisions

Tasks:
- keep approved knowledge sources for policy and event context
- ensure retrieval is limited to explicit, safe documents
- separate live booking and event status from vector-based memory
- add ingestion safety checks for document replacement and error recovery

Acceptance criteria:
- AI outputs can be traced to approved knowledge and current data
- ingestion cannot silently destroy the last valid knowledge version
- business logic remains grounded in the transactional database, not AI output alone

## Phase 5: Operational readiness and cloud deployment
Objectives:
- make the platform observable and production-friendly
- provide a clear path for cloud deployment

Tasks:
- enable Actuator metrics and health endpoints
- configure Prometheus / Micrometer monitoring
- validate Docker Compose and local runtime dependencies
- prepare a deployment plan for a managed MySQL + Redis + Kafka environment
- document required environment variables and operational runbooks

Acceptance criteria:
- platform health and latency are observable
- deployment values are documented and repeatable
- local and target cloud startup paths are clearly defined

## Recommended sequence
1. Stabilize current tests and build
2. Add outbox and consumer reliability
3. Harden security and tenant isolation
4. Strengthen AI retrieval and grounding
5. Continue gradual service decomposition when a domain boundary is clearly justified

## Definition of done
The project is ready for a next-stage production review when:
- authentication and authorization are enforced consistently
- bookings and inventory are safe under concurrency
- async event flows are durable and idempotent
- AI outputs are grounded and limited by policy
- system health and runtime metrics are visible
- the deployment topology is documented and repeatable
