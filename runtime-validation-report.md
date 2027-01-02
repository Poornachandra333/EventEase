# Runtime Validation Report

**Generated:** 2027-01-02
**Target:** EventEase repository

## Summary

| Check | Status | Exit code | Details |
|---|---|---:|---|
| Main backend tests | PASS | 0 | `mvn -DforkCount=0 test`: 28 passed, 0 failed, 0 skipped |
| Event Service tests | PASS | 0 | `mvn -f event-service\pom.xml test`: 25 passed, 0 failed, 0 skipped |
| Frontend production build | PASS | 0 | `npm run build`: TypeScript compilation and Vite production build completed |
| Frontend lint | PASS (warnings) | 0 | `npm run lint`: 0 errors and 8 warnings in existing files |
| Compose configuration | PASS | 0 | `docker compose config --quiet` with process-only placeholder values |
| Docker / Node / Playwright CLI | AVAILABLE | 0 | Docker Engine 29.2.1; Node.js v24.12.0; Playwright CLI v1.66.1 |
| Query-performance harness | PASS | 0 | Isolated MySQL run completed; event search 52→2 statements, booking history 303→15; CSV contains two invocations per revision and the AI profile experiment |
| Full application startup | UNVERIFIED | n/a | No full Compose startup was performed |
| Browser E2E | UNVERIFIED | n/a | No Playwright test suite or browser flow was run |

**Overall:** PARTIAL — the backend suites, Event Service suite, frontend build, Compose syntax, and query-count benchmark evidence were verified. Full-stack startup, live provider integrations, and browser behavior remain unverified.

## Test Evidence

- Main backend Surefire suite: 28 tests, including booking cancellation/payment failure behavior, idempotency, JWT key validation, AI document/retrieval paths, and mocked Redis rate-limit behavior. The root suite was run in-process with `-DforkCount=0`.
- Event Service Surefire suite: 25 tests, including catalog behavior, paginated event search, JWT key validation, and mocked Redis rate-limit behavior.
- Frontend TypeScript/Vite production build completed successfully. Oxlint exited 0 with 8 warnings. Playwright was available through `npx`, but this project has no browser E2E suite and no browser flow was executed.
- Docker daemon availability was verified, the MySQL 8.0.45 image was used by the benchmark harness, and Compose configuration parsed successfully. Config parsing does not start the stack.
- The benchmark harness exited 0 after exercising isolated MySQL for the two compared query paths. It verified event search at 52 versus 2 prepared statements per 50-event page (50 versus 0 venue SELECTs) and booking history at 303 versus 15 statements per 100-booking call. The recorded latency means varied across baseline invocations; see [the benchmark report](docs/performance-benchmark-report.md) for exact values and fixture caveats.

## Runtime Gaps

- The full Compose application was not started, so combined backend/Event Service/frontend startup and live end-to-end booking/payment flows remain unverified.
- Redis atomicity across concurrent requests or service instances was not verified against live Redis in this final validation.
- Kafka durable delivery, Gemini ingestion/generation, and a real payment provider are not covered; the payment implementation remains simulated.
- Booking concurrency protections have unit-level coverage but were not stress-tested against concurrent requests on the production database.
- No browser E2E suite, test-coverage report, or production-like load test was run.
