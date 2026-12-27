# Reproducing the Benchmarks

## Requirements

- Windows PowerShell.
- Git with the baseline and optimized commits available locally.
- Docker Desktop running.
- Java 21 and Maven.
- The repository's existing Maven dependencies available.

The script uses a temporary detached worktree for each Git version and a disposable MySQL container bound only to localhost. It creates randomized database credentials, uses dedicated benchmark schema names, and removes its worktrees/container and environment variables in a `finally` block. Do not edit the script to point at a development or production database.

## Full event and batch comparison

Run from the EventEase repository root:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1
```

By default, the script compares parent commit `ac3f90c9f63d6b09820e9b46cc93c482eae4d795` with optimized commit `7814cd758bbac53f13da10557f7960cf118f5c1e`. Override those only when intentionally benchmarking another source pair:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1 `
  -BaselineCommit <baseline-sha> `
  -OptimizedCommit <optimized-sha>
```

The runner writes sanitized output to `docs/performance/results.csv`. It does not stage, commit, or push files.

## Optional AI profile-query experiment

When the current checkout contains the local `KnowledgeChunkRepository` profile-filter implementation, run:

```powershell
.\scripts\performance\Invoke-PerformanceBenchmarks.ps1 -KnowledgeProfileOnly
```

This writes `docs/performance/knowledge-profile-filter-results.csv`. The experiment is not part of the baseline-versus-optimized commit comparison. On a checkout without that local implementation, the profile-only mode stops with an explicit message; a full run skips this optional experiment and still completes event and booking benchmarks.

## What the tests validate

- Event search checks response success, page size, and result total while recording SQL and venue-related fetch counts.
- Booking history exercises read/mapping only, then reads Hibernate's statement and fetch statistics for each measured call.
- AI profile retrieval checks the exact-profile match count and statement count for both query paths.

Run generated reports only against the isolated database created by the script. Latency is local descriptive data; repeat with representative data, controlled load, and independent runs before using it for capacity or SLO decisions.
