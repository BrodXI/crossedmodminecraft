# Analyze an existing runGameTest log. Does not start Minecraft or Gradle.
# Example: powershell.exe -NoProfile -File tools/pursuit30-evidence.ps1 -LogPath build/run/gameTest/logs/latest.log -OutputDirectory build/pursuit30-evidence
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$LogPath,
    [Parameter(Mandatory = $true)][string]$OutputDirectory
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$groundPath = Join-Path $repo 'src/gametest/java/com/branrod/crossednomad/gametest/NamedCrewGroundPursuit30GameTests.java'
$canopyPath = Join-Path $repo 'src/gametest/java/com/branrod/crossednomad/gametest/NamedCrewCanopyPursuit30GameTests.java'
$log = (Resolve-Path -LiteralPath $LogPath).ProviderPath
$output = [System.IO.Path]::GetFullPath($OutputDirectory)
$logSha256 = (Get-FileHash -LiteralPath $log -Algorithm SHA256).Hash
$groundSha256 = (Get-FileHash -LiteralPath $groundPath -Algorithm SHA256).Hash
$canopySha256 = (Get-FileHash -LiteralPath $canopyPath -Algorithm SHA256).Hash

function Assert-Fifteen([string[]]$ids, [string]$category) {
    if ($ids.Count -ne 15 -or @($ids | Select-Object -Unique).Count -ne 15) {
        throw "Expected 15 distinct $category cases, found $($ids.Count)."
    }
}

function Convert-Metric([string]$value) {
    if ($value -ceq 'true') { return $true }
    if ($value -ceq 'false') { return $false }
    $integer = 0L
    if ($value -cmatch '^-?\d+$' -and [long]::TryParse($value, [ref]$integer)) {
        return $integer
    }
    $number = 0.0
    if ($value -cmatch '^-?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$' -and
        [double]::TryParse($value, [System.Globalization.NumberStyles]::Float,
            [System.Globalization.CultureInfo]::InvariantCulture, [ref]$number)) {
        return $number
    }
    return $value
}

function Parse-Metrics([string]$line) {
    $metrics = [ordered]@{}
    foreach ($found in [regex]::Matches($line, '(?<![A-Za-z0-9_])(?<key>[A-Za-z_][A-Za-z0-9_]*)=(?<value>\S+)')) {
        $metrics[$found.Groups['key'].Value] = Convert-Metric $found.Groups['value'].Value
    }
    return $metrics
}

$groundText = [System.IO.File]::ReadAllText($groundPath)
$canopyText = [System.IO.File]::ReadAllText($canopyPath)
$groundIds = @([regex]::Matches($groundText, 'spec\(\s*"(?<id>G\d{2}_[A-Z0-9_]+)"') |
    ForEach-Object { $_.Groups['id'].Value })
Assert-Fifteen $groundIds 'ground'
$groundBatches = @{}
foreach ($found in [regex]::Matches($groundText, 'batchId\s*=\s*"(?<batch>pursuit30_g(?<number>\d{2})_[a-z0-9_]+)"')) {
    $number = $found.Groups['number'].Value
    if ($groundBatches.ContainsKey($number)) { throw "Duplicate ground batch G$number" }
    $groundBatches[$number] = $found.Groups['batch'].Value
}
if ($groundBatches.Count -ne 15) { throw 'Expected 15 unique ground batch IDs.' }

$cases = New-Object 'System.Collections.Generic.List[object]'
foreach ($id in $groundIds) {
    $number = [regex]::Match($id, '^G(?<number>\d{2})_').Groups['number'].Value
    if (-not $groundBatches.ContainsKey($number)) { throw "Missing batch for $id" }
    $cases.Add([pscustomobject]@{ case_id=$id; category='ground'; batch_id=$groundBatches[$number]; source_path=$groundPath })
}

$enum = [regex]::Match($canopyText, 'private\s+enum\s+Case\s*\{(?<items>[^}]*)\}',
    [System.Text.RegularExpressions.RegexOptions]::Singleline)
if (-not $enum.Success) { throw 'Canopy Case enum not found.' }
$canopyIds = @([regex]::Matches($enum.Groups['items'].Value, '\b[A-Z][A-Z0-9_]*\b') |
    ForEach-Object { $_.Value })
Assert-Fifteen $canopyIds 'canopy'
$canopyBatches = @{}
foreach ($found in [regex]::Matches($canopyText,
        '@GameTest\((?<annotation>[^)]*)\)\s*public\s+void\s+\w+\s*\([^)]*\)\s*\{\s*run\(context,\s*Case\.(?<id>[A-Z0-9_]+)\)',
        [System.Text.RegularExpressions.RegexOptions]::Singleline)) {
    $id = $found.Groups['id'].Value
    $batch = [regex]::Match($found.Groups['annotation'].Value, 'batchId\s*=\s*"(?<batch>pursuit30_[a-z0-9_]+)"')
    if (-not $batch.Success -or $canopyBatches.ContainsKey($id)) { throw "Duplicate/missing batch for $id" }
    $canopyBatches[$id] = $batch.Groups['batch'].Value
}
if ($canopyBatches.Count -ne 15) { throw 'Expected 15 canopy GameTest method mappings.' }
foreach ($id in $canopyIds) {
    if (-not $canopyBatches.ContainsKey($id)) { throw "Missing canopy GameTest for $id" }
    $cases.Add([pscustomobject]@{ case_id=$id; category='canopy'; batch_id=$canopyBatches[$id]; source_path=$canopyPath })
}

