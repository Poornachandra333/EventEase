# EventEase Performance Benchmark Report

## Executive summary

The persistent benchmark harness compared the published event-search and Hibernate batch-fetch changes against their parent commit using disposable MySQL databases. It verified stable statement-count reductions on the tested workloads:

| Workflow | Before | After | Change |
|---|---:|---:|---:|
| Event search, 50-result page | 52 SQL statements; 50 venue SELECTs | 2 statements; 0 venue SELECTs | 96.15% fewer statements; venue SELECTs eliminated |
| Booking history, 100-booking page | 303 SQL statements | 15 statements | 95.05% fewer statements |
| AI embedding-profile read, 1,000-row fixture | 1,000 entities returned by `findAll()` | 110 entities returned by profile query | 89.00% fewer entities returned; 100 exact-profile entities in both paths |

These are local synthetic-workload results, not production capacity or SLO claims. Latency was recorded but is descriptive only: the runs were sequential on one host, other Docker workloads were present, and no confidence intervals or independent-machine repetitions were collected. The AI measurement compares two query paths from the current checkout, not two Git revisions; it is separate from the event-search/booking baseline-versus-optimized comparison.

## Compared source versions

| Label | Commit | Relevant code |
|---|---|---|
| Before | `ac3f90c9f63d6b09820e9b46cc93c482eae4d795` | Parent of the published optimizations |
| After | `7814cd758bbac53f13da10557f7960cf118f5c1e` | Event search entity graph and Hibernate batch-fetch default of 32 |

The source diff confirmed `@EntityGraph(attributePaths = "venue")` on the paginated specification search method and `hibernate.default_batch_fetch_size: 32` in application configuration. The benchmark does not change application mappings or booking behavior.

## Environment and fixture

| Item | Value |
|---|---|
| Host OS | Windows 11, build `10.0.26300` |
| CPU | Intel Core i7-11800H, 8 cores / 16 logical processors |
| Host memory | 15.77 GiB |
| Java / Maven | Java 21.0.10 / Maven 3.9.12 |
| Docker | Docker Engine 29.2.1 |
| Database | MySQL 8.0.45, disposable container, 2 GiB memory limit |
| Test JVM | `-Xms512m -Xmx1g`, Maven in-process (`-DforkCount=0`) |
| Database/cache state | Fresh benchmark schemas/data for tests; no concurrent benchmark load, but unrelated Docker workloads were present and host utilization was not controlled. Event search has no cache in this path; Spring caching is disabled for booking history. |

The event fixture contained 2,000 published events and 200 venues. Requests used category `performance-bench`, alternating pages 0 and 1, size 50, sorted by `eventDate,asc`. Each page response checked its page number, first expected event, page size, and total. Each invocation warmed up with 20 requests and measured 3 rounds of 100 requests. The baseline and optimized invocation order was repeated in reverse; each version therefore contributed 600 measured requests.

The booking fixture contained 100 bookings and booking items for the same user, with 100 distinct events and ticket types. It exercised the existing `BookingService.getUserBookings` read and DTO-mapping workflow, not reservation or cancellation. Each invocation used 20 warm-ups and 3 rounds of 50 calls. Each version contributed 300 measured calls across the two invocation orders.

The AI fixture contained 1,000 knowledge chunks: 100 with the exact requested profile, 10 uppercase case variants, and 890 legacy profiles. It measured `findAll()` against the repository's profile-filter query in the current worktree. There were 5 warm-ups per query path and 3 rounds of 25 reads per path (75 measured reads each). The MySQL collation matched the uppercase variants in the database; the existing exact, case-sensitive Java equality retained 100 exact-profile results after retrieval.

## Results

### Event search

| Metric | Before | After | Reduction |
|---|---:|---:|---:|
| SQL statements / SELECTs per request | 52 | 2 | 96.15% |
| Venue-related SELECTs per request | 50 | 0 | 100% |
| Hibernate entity fetches per request | 50 | 0 | 100% |

The two remaining SQL statements are the page query and total-count query. The 50-event page and total of 2,000 results were validated. The SQL-statement counts were constant across all measured requests.

### Booking-history lazy fetching

| Metric | Before | After | Reduction |
|---|---:|---:|---:|
| SQL statements per 100-booking service call | 303 | 15 | 95.05% |
| Entity fetches per service call | 200 | 8 | 96.00% |
| Collection fetches per service call | 100 | 4 | 96.00% |
| Configured default batch-fetch size | Not set (`-1`) | 32 | Not a percentage metric |

