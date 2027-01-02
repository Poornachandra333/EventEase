[CmdletBinding()]
param(
    [string]$BaselineCommit = 'ac3f90c9f63d6b09820e9b46cc93c482eae4d795',
    [string]$OptimizedCommit = '7814cd758bbac53f13da10557f7960cf118f5c1e',
    [ValidateRange(1024, 65535)]
    [int]$MySqlPort = 33127,
    [switch]$KnowledgeProfileOnly
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (git rev-parse --show-toplevel).Trim()
if ($LASTEXITCODE -ne 0 -or -not $repositoryRoot) {
    throw 'Run this script from inside the EventEase Git repository.'
}

$knowledgeRepositoryPath = Join-Path $repositoryRoot 'src\main\java\com\eventease\repository\KnowledgeChunkRepository.java'
if ($KnowledgeProfileOnly -and -not (Test-Path -LiteralPath $knowledgeRepositoryPath)) {
    throw 'The profile-only benchmark requires the local KnowledgeChunkRepository profile-filter implementation.'
}

$dockerInfo = docker info 2>$null
if ($LASTEXITCODE -ne 0) {
    throw 'Docker is unavailable. Start Docker Desktop and retry.'
}

$containerName = 'eventease-performance-' + [guid]::NewGuid().ToString('N').Substring(0, 10)
$benchmarkRoot = Join-Path $env:TEMP ('eventease-performance-' + [guid]::NewGuid().ToString('N'))
$baselineWorktree = Join-Path $benchmarkRoot 'baseline'
$optimizedWorktree = Join-Path $benchmarkRoot 'optimized'
$logsDirectory = Join-Path $benchmarkRoot 'logs'
$resultsFileName = if ($KnowledgeProfileOnly) { 'knowledge-profile-filter-results.csv' } else { 'results.csv' }
$resultsPath = Join-Path $repositoryRoot "docs\performance\$resultsFileName"
$containerStarted = $false
$baselineWorktreeAdded = $false
$optimizedWorktreeAdded = $false
$previousMavenOpts = $env:MAVEN_OPTS
$rootPassword = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$benchmarkPassword = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$csvRows = [System.Collections.Generic.List[object]]::new()

function Add-BenchmarkTests {
    param([string]$WorktreePath)

    $files = @(
        @{
            Source = Join-Path $repositoryRoot 'event-service\src\test\java\com\eventease\eventservice\performance\BenchmarkDatabaseGuard.java'
            Relative = 'event-service\src\test\java\com\eventease\eventservice\performance\BenchmarkDatabaseGuard.java'
        },
        @{
            Source = Join-Path $repositoryRoot 'event-service\src\test\java\com\eventease\eventservice\performance\BenchmarkStatementInspector.java'
            Relative = 'event-service\src\test\java\com\eventease\eventservice\performance\BenchmarkStatementInspector.java'
        },
        @{
            Source = Join-Path $repositoryRoot 'event-service\src\test\java\com\eventease\eventservice\performance\EventSearchBenchmarkIT.java'
            Relative = 'event-service\src\test\java\com\eventease\eventservice\performance\EventSearchBenchmarkIT.java'
        },
        @{
            Source = Join-Path $repositoryRoot 'src\test\java\com\eventease\performance\BenchmarkDatabaseGuard.java'
            Relative = 'src\test\java\com\eventease\performance\BenchmarkDatabaseGuard.java'
        },
        @{
            Source = Join-Path $repositoryRoot 'src\test\java\com\eventease\performance\BookingHistoryBenchmarkIT.java'
            Relative = 'src\test\java\com\eventease\performance\BookingHistoryBenchmarkIT.java'
        }
    )

    foreach ($file in $files) {
        $destination = Join-Path $WorktreePath $file.Relative
        $destinationDirectory = Split-Path -Parent $destination
        New-Item -ItemType Directory -Force -Path $destinationDirectory | Out-Null
        Copy-Item -LiteralPath $file.Source -Destination $destination -Force
    }
}

function Invoke-BenchmarkMaven {
    param(
        [string]$WorkingDirectory,
        [string]$DatabaseName,
        [string]$ProjectFile,
        [string]$TestName,
        [string]$Version,
        [string]$LogName
    )

    $env:DB_URL = "jdbc:mysql://127.0.0.1:${MySqlPort}/${DatabaseName}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
    $env:DB_USERNAME = 'eventease_bench'
    $env:DB_PASSWORD = $benchmarkPassword
    $env:JWT_SECRET = 'local-benchmark-only-signing-key-not-for-production'
    $env:ADMIN_PASSWORD = $benchmarkPassword
    $env:MAVEN_OPTS = '-Xms512m -Xmx1g'

    $logPath = Join-Path $logsDirectory $LogName
    $arguments = @()
    if ($ProjectFile) {
        $arguments += @('-f', $ProjectFile)
    }
    $arguments += @("-Dtest=$TestName", '-DforkCount=0', "-Dbench.version=$Version", 'test')
    Push-Location $WorkingDirectory
    $previousErrorPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & mvn @arguments 2>&1 | Out-File -LiteralPath $logPath -Encoding utf8
        $mavenExit = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorPreference
        Pop-Location
    }

    if ($mavenExit -ne 0) {
        Write-Output "Benchmark failed: $LogName"
        Get-Content -LiteralPath $logPath -Tail 100
        throw "Maven benchmark failed with exit code $mavenExit."
    }

    $summaryLines = Select-String -LiteralPath $logPath -Pattern '^(EVENT_BENCH|BATCH_BENCH|PROFILE_BENCH) ' |
        ForEach-Object { $_.Line }
    if (-not $summaryLines) {
        Get-Content -LiteralPath $logPath -Tail 100
        throw "No benchmark result lines were found in $LogName."
    }

    Write-Output ($summaryLines -join [Environment]::NewLine)
    foreach ($line in $summaryLines) {
        $csvRows.Add((Convert-BenchmarkLineToCsvRow -Line $line -Invocation $Version))
    }
}

