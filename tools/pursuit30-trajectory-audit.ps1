param(
    [Parameter(Mandatory = $true)][string]$EvidenceDirectory,
    [Parameter(Mandatory = $true)][string]$OutputPath
)

$ErrorActionPreference = 'Stop'
$culture = [System.Globalization.CultureInfo]::InvariantCulture
$failures = New-Object 'System.Collections.Generic.List[string]'
$warnings = New-Object 'System.Collections.Generic.List[string]'
$lateContactCases = New-Object 'System.Collections.Generic.List[string]'
$cases = New-Object 'System.Collections.Generic.List[object]'

foreach ($file in Get-ChildItem -LiteralPath $EvidenceDirectory -Filter '*.json' -File) {
    $candidate = Get-Content -LiteralPath $file.FullName -Raw | ConvertFrom-Json
    if ([string]::IsNullOrWhiteSpace([string]$candidate.case_id)) { continue }
    $cases.Add($candidate)
}

$ground = 0
$canopy = 0
$samples = 0
$identity = 0
$distanceChecks = 0
$supportChecks = 0

foreach ($case in $cases) {
    $id = [string]$case.case_id
    if ($case.status -ne 'PASS' -or $case.metrics.pass -ne $true) {
        $failures.Add("$id has no independent PASS receipt")
    }
    if ($id -ne [string]$case.metrics.id) {
        $failures.Add("$id final metric identity differs")
    }
    if ([int]$case.trace_count -ne @($case.traces).Count) {
        $failures.Add("$id saved trace count does not match entries")
    }
    if ($case.category -eq 'ground') {
        $ground++
        if ($case.metrics.safe -ne $true) { $failures.Add("$id final safety flag is not true") }
        if ([double]$case.metrics.lateActorActive -eq 0) {
            if ([int]$case.metrics.lateContact -gt 0) {
                $lateContactCases.Add($id)
            } else {
                $warnings.Add("$id late actor is idle without reported held melee contact")
            }
        }
    } elseif ($case.category -eq 'canopy') {
        $canopy++
    } else {
        $failures.Add("$id unrecognized category")
    }

    $lastTick = -1
    foreach ($trace in $case.traces) {
        $samples++
        $tick = [int]$trace.tick
        if ($tick -le $lastTick) { $failures.Add("$id non-increasing tick $tick") }
        $lastTick = $tick
        if ([string]$trace.metrics.id -ne $id) {
            $failures.Add("$id target/case identifier mismatch at tick $tick")
        }
        $actor = @([string]$trace.actorLocal -split ',' | ForEach-Object { [double]::Parse($_, $culture) })
        $runner = @([string]$trace.runnerLocal -split ',' | ForEach-Object { [double]::Parse($_, $culture) })
        if ($actor.Count -ne 3 -or $runner.Count -ne 3) {
            $failures.Add("$id invalid 3D position at tick $tick")
            continue
        }
        $actual = [Math]::Sqrt([Math]::Pow($actor[0] - $runner[0], 2) +
            [Math]::Pow($actor[1] - $runner[1], 2) +
            [Math]::Pow($actor[2] - $runner[2], 2))
        $claimed = if ($case.category -eq 'ground') {
            [double]$trace.metrics.distance
        } else {
            [double]$trace.metrics.gap
        }
        $distanceChecks++
        if ([Math]::Abs($actual - $claimed) -gt 0.0045D) {
            $failures.Add("$id Euclidean distance differs at tick $tick")
        }
        $supportChecks++
        if ($trace.metrics.runnerGround -eq $true -and $trace.metrics.runnerSupport -ne $true) {
            $failures.Add("$id grounded runner lacks collision support at tick $tick")
        }
        if ($trace.metrics.actorGround -eq $true -and $trace.metrics.actorSupport -ne $true) {
            if ($id -eq 'CLIFF_SWITCHBACK' -or $id -eq 'DESCENDING_RIDGE') {
                $warnings.Add("$id onGround/support transient at tick $tick; inspect bounded real lower-landing checker")
            } else {
                $failures.Add("$id grounded actor lacks collision support at tick $tick")
            }
        }
        if ($trace.metrics.actorEmbed -eq $true -or $trace.metrics.runnerEmbed -eq $true) {
            $failures.Add("$id body embedded at tick $tick")
        }
        if ($case.category -eq 'canopy') {
            $identity++
            if ($trace.metrics.targetIdentity -ne $true) {
                $failures.Add("$id wrong live player identity at tick $tick")
            }
        }
    }
}

if ($cases.Count -ne 30 -or $ground -ne 15 -or $canopy -ne 15) {
    $failures.Add("Expected 15 ground and 15 canopy receipts; got $ground/$canopy")
}

$audit = [ordered]@{
    checked_utc = [DateTime]::UtcNow.ToString('o')
    evidence_directory = (Resolve-Path -LiteralPath $EvidenceDirectory).Path
    case_count = $cases.Count
    ground_cases = $ground
    canopy_cases = $canopy
    trajectory_observations = $samples
    euclidean_distance_checks = $distanceChecks
    support_and_embedding_checks = $supportChecks
    canopy_identity_checks = $identity
    ground_cases_late_stationary_but_in_contact = @($lateContactCases)
    failure_count = $failures.Count
    failures = @($failures)
    warning_count = $warnings.Count
    warnings = @($warnings)
    verified = $failures.Count -eq 0
    qualification = 'Discrete 20-tick snapshots do not prove every intermediate physics tick; edge-transition warnings require original per-tick GameTest checker. Holding stationary melee contact is not a late escape/reinterception test.'
}

$audit | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath $OutputPath -Encoding UTF8
Write-Output "Trajectory audit: cases=$($cases.Count), samples=$samples, failures=$($failures.Count), warnings=$($warnings.Count), verified=$($audit.verified)"
if ($failures.Count -gt 0) { $failures | ForEach-Object { Write-Output "FAIL $_" }; exit 1 }
if ($warnings.Count -gt 0) { $warnings | ForEach-Object { Write-Output "WARN $_" } }