The benchmark observed 3 fixed statements for the user lookup, page query, and count query. Subtracting these from the statement totals gives 300 versus 12 lazy-fetch statements (96.00% fewer) for this fixture/workflow. This breakdown is derived from the fixed query count; it is not a packet-level database round-trip measurement.

### AI embedding-profile retrieval (working-tree experiment)

| Metric | Unfiltered `findAll()` | Database-filtered finder | Reduction |
|---|---:|---:|---:|
| Entities returned per read | 1,000 | 110 | 89.00% |
| Exact-profile entities after application equality check | 100 | 100 | No behavior change in fixture |
| SQL statements per read | 1 | 1 | 0% |

The case-insensitive MySQL collation returned 10 additional uppercase profile variants from the database predicate. Application-side exact equality still retained only the 100 case-sensitive matches. The measurement demonstrates reduced rows/entities materialized by the repository path; it does not demonstrate fewer SQL statements or a before/after Git commit comparison.

### Latency observations

The latest harness run reports each invocation mean separately. The second invocation reverses the baseline/optimized order. Event latency includes local HTTP transport and JSON handling; booking and AI timings are in-process operations. Do not compare latency across workflows.

| Workflow | Baseline invocation 1 | Optimized invocation 1 | Optimized invocation 2 | Baseline invocation 2 |
|---|---:|---:|---:|---:|
| Event HTTP mean | 64.636 ms | 31.494 ms | 28.349 ms | 64.940 ms |
| Booking service-call mean | 309.078 ms | 32.541 ms | 31.327 ms | 290.519 ms |
| AI repository-read mean (working-tree experiment) | 22.397 ms (`findAll`) | 9.261 ms (filtered) | — | — |

The baseline means changed substantially between invocations, and unrelated Docker workloads were present while host utilization was not controlled. No latency percentage is claimed; these timings are specific observations rather than reliable estimates of a general improvement. The stable SQL/fetch counts are stronger evidence. AI timing comes from one working-tree experiment with 75 alternating reads per path, not a two-revision comparison.

## Method and evidence

Run the checked-in PowerShell harness from the repository root:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1
```

It creates detached temporary worktrees for the two commits, injects test-only benchmark classes into those worktrees, creates an isolated disposable MySQL container and schemas, runs the same fixture/workflow against both revisions, writes sanitized summaries to `docs/performance/results.csv`, and removes its temporary resources in `finally`. Hibernate statistics and a test-only statement inspector collect SQL/fetch counts. The script does not use or print production credentials.

For the optional AI working-tree-only experiment:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1 -KnowledgeProfileOnly
```

This requires the local `KnowledgeChunkRepository` profile-filter implementation; it intentionally fails with an explanation if that source is absent. See [methodology](performance/BENCHMARK_METHODOLOGY.md), [results](performance/RESULTS.md), and [reproduction guide](performance/REPRODUCING_BENCHMARKS.md).

## Correctness and limitations

- Event response status, page size, and total count were checked; the graph removes venue lazy fetches without fetching a collection or changing the page.
- Booking history was measured using the existing read path only. Booking reservation, cancellation, idempotency, and Kafka workflows were not executed or changed.
- AI profile filtering preserved exact-case selection in the tested MySQL collation fixture, but the AI source code was uncommitted during this measurement and is not included in the published optimization commit.
- SQL statement counts are Hibernate prepared-statement counts, not network packets or measured database round trips.
- Synthetic data, sequential requests, a single host, unrelated Docker workloads, uncontrolled host utilization, and the absence of confidence intervals limit latency conclusions. No production-like concurrent load test was performed.
- The AI repository timing compares query strategies in one working tree and is not directly attributable to the published Hibernate commit. `performance/knowledge-profile-filter-results.csv` contains a separate earlier AI-only run; the latest full-harness AI values above come from `performance/results.csv`.

## Conclusion

The event-search entity graph eliminated 50 venue SELECTs per tested page and reduced statements from 52 to 2. A batch size of 32 reduced booking-history statements from 303 to 15 in the tested 100-booking workflow with distinct related entities. The AI repository filter returned 110 instead of 1,000 rows while preserving 100 exact-profile results, but this is a working-tree experiment rather than a published before/after commit comparison. The latest invocation means were lower for the optimized versions, but varied materially between baseline runs; no latency percentage or production-performance claim is supported.
