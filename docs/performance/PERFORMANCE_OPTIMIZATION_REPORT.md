# Performance Optimization Report

This report summarizes measured results from EventEase's Hibernate read-path optimizations. The full report with run details is [here](../performance-benchmark-report.md); methodology and raw summaries are in [BENCHMARK_METHODOLOGY.md](BENCHMARK_METHODOLOGY.md) and [results.csv](results.csv).

## Verified implementation and results

| Optimization | Evidence from the measured workload | Expected technical benefit |
|---|---|---|
| Paged event search fetches the to-one `venue` via `@EntityGraph` | 52 to 2 SQL statements per 50-result page; venue SELECTs 50 to 0; page size and total count unchanged | Removes per-event lazy venue lookups while retaining safe pagination because no collection is fetched |
| Hibernate default lazy batch fetching is 32 | Booking history for 100 bookings: 204 to 12 statements; entity fetches 101 to 5; collection fetches 100 to 4 | Groups eligible lazy association loads into fewer SELECTs; not all relationships/workloads necessarily batch |

Observed latency reductions are documented as descriptive local measurements only. The sequential synthetic tests do not establish production or statistically significant latency improvements.

## AI profile-filter experiment

The current working tree's profile finder returned 110 rows from a 1,000-row MySQL fixture, versus 1,000 through `findAll()`. Both paths yielded 100 exact case-sensitive profile matches after application filtering. The database collation was case-insensitive, so 10 uppercase profile variants also matched the SQL predicate.

This result is explicitly a current-working-tree query-path experiment, not a comparison of the published baseline and optimized Git commits. The AI source implementation was uncommitted at measurement time and is not included in commit `7814cd758bbac53f13da10557f7960cf118f5c1e`.

## Validation scope

The harness exercises event search, booking history, and the optional AI repository read against isolated MySQL. Booking reservation/idempotency and Kafka publishing are outside the benchmark scope and were not modified for these tests. See the [benchmark report](../performance-benchmark-report.md) for environment, exact values, test commands, and limitations.