$known = @{}
$batchToCase = @{}
$observations = @{}
$traces = @{}
foreach ($test in $cases) {
    if ($known.ContainsKey($test.case_id) -or $batchToCase.ContainsKey($test.batch_id)) {
        throw "Repeated case or batch: $($test.case_id)"
    }
    $known[$test.case_id] = $test
    $batchToCase[$test.batch_id] = $test.case_id
    $observations[$test.case_id] = New-Object 'System.Collections.Generic.List[object]'
    $traces[$test.case_id] = New-Object 'System.Collections.Generic.List[object]'
}
if ($cases.Count -ne 30) { throw "Expected 30 cases; got $($cases.Count)." }

$seenBatches = @{}
$lineNo = 0
foreach ($line in [System.IO.File]::ReadLines($log)) {
    $lineNo++
    $batch = [regex]::Match($line, "Running test batch\s+'(?<name>[^']+)'")
    if ($batch.Success) {
        $batchName = $batch.Groups['name'].Value -replace ':\d+$', ''
        if ($batchToCase.ContainsKey($batchName)) { $seenBatches[$batchName] = $true }
    }
    if ($line.Contains('PURSUIT30_TRACE')) {
        $traceIdHit = [regex]::Match($line, '\bid=(?<id>[A-Z][A-Z0-9_]+)\b')
        if ($traceIdHit.Success -and $known.ContainsKey($traceIdHit.Groups['id'].Value)) {
            $traceId = $traceIdHit.Groups['id'].Value
            $traceMetrics = Parse-Metrics $line
            $traces[$traceId].Add([pscustomobject]@{
                line_number = $lineNo
                tick = $(if ($traceMetrics.Contains('tick')) { $traceMetrics['tick'] } else { $null })
                actorLocal = $(if ($traceMetrics.Contains('actorLocal')) { $traceMetrics['actorLocal'] } else { $null })
                runnerLocal = $(if ($traceMetrics.Contains('runnerLocal')) { $traceMetrics['runnerLocal'] } else { $null })
                metrics = $traceMetrics
                raw_line = $line
            })
        }
        continue
    }
    $kind = ''
    if ($line.Contains('PURSUIT30_INVALID_FIXTURE')) { $kind = 'INVALID_FIXTURE' }
    elseif ($line.Contains('PURSUIT30_FAIL')) { $kind = 'FAIL' }
    elseif ($line.Contains('PURSUIT30_RESULT')) { $kind = 'RESULT' }
    if ($kind -eq '') { continue }
    $idHit = [regex]::Match($line, '\bid=(?<id>[A-Z][A-Z0-9_]+)\b')
    if (-not $idHit.Success -or -not $known.ContainsKey($idHit.Groups['id'].Value)) { continue }
    $id = $idHit.Groups['id'].Value
    $reasonHit = [regex]::Match($line, '\breason=(?<reason>.*?)(?=\s+id=|$)')
    $reason = if ($reasonHit.Success) { $reasonHit.Groups['reason'].Value.Trim() } else { '' }
    $observations[$id].Add([pscustomobject]@{
        type = $kind
        line_number = $lineNo
        reason = $reason
        metrics = (Parse-Metrics $line)
        raw_line = $line
    })
}

