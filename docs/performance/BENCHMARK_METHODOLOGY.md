# Benchmark Methodology

## Source revisions

The event-search and batch-fetch comparison uses:

- Before: parent commit `ac3f90c9f63d6b09820e9b46cc93c482eae4d795`.
- After: optimization commit `7814cd758bbac53f13da10557f7960cf118f5c1e`.

The source diff was inspected before measuring: the latter adds `@EntityGraph(attributePaths = "venue")` to paged specification event search and sets Hibernate's `default_batch_fetch_size` to 32. The AI query experiment is different: it compares `findAll()` and the profile finder in the current local working tree, not two commits.

## Environment

Windows 11 build `10.0.26300`; Intel Core i7-11800H (8 cores / 16 logical processors); 15.77 GiB host RAM; Java 21.0.10; Maven 3.9.12; Docker Engine 29.2.1; MySQL 8.0.45 in a disposable container limited to 2 GiB. Maven ran in-process using `-Xms512m -Xmx1g` and `-DforkCount=0`.

The harness provisions isolated schemas in a fresh container and initializes fixtures for each test context. No benchmark invocations overlap, but unrelated Docker workloads were running during the latest timing run and host utilization was not controlled. The event path is uncached in the tested service; Spring caching is disabled for booking history. The AI test uses a JPA test context and no application cache.

## Workloads and collection

### Event search

The real HTTP endpoint is requested with category `performance-bench`, alternating pages 0 and 1, size 50, and sort `eventDate,asc`. The test fixture has 2,000 published events and 200 venues. Each page response checks the requested page number, 50 results, 2,000 total results, and its first expected event. It performs 20 warm-ups, then 3 rounds of 100 measured HTTP requests per invocation. Both versions are invoked twice, reversing the comparison order on the second invocation (600 measured requests per version total).

The test checks HTTP success, 50 returned events, and 2,000 total results. Hibernate statement statistics and a test-only SQL statement inspector record statement/SELECT and venue SELECT counts. Latency includes loopback HTTP and response serialization.

### Booking history

The test invokes the existing booking-history service and DTO mapper for a 100-booking page and fixture. Each of the 100 bookings has one item, with its own distinct event and ticket type, and the response mapper is checked against each expected event title. It performs 20 warm-ups and 3 rounds of 50 measured service calls per invocation. Two invocations per revision use reversed order (300 calls per version total). Hibernate statistics capture prepared statements and entity/collection fetches; statistics are cleared for each measured service call. Latency excludes HTTP transport.

### AI profile retrieval

This optional experiment populates 1,000 chunks: 100 exact profile matches, 10 uppercase variants, and 890 legacy profiles. It warms each query path 5 times and alternates the order of `findAll()` and the profile finder across 3 rounds of 25 reads (75 reads per path). It measures repository materialization plus exact application equality filtering. One SQL statement was executed per read in both paths. MySQL's case-insensitive comparison returned 110 rows from the profile finder, while Java's case-sensitive equality retained the 100 exact matches.

AI output is only applicable to the local working-tree implementation; it is not a two-commit comparison.

## Calculations and reliability

For statement counts, entity counts, and other simple totals, reduction is `(before - after) / before * 100`. The latency report retains each invocation-level mean separately rather than averaging across materially different runs. No confidence intervals, randomized run order, independent host repetitions, or representative production load were collected.

The SQL statement totals are Hibernate prepared-statement counts. They do not measure wire-level round trips. Stable query counts across samples provide stronger evidence than the timings. The small synthetic fixtures, local database, JVM/DB warm-up, sequential samples, and uncontrolled host load limit latency conclusions; do not derive a general latency percentage from these runs.
