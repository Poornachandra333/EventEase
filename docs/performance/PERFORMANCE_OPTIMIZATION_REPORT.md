# Performance Optimization Report

This report summarizes measured results from EventEase's Hibernate read-path optimizations. The full report with run details is [here](../performance-benchmark-report.md); methodology and raw summaries are in [BENCHMARK_METHODOLOGY.md](BENCHMARK_METHODOLOGY.md) and [results.csv](results.csv).

## Verified implementation and results

| Optimization | Evidence from the measured workload | Expected technical benefit |
|---|---|---|
| Paged event search fetches the to-one `venue` via `@EntityGraph` | 52 to 2 SQL statements per 50-result page; venue SELECTs 50 to 0; page size and total count unchanged | Removes per-event lazy venue lookups while retaining safe pagination because no collection is fetched |
| Hibernate default lazy batch fetching is 32 | Booking history for 100 bookings with distinct event/ticket associations: 303 to 15 statements; entity fetches 200 to 8; collection fetches 100 to 4 | Groups eligible lazy association loads into fewer SELECTs; not all relationships/workloads necessarily batch |

The latest invocation means were lower for the optimized versions, but the baseline timing varied substantially between invocations and unrelated Docker workloads were present. No general latency percentage or production-performance claim is made; see the detailed report for per-invocation values.

## AI profile-filter experiment

The current working tree's profile finder returned 110 rows from a 1,000-row MySQL fixture, versus 1,000 through `findAll()`. Both paths yielded 100 exact case-sensitive profile matches after application filtering. The database collation was case-insensitive, so 10 uppercase profile variants also matched the SQL predicate. In the latest full harness run, mean repository-read times were 22.397 ms and 9.261 ms, respectively; these are descriptive single-host observations, not a Git-revision comparison. A separate earlier AI-only run is retained in `knowledge-profile-filter-results.csv`.

This result is explicitly a current-checkout query-path experiment, not a comparison of the event-search/booking baseline and optimized Git revisions. It does not provide before/after evidence for the AI filter itself.

## Validation scope

The harness exercises event search, booking history, and the optional AI repository read against isolated MySQL. Booking reservation/idempotency and Kafka publishing are outside the benchmark scope and were not modified for these tests. See the [benchmark report](../performance-benchmark-report.md) for environment, exact values, test commands, and limitations.
