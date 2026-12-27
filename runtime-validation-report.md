# Runtime Validation Report

**Generated:** 2026-10-12  
**Target:** EventEase

## Summary

| Step | Status | Exit code | Details |
|---|---|---:|---|
| Main backend tests | PASS | 0 | `mvn test`: 21 passed, 0 failed, 0 skipped |
| Event Service tests | PASS | 0 | `mvn -f event-service\pom.xml test`: 23 passed, 0 failed, 0 skipped |
| Frontend build | PASS | 0 | `npm run build`: TypeScript and Vite production build completed |
| Compose validation | PASS | 0 | `docker compose config --quiet` |
| Diff validation | PASS | 0 | `git diff --check` |
| Application startup | UNVERIFIED | n/a | Not attempted; prior authorized MySQL connection was rejected, and the Docker daemon is unavailable. No repeated credential attempt was made. |
| Live integration / browser E2E | UNVERIFIED | n/a | No backend startup, MySQL/Redis/Gemini integration, or browser flow was run. |

**Overall:** PARTIAL — source-level tests and builds pass; live runtime behavior remains unverified.

## Test Evidence

- Main backend Surefire suite: 21 tests, including booking idempotency, AI prompt handling, RAG ingestion/retrieval/embedding task types, and mocked Redis rate-limit behavior.
- Event Service Surefire suite: 23 tests, including catalog behavior and mocked Redis `429`/`503` behavior.
- Frontend production build completed successfully.
- Compose YAML parsed successfully; this does not start containers.
- No Testcontainers or Redis-backed concurrency tests ran because Docker is unavailable.

## Runtime Gaps

- MySQL-backed schema creation and RAG persistence were not exercised.
- Redis atomicity across concurrent requests or service instances was not exercised against a live Redis server.
- Gemini ingestion and generation were not exercised with a real provider key.
- The main backend, Event Service, and React application were not run together; booking, payment, and browser flows remain unverified.
- Browser binaries were installed, but no Playwright test suite or browser E2E flow was executed.
- The prior MySQL access-denied blocker must be resolved by an authorized administrator before live startup is retried.