function Convert-BenchmarkLineToCsvRow {
    param([string]$Line, [string]$Invocation)

    $values = @{}
    foreach ($match in [regex]::Matches($Line, '([A-Za-z_]+)=([^\s]+)')) {
        $values[$match.Groups[1].Value] = $match.Groups[2].Value
    }
    [pscustomobject]@{
        benchmark = if ($Line.StartsWith('EVENT_BENCH ')) { 'event-search' } elseif ($Line.StartsWith('BATCH_BENCH ')) { 'booking-history' } else { 'knowledge-profile-filter' }
        version = $values['version']
        invocation = $Invocation
        round = $values['label']
        dataset_rows = if ($values.ContainsKey('events')) { $values['events'] } elseif ($values.ContainsKey('bookings')) { $values['bookings'] } else { $values['chunks'] }
        measured_samples = $values['samples']
        average_ms = $values['avg_ms']
        p50_ms = $values['p50_ms']
        p95_ms = $values['p95_ms']
        p99_ms = $values['p99_ms']
        sql_statements_avg = $values['statements_avg']
        select_statements_avg = $values['selects_avg']
        venue_selects_avg = $values['venue_selects_avg']
        entity_fetches_avg = $values['entity_fetch_avg']
        collection_fetches_avg = $values['collection_fetch_avg']
        rows_returned_avg = $values['rows_returned_avg']
        exact_profile_rows_avg = $values['exact_profile_rows_avg']
        configured_batch_size = $values['configured_batch_size']
    }
}