New-Item -ItemType Directory -Path $output -Force | Out-Null
$rows = New-Object 'System.Collections.Generic.List[object]'
foreach ($test in $cases) {
    $found = @($observations[$test.case_id].ToArray())
    $caseTraces = @($traces[$test.case_id].ToArray())
    $passes = @($found | Where-Object { $_.type -eq 'RESULT' -and
        (-not $_.metrics.Contains('pass') -or $_.metrics['pass'] -eq $true) })
    $fails = @($found | Where-Object { $_.type -eq 'FAIL' -or
        ($_.type -eq 'RESULT' -and $_.metrics.Contains('pass') -and $_.metrics['pass'] -ne $true) })
    $invalids = @($found | Where-Object { $_.type -eq 'INVALID_FIXTURE' })
    $batchSeen = $seenBatches.ContainsKey($test.batch_id)
    $status = 'UNKNOWN'
    $reason = 'Missing explicit success/failure marker'
    if ($fails.Count -gt 0) {
        $status = 'FAIL'
        $reason = 'Explicit failure marker'
    } elseif ($invalids.Count -gt 0) {
        $reason = 'Invalid fixture: pursuit outcome not assessable'
    } elseif ($passes.Count -gt 0 -and $batchSeen) {
        $status = 'PASS'
        $reason = 'Success marker with matching test batch'
    } elseif ($passes.Count -gt 0) {
        $reason = 'Success marker but test batch not observed'
    }

    $chosen = $null
    if ($fails.Count -gt 0) { $chosen = $fails[$fails.Count - 1] }
    elseif ($invalids.Count -gt 0) { $chosen = $invalids[$invalids.Count - 1] }
    elseif ($passes.Count -gt 0) { $chosen = $passes[$passes.Count - 1] }
    $metrics = [ordered]@{}
    if ($null -ne $chosen) {
        foreach ($key in $chosen.metrics.Keys) { $metrics[$key] = $chosen.metrics[$key] }
        if (-not [string]::IsNullOrWhiteSpace($chosen.reason)) { $reason = $chosen.reason }
    }
    $detail = [pscustomobject]@{
        case_id = $test.case_id
        category = $test.category
        batch_id = $test.batch_id
        status = $status
        reason = $reason
        batch_seen = $batchSeen
        pass_receipts = $passes.Count
        fail_receipts = $fails.Count
        invalid_fixture_receipts = $invalids.Count
        trace_count = $caseTraces.Count
        metrics = $metrics
        receipts = $found
        traces = $caseTraces
        log_path = $log
        source_path = $test.source_path
        log_sha256 = $logSha256
        source_sha256 = $(if ($test.category -eq 'ground') { $groundSha256 } else { $canopySha256 })
    }
    $row = [pscustomobject]@{
        case_id=$test.case_id; category=$test.category; batch_id=$test.batch_id
        status=$status; reason=$reason; batch_seen=$batchSeen
        pass_receipts=$passes.Count; fail_receipts=$fails.Count
        invalid_fixture_receipts=$invalids.Count; trace_count=$caseTraces.Count; log_path=$log
        log_sha256=$logSha256
    }
    $rows.Add($row)
    $flat = [ordered]@{
        case_id=$test.case_id; category=$test.category; batch_id=$test.batch_id
        status=$status; reason=$reason; batch_seen=$batchSeen; trace_count=$caseTraces.Count
        log_path=$log; log_sha256=$logSha256
    }
    foreach ($key in $metrics.Keys) { $flat['metric_' + $key] = $metrics[$key] }
    $base = Join-Path $output $test.case_id
    [pscustomobject]$flat | Export-Csv -LiteralPath ($base + '.csv') -NoTypeInformation -Encoding UTF8
    $detail | ConvertTo-Json -Depth 16 | Set-Content -LiteralPath ($base + '.json') -Encoding UTF8
    if ($caseTraces.Count -gt 0) {
        @($caseTraces | ForEach-Object {
            [pscustomobject]@{
                case_id = $test.case_id
                line_number = $_.line_number
                tick = $_.tick
                actorLocal = $_.actorLocal
                runnerLocal = $_.runnerLocal
                metrics_json = ($_.metrics | ConvertTo-Json -Depth 8 -Compress)
                raw_line = $_.raw_line
            }
        }) | Export-Csv -LiteralPath ($base + '.trace.csv') -NoTypeInformation -Encoding UTF8
    }
}

$passed = @($rows | Where-Object { $_.status -eq 'PASS' }).Count
$failed = @($rows | Where-Object { $_.status -eq 'FAIL' }).Count
$unknown = @($rows | Where-Object { $_.status -eq 'UNKNOWN' }).Count
$invalid = @($rows | Where-Object { $_.invalid_fixture_receipts -gt 0 }).Count
$totalTraces = 0
foreach ($test in $cases) { $totalTraces += $traces[$test.case_id].Count }
$summary = [pscustomobject]@{
    log_path = $log
    log_sha256 = $logSha256
    ground_source_sha256 = $groundSha256
    canopy_source_sha256 = $canopySha256
    generated_utc = (Get-Date).ToUniversalTime().ToString('o')
    total = $rows.Count; passed = $passed; failed = $failed; unknown = $unknown
    invalid_fixture_receipts = $invalid
    trace_count = $totalTraces
    all_30_verified = ($passed -eq 30 -and $failed -eq 0 -and $unknown -eq 0)
    cases = @($rows.ToArray())
}
$rows | Export-Csv -LiteralPath (Join-Path $output 'pursuit30-summary.csv') -NoTypeInformation -Encoding UTF8
$summary | ConvertTo-Json -Depth 16 | Set-Content -LiteralPath (Join-Path $output 'pursuit30-summary.json') -Encoding UTF8
Write-Output ("Pursuit30: PASS={0} FAIL={1} UNKNOWN={2} INVALID_FIXTURE={3} Verified30={4}" -f $passed, $failed, $unknown, $invalid, $summary.all_30_verified)
Write-Output ("Log: " + $log)
Write-Output ("Artifacts: " + $output)
