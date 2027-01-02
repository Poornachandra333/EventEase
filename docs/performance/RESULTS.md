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
| Statements per 100-booking service call | 303 | 15 | 95.05% |
| Entity fetches | 200 | 8 | 96.00% |
| Collection fetches | 100 | 4 | 96.00% |
| Configured batch size | Not set (`-1`) | 32 | N/A |

Each revision contributed 300 measured calls over two invocations. The fixture uses 100 bookings, 100 items, and distinct event/ticket associations. Three statements are fixed lookup/page/count work; the derived lazy-fetch statement counts are 300 versus 12 (96.00% fewer).

## AI embedding profile: current working-tree experiment

| Metric | `findAll()` | Profile-filter query | Reduction |
|---|---:|---:|---:|
| Rows/entities returned per read | 1,000 | 110 | 89.00% |
| Exact profile matches after Java equality | 100 | 100 | No change |
| SQL statements per read | 1 | 1 | No change |
| Mean latency | 22.397 ms | 9.261 ms | Descriptive only |

This 75-read-per-path experiment is not a before/after Git commit comparison. A case-insensitive database collation matched 10 uppercase variants, which were excluded by the existing case-sensitive Java equality. These values are from the latest full harness run; [knowledge-profile-filter-results.csv](knowledge-profile-filter-results.csv) is a separate earlier run and is not the source for the values above.

## Latency observations

The latest harness run measured two invocations per Git revision, reversing the order for the second comparison. The table reports each invocation's mean separately (event search includes loopback HTTP; booking history is an in-process service call). The raw per-round values are in [results.csv](results.csv).

| Workflow | Baseline invocation 1 | Optimized invocation 1 | Optimized invocation 2 | Baseline invocation 2 |
|---|---:|---:|---:|---:|
| Event search | 64.636 ms | 31.494 ms | 28.349 ms | 64.940 ms |
| Booking history | 309.078 ms | 32.541 ms | 31.327 ms | 290.519 ms |

The large difference between baseline invocations shows substantial host/order variability. Other Docker workloads were present, and host utilization was not controlled. These timings are observations from this machine and synthetic fixture, not a reliable latency percentage or production-performance claim. The query/fetch counts, which remained identical across measured calls, are the stronger evidence.

The AI profile-filter experiment measured a mean of 22.397 ms for `findAll()` and 9.261 ms for the database-filtered path over 75 reads each in the latest full harness run. It is a single working-tree experiment, not a comparison between Git revisions; treat its timing as descriptive only.