try {
    New-Item -ItemType Directory -Force -Path $benchmarkRoot, $logsDirectory,
        (Split-Path -Parent $resultsPath) | Out-Null
    if (-not $KnowledgeProfileOnly) {
        git -C $repositoryRoot worktree add --detach $baselineWorktree $BaselineCommit
        if ($LASTEXITCODE -ne 0) {
            throw "Could not create baseline worktree at $BaselineCommit."
        }
        $baselineWorktreeAdded = $true

        git -C $repositoryRoot worktree add --detach $optimizedWorktree $OptimizedCommit
        if ($LASTEXITCODE -ne 0) {
            throw "Could not create optimized worktree at $OptimizedCommit."
        }
        $optimizedWorktreeAdded = $true
        Add-BenchmarkTests -WorktreePath $baselineWorktree
        Add-BenchmarkTests -WorktreePath $optimizedWorktree
    }

    & docker run --detach --rm --name $containerName `
        --memory=2g --publish "127.0.0.1:${MySqlPort}:3306" `
        --env "MYSQL_ROOT_PASSWORD=$rootPassword" mysql:8.0 2>&1 |
        Out-File -LiteralPath (Join-Path $logsDirectory 'docker-start.log') -Encoding utf8
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not start the disposable MySQL container.'
    }
    $containerStarted = $true

    $databaseReady = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $previousErrorPreference = $ErrorActionPreference
        try {
            $ErrorActionPreference = 'Continue'
            & docker exec --env "MYSQL_PWD=$rootPassword" $containerName mysql --user=root --batch `
                --skip-column-names --execute='SELECT 1' 2>&1 | Out-Null
            $mysqlCheckExit = $LASTEXITCODE
        }
        finally {
            $ErrorActionPreference = $previousErrorPreference
        }
        if ($mysqlCheckExit -eq 0) {
            $databaseReady = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $databaseReady) {
        throw 'Disposable MySQL did not become ready within 120 seconds.'
    }

    $sql = @"
CREATE DATABASE eventease_event_bench;
CREATE DATABASE eventease_main_bench;
CREATE USER 'eventease_bench'@'%' IDENTIFIED BY '$benchmarkPassword';
GRANT ALL PRIVILEGES ON eventease_event_bench.* TO 'eventease_bench'@'%';
GRANT ALL PRIVILEGES ON eventease_main_bench.* TO 'eventease_bench'@'%';
"@
    & docker exec --env "MYSQL_PWD=$rootPassword" $containerName mysql --user=root --execute=$sql 2>&1 |
        Out-File -LiteralPath (Join-Path $logsDirectory 'database-init.log') -Encoding utf8
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not create isolated benchmark schemas and user.'
    }

    if (-not $KnowledgeProfileOnly) {
        Invoke-BenchmarkMaven -WorkingDirectory $baselineWorktree -DatabaseName 'eventease_event_bench' `
            -ProjectFile 'event-service\pom.xml' -TestName 'EventSearchBenchmarkIT' `
            -Version 'before' -LogName 'event-before.log'
        Invoke-BenchmarkMaven -WorkingDirectory $optimizedWorktree -DatabaseName 'eventease_event_bench' `
            -ProjectFile 'event-service\pom.xml' -TestName 'EventSearchBenchmarkIT' `
            -Version 'after' -LogName 'event-after.log'
        Invoke-BenchmarkMaven -WorkingDirectory $optimizedWorktree -DatabaseName 'eventease_event_bench' `
            -ProjectFile 'event-service\pom.xml' -TestName 'EventSearchBenchmarkIT' `
            -Version 'after-repeat' -LogName 'event-after-repeat.log'
        Invoke-BenchmarkMaven -WorkingDirectory $baselineWorktree -DatabaseName 'eventease_event_bench' `
            -ProjectFile 'event-service\pom.xml' -TestName 'EventSearchBenchmarkIT' `
            -Version 'before-repeat' -LogName 'event-before-repeat.log'

        Invoke-BenchmarkMaven -WorkingDirectory $baselineWorktree -DatabaseName 'eventease_main_bench' `
            -TestName 'BookingHistoryBenchmarkIT' -Version 'before' -LogName 'booking-before.log'
        Invoke-BenchmarkMaven -WorkingDirectory $optimizedWorktree -DatabaseName 'eventease_main_bench' `
            -TestName 'BookingHistoryBenchmarkIT' -Version 'after' -LogName 'booking-after.log'
        Invoke-BenchmarkMaven -WorkingDirectory $optimizedWorktree -DatabaseName 'eventease_main_bench' `
            -TestName 'BookingHistoryBenchmarkIT' -Version 'after-repeat' -LogName 'booking-after-repeat.log'
        Invoke-BenchmarkMaven -WorkingDirectory $baselineWorktree -DatabaseName 'eventease_main_bench' `
            -TestName 'BookingHistoryBenchmarkIT' -Version 'before-repeat' -LogName 'booking-before-repeat.log'
    }

    if (Test-Path -LiteralPath $knowledgeRepositoryPath) {
        Invoke-BenchmarkMaven -WorkingDirectory $repositoryRoot -DatabaseName 'eventease_main_bench' `
            -TestName 'KnowledgeProfileFilterBenchmarkIT' -Version 'working-tree' -LogName 'knowledge-profile-filter.log'
    }
    else {
        Write-Output 'Skipping AI profile benchmark: KnowledgeChunkRepository is not present in this checkout.'
    }

    $csvRows | Export-Csv -LiteralPath $resultsPath -NoTypeInformation -Encoding UTF8
    Write-Output "Sanitized benchmark summaries written to $resultsPath"
}
finally {
    if ($containerStarted) {
        & docker rm --force $containerName 2>&1 | Out-Null
    }
    if ($baselineWorktreeAdded) {
        git -C $repositoryRoot worktree remove --force $baselineWorktree
    }
    if ($optimizedWorktreeAdded) {
        git -C $repositoryRoot worktree remove --force $optimizedWorktree
    }
    if (Test-Path -LiteralPath $benchmarkRoot) {
        Remove-Item -LiteralPath $benchmarkRoot -Recurse -Force
    }
    Remove-Item Env:DB_URL, Env:DB_USERNAME, Env:DB_PASSWORD, Env:JWT_SECRET, Env:ADMIN_PASSWORD -ErrorAction SilentlyContinue
    if ($null -eq $previousMavenOpts) {
        Remove-Item Env:MAVEN_OPTS -ErrorAction SilentlyContinue
    } else {
        $env:MAVEN_OPTS = $previousMavenOpts
    }
}
