# Visual front-end for export-jar.bat: banner with update number, live Gradle task progress, install step.
# Gradle output goes to build/export-jar.log; the console only shows progress (and errors on failure).
param(
    [string]$ConfigPath = (Join-Path $PSScriptRoot '..\export-paths.json')
)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
Set-Location -LiteralPath $root
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}

$FULL = [string][char]0x2588; $LIGHT = [string][char]0x2591; $DOT = [string][char]0x00B7
$OK = [string][char]0x2714; $BAD = [string][char]0x2718; $ARROW = [string][char]0x25B6
$spinner = @('|', '/', '-', '\')

function Get-Width {
    try { return [Math]::Max(60, [Math]::Min([Console]::WindowWidth - 1, 120)) } catch { return 79 }
}
function Format-Time([double]$seconds) {
    $t = [TimeSpan]::FromSeconds([Math]::Max(0, $seconds))
    if ($t.TotalHours -ge 1) { return $t.ToString('h\:mm\:ss') }
    return $t.ToString('m\:ss')
}
function Write-Status([string]$text, [ConsoleColor]$color = 'Gray') {
    # Rewrites the bottom status line in place.
    $w = Get-Width
    if ($text.Length -gt $w) { $text = $text.Substring(0, $w) }
    Write-Host ("`r" + $text.PadRight($w)) -NoNewline -ForegroundColor $color
}
function Clear-Status { Write-Host ("`r" + (' ' * (Get-Width)) + "`r") -NoNewline }

# ---------------------------------------------------------------- banner
$digitFont = @{
    '0' = @('###', '# #', '# #', '# #', '###'); '1' = @(' # ', '## ', ' # ', ' # ', '###')
    '2' = @('###', '  #', '###', '#  ', '###'); '3' = @('###', '  #', ' ##', '  #', '###')
    '4' = @('# #', '# #', '###', '  #', '  #'); '5' = @('###', '#  ', '###', '  #', '###')
    '6' = @('###', '#  ', '###', '# #', '###'); '7' = @('###', '  #', ' # ', ' # ', ' # ')
    '8' = @('###', '# #', '###', '# #', '###'); '9' = @('###', '# #', '###', '  #', '###')
}
function Write-Centered([string]$text, [int]$width, [ConsoleColor]$color) {
    Write-Host ((' ' * [Math]::Max(0, [int](($width - $text.Length) / 2))) + $text) -ForegroundColor $color
}
function Show-Banner([int]$update, [string]$date) {
    $artPath = Join-Path $root 'art.txt'
    $art = if (Test-Path -LiteralPath $artPath) { @(Get-Content -LiteralPath $artPath -Encoding UTF8) } else { @() }
    while ($art.Count -gt 0 -and [string]::IsNullOrWhiteSpace($art[-1])) { $art = @($art | Select-Object -First ($art.Count - 1)) }
    $width = 68
    foreach ($line in $art) { if ($line.Length -gt $width) { $width = $line.Length } }
    Write-Host ''
    $rules = 0
    foreach ($line in $art) {
        if ($line -match '^=+$') {
            $rules++
            Write-Host $line -ForegroundColor DarkYellow
            if ($rules -eq 2) { break }   # the build block is inserted after the art's own footer
        } elseif ($rules -eq 1) {
            Write-Host $line -ForegroundColor Gray
        } else {
            Write-Host $line -ForegroundColor Cyan
        }
    }
    # Large block-digit update number.
    $digits = "$update".ToCharArray()
    Write-Host ''
    Write-Centered 'B U I L D   U P D A T E' $width DarkGray
    for ($row = 0; $row -lt 5; $row++) {
        $parts = foreach ($d in $digits) { ($digitFont[[string]$d][$row] -replace '#', ($FULL * 2) -replace ' ', '  ') }
        Write-Centered ($parts -join '  ') $width Yellow
    }
    Write-Host ''
    Write-Centered "u$update  $DOT  $date  $DOT  Minecraft Forge 1.20.1" $width White
    Write-Host ('=' * $width) -ForegroundColor DarkYellow
    Write-Host ''
}

# ---------------------------------------------------------------- state
$versionFile = Join-Path $root 'version.properties'
$lastUpdate = 0
foreach ($line in Get-Content -LiteralPath $versionFile -Encoding UTF8) {
    if ($line -match '^\s*update\s*=\s*(\d+)\s*$') { $lastUpdate = [int]$Matches[1] }
}
$update = $lastUpdate + 1
$seoul = try { [TimeZoneInfo]::FindSystemTimeZoneById('Korea Standard Time') } catch { [TimeZoneInfo]::Local }
$date = [TimeZoneInfo]::ConvertTime([DateTimeOffset]::Now, $seoul).ToString('yyMMdd')
Show-Banner $update $date

$buildDir = Join-Path $root 'build'
New-Item -ItemType Directory -Path $buildDir -Force | Out-Null
$logPath = Join-Path $buildDir 'export-jar.log'
$errPath = Join-Path $buildDir 'export-jar.err.log'
$cachePath = Join-Path $buildDir 'export-progress.json'
$gradlew = Join-Path $root 'gradlew.bat'
$started = [DateTime]::Now

function Write-Phase([int]$n, [string]$name) {
    Write-Host " [$n/3] " -NoNewline -ForegroundColor Black -BackgroundColor DarkCyan
    Write-Host " $name" -ForegroundColor White
}

# Runs gradlew and returns the process, with stdout/stderr redirected to files.
function Start-Gradle([string[]]$arguments) {
    foreach ($p in @($logPath, $errPath)) { if (Test-Path -LiteralPath $p) { Remove-Item -LiteralPath $p } }
    $quoted = ($arguments | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $proc = Start-Process -FilePath $env:ComSpec -ArgumentList "/d /c `"`"$gradlew`" $quoted`"" `
        -WorkingDirectory $root -NoNewWindow -PassThru `
        -RedirectStandardOutput $logPath -RedirectStandardError $errPath
    $null = $proc.Handle   # keeps ExitCode available after exit (PowerShell 5.1 quirk)
    return $proc
}
function Open-Log([string]$path) {
    while (-not (Test-Path -LiteralPath $path)) { Start-Sleep -Milliseconds 50 }
    $stream = [IO.FileStream]::new($path, 'Open', 'Read', 'ReadWrite, Delete')
    return [IO.StreamReader]::new($stream, [Text.Encoding]::Default)
}
function Show-Failure {
    Clear-Status
    $lines = @()
    foreach ($p in @($logPath, $errPath)) { if (Test-Path -LiteralPath $p) { $lines += @(Get-Content -LiteralPath $p -Encoding Default) } }
    $important = @($lines | Where-Object { $_ -match '(?i)\berror:' -or $_ -cmatch '\bFAILED\b|tests completed' } | Select-Object -First 40)
    $whatStart = [Array]::FindIndex([string[]]$lines, [Predicate[string]]{ param($l) $l -like '* What went wrong:*' })
    Write-Host ''
    if ($important.Count -gt 0) { $important | ForEach-Object { Write-Host "   $_" -ForegroundColor Red } }
    if ($whatStart -ge 0) {
        $end = [Math]::Min($lines.Count - 1, $whatStart + 25)
        for ($i = $whatStart; $i -le $end; $i++) {
            if ($lines[$i] -like '* Try:*') { break }
            Write-Host "   $($lines[$i])" -ForegroundColor Yellow
        }
    } elseif ($important.Count -eq 0) {
        $lines | Select-Object -Last 30 | ForEach-Object { Write-Host "   $_" -ForegroundColor Yellow }
    }
    Write-Host "   Full log: $logPath" -ForegroundColor DarkGray
}

# ---------------------------------------------------------------- 1. plan
Write-Phase 1 'Planning build tasks'
$cache = $null
if (Test-Path -LiteralPath $cachePath) {
    try { $cache = Get-Content -LiteralPath $cachePath -Raw -Encoding UTF8 | ConvertFrom-Json } catch { $cache = $null }
}
$plan = @()
$timings = @{}
if ($null -ne $cache -and @($cache.tasks).Count -gt 0) {
    $plan = @($cache.tasks)
    foreach ($p in $cache.timings.PSObject.Properties) { $timings[$p.Name] = [double]$p.Value }
    Write-Host "       $($plan.Count) tasks (from the previous export)" -ForegroundColor DarkGray
} else {
    $proc = Start-Gradle @('exportJar', '--dry-run', '--console=plain')
    $i = 0
    while (-not $proc.HasExited) {
        Write-Status ("       $($spinner[$i++ % 4]) Reading the Gradle task graph... " + (Format-Time ([DateTime]::Now - $started).TotalSeconds)) DarkGray
        Start-Sleep -Milliseconds 150
    }
    $proc.WaitForExit()
    Clear-Status
    if ($proc.ExitCode -ne 0) { Show-Failure; exit 1 }
    $plan = @(Get-Content -LiteralPath $logPath -Encoding Default | Where-Object { $_ -match '^(:\S+) SKIPPED$' } | ForEach-Object { ($_ -split ' ')[0] })
    Write-Host "       $($plan.Count) tasks" -ForegroundColor DarkGray
}
Write-Host ''

# ---------------------------------------------------------------- 2. build
Write-Phase 2 "Building and testing u$update"
$total = [Math]::Max(1, $plan.Count)
$defaultWeight = 1.0
if ($timings.Count -gt 0) { $defaultWeight = [Math]::Max(0.2, (($timings.Values | Measure-Object -Average).Average)) }
function Get-Weight([string]$task) { if ($timings.ContainsKey($task)) { return [Math]::Max(0.2, $timings[$task]) } return $defaultWeight }
$configureWeight = if ($timings.ContainsKey('<configure>')) { [Math]::Max(1, $timings['<configure>']) } else { 10.0 }
$totalWeight = $configureWeight
foreach ($t in $plan) { $totalWeight += Get-Weight $t }

$done = [Collections.Generic.HashSet[string]]::new()
$newTimings = @{}
$executed = [Collections.Generic.List[string]]::new()
$doneWeight = 0.0
$configured = $false
$stepStart = [DateTime]::Now
$savedUpdate = $null
$proc = Start-Gradle @('exportJar', '--console=plain')
$reader = Open-Log $logPath
$tick = 0

function Draw-Bar {
    $now = [DateTime]::Now
    $current = if (-not $configured) { 'configuring Gradle' } else { ($plan | Where-Object { -not $done.Contains($_) } | Select-Object -First 1) }
    if (-not $current) { $current = 'finishing' }
    $currentWeight = if (-not $configured) { $configureWeight } elseif ($plan -contains $current) { Get-Weight $current } else { 1.0 }
    $partial = [Math]::Min(0.95, ($now - $stepStart).TotalSeconds / $currentWeight) * $currentWeight
    $fraction = [Math]::Min(1.0, ($doneWeight + $partial) / $totalWeight)
    $w = Get-Width
    $count = "$($done.Count)/$([Math]::Max($total, $done.Count))"
    $elapsed = Format-Time ($now - $started).TotalSeconds
    $barWidth = [Math]::Max(10, [Math]::Min(40, $w - 50))
    $filled = [int][Math]::Floor($fraction * $barWidth)
    $bar = ($FULL * $filled) + ($LIGHT * ($barWidth - $filled))
    $label = " $($spinner[$script:tick++ % 4]) $bar $(([int]($fraction * 100)).ToString().PadLeft(3))%  $count  $elapsed  $current"
    Write-Status $label Cyan
}
function Complete-Step([string]$task, [string]$outcome) {
    $now = [DateTime]::Now
    $seconds = ($now - $script:stepStart).TotalSeconds
    $script:stepStart = $now
    if (-not $script:configured) {
        # Plain console prints nothing at the end of configuration: time up to the first task header is configuration.
        $script:configured = $true; $script:newTimings['<configure>'] = $seconds; $script:doneWeight += $configureWeight; $seconds = 0.2
    }
    if ($null -eq $task) { return }
    $executed.Add($task)
    $newTimings[$task] = $seconds
    if ($done.Add($task) -and ($plan -contains $task)) { $script:doneWeight += (Get-Weight $task) }
    if ($outcome -eq '') {
        # Only tasks that did real work are listed; up-to-date ones just advance the bar.
        Clear-Status
        Write-Host "       $OK " -NoNewline -ForegroundColor Green
        Write-Host $task.PadRight(36) -NoNewline -ForegroundColor Gray
        Write-Host (Format-Time $seconds) -ForegroundColor DarkGray
    }
}

while ($true) {
    $line = $reader.ReadLine()
    if ($null -ne $line) {
        if ($line -match '^> Task (:\S+)\s*(.*)$') {
            Complete-Step $Matches[1] $Matches[2].Trim()
        } elseif ($line -match '^> Configure project') {
            # configuration is measured until the first task header
        } elseif ($line -match '^Release (u\d+_\S+): saved update counter (\d+)') {
            $savedUpdate = [int]$Matches[2]
        } elseif ($line -match '^\s*\S+\.java:\d+: (error|warning):') {
            Clear-Status
            Write-Host "       $line" -ForegroundColor ($(if ($Matches[1] -eq 'error') { 'Red' } else { 'DarkYellow' }))
        }
        continue
    }
    if ($proc.HasExited) {
        $rest = $reader.ReadLine()
        if ($null -ne $rest) { continue }
        break
    }
    Draw-Bar
    Start-Sleep -Milliseconds 120
}
$reader.Dispose()
$proc.WaitForExit()
Clear-Status
if ($proc.ExitCode -ne 0) {
    Write-Host "       $BAD Build failed after $(Format-Time ([DateTime]::Now - $started).TotalSeconds)" -ForegroundColor Red
    Show-Failure
    exit 1
}

# The task list of this run becomes the plan for the next run; timings are smoothed.
$merged = [ordered]@{}
foreach ($key in $newTimings.Keys) {
    $merged[$key] = if ($timings.ContainsKey($key)) { [Math]::Round(($timings[$key] + $newTimings[$key]) / 2, 2) } else { [Math]::Round($newTimings[$key], 2) }
}
$planOut = if ($executed.Count -gt 0) { @($executed) } else { $plan }
try { [pscustomobject]@{ tasks = $planOut; timings = $merged } | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $cachePath -Encoding UTF8 } catch {}

$fullBar = $FULL * 40
Write-Host "       $fullBar 100%  $($done.Count) tasks  $(Format-Time ([DateTime]::Now - $started).TotalSeconds)" -ForegroundColor Green
$jarName = (Get-Content -LiteralPath (Join-Path $root 'dist\latest-export.txt') -Raw -Encoding UTF8).Trim()
if ($null -ne $savedUpdate) { $update = $savedUpdate }
Write-Host "       $ARROW dist\$jarName" -ForegroundColor White
Write-Host ''

# ---------------------------------------------------------------- 3. install
Write-Phase 3 'Installing into mods folders'
$installOutput = & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'install-exported-jar.ps1') -ConfigPath $ConfigPath 2>&1
$installCode = $LASTEXITCODE
foreach ($line in $installOutput) {
    $text = "$line"
    if ($text -match '^Install (.+) -> (.+) \(replace (\d+) GunGang JARs\)$') {
        Write-Host "       $ARROW $($Matches[2])" -NoNewline -ForegroundColor Gray
        Write-Host "  (replaced $($Matches[3]))" -ForegroundColor DarkGray
    } elseif ($text -match '^Installed\.') {
        Write-Host "       $OK $text" -ForegroundColor Green
    } else {
        Write-Host "       $text" -ForegroundColor ($(if ($installCode -ne 0) { 'Red' } else { 'DarkGray' }))
    }
}
if ($installCode -ne 0) { exit 2 }

Write-Host ''
Write-Host ('=' * 68) -ForegroundColor DarkYellow
Write-Host "  $OK  Update $update exported in $(Format-Time ([DateTime]::Now - $started).TotalSeconds)" -ForegroundColor Green
Write-Host ('=' * 68) -ForegroundColor DarkYellow
exit 0
