# Benchmark Results

The detailed environment, setup, methodology, and limitations are in the [benchmark report](../performance-benchmark-report.md) and [methodology](BENCHMARK_METHODOLOGY.md). Machine-readable summaries from the most recent full harness run are in [results.csv](results.csv).

## Event search: baseline vs optimized commit

| Metric | Before | After | Reduction |
|---|---:|---:|---:|
| SQL statements / SELECTs per request | 52 | 2 | 96.15% |
| Venue SELECTs per request | 50 | 0 | 100% |
| Entity fetches per request | 50 | 0 | 100% |

Each revision contributed 600 requests over two invocations. The two remaining statements are the page query and count query; the page and total count were verified unchanged.

## Booking-history batch fetching: baseline vs optimized commit

| Metric | Before | After | Reduction |
|---|---:|---:|---:|
| Statements per 100-booking service call | 204 | 12 | 94.12% |
| Entity fetches | 101 | 5 | 95.05% |
| Collection fetches | 100 | 4 | 96.00% |
| Configured batch size | Not set (`-1`) | 32 | N/A |

Each revision contributed 300 measured calls over two invocations. Three statements are fixed lookup/page/count work; the derived lazy-fetch statement counts are 201 versus 9 (95.52% fewer).

## AI embedding profile: current working-tree experiment

| Metric | `findAll()` | Profile-filter query | Reduction |
|---|---:|---:|---:|
| Rows/entities returned per read | 1,000 | 110 | 89.00% |
| Exact profile matches after Java equality | 100 | 100 | No change |
| SQL statements per read | 1 | 1 | No change |

This 75-read-per-path experiment is not a before/after Git commit comparison. A case-insensitive database collation matched 10 uppercase variants, which were excluded by the existing case-sensitive Java equality.

## Latency

Latency values were actually measured; the following percentage reductions are descriptive calculations only, not statistically conclusive performance claims.

| Workflow / metric | Before | After | Descriptive reduction |
|---|---:|---:|---:|
| Event mean HTTP latency | 57.567 ms | 26.519 ms | 53.93% |
| Event p50 | 54.562 ms | 25.351 ms | 53.54% |
| Event p95 | 77.248 ms | 36.985 ms | 52.12% |
| Event p99 | 92.729 ms | 43.612 ms | 52.97% |
| Booking mean service-call latency | 191.529 ms | 29.842 ms | 84.42% |
| Booking p50 | 177.288 ms | 28.346 ms | 84.01% |
| Booking p95 | 276.143 ms | 41.709 ms | 84.90% |
| AI mean repository-read latency (working tree) | 13.697 ms | 7.049 ms | 48.54% |
| AI p50 (working tree) | 12.493 ms | 6.400 ms | 48.77% |
| AI p95 (working tree) | 19.026 ms | 9.828 ms | 48.34% |

For event and booking, displayed latency is the arithmetic mean of the two invocation summaries; p50/p95/p99 entries are averages of per-invocation percentiles, not percentiles over pooled observations. AI metrics are from one invocation with 75 alternating samples per path. Results are workload- and host-specific; no production-scale or statistically significant latency conclusion is supported.
