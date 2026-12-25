<#
.SYNOPSIS
    Captures README screenshots from the connected phone.

.DESCRIPTION
    Walks you through each screen, waits for you to get the app into the right state, then captures
    straight into docs/screenshots/ with the exact filenames the README expects. No renaming, no
    cropping, nothing to edit afterwards.

    Run it with the phone connected and PicSift installed.

.EXAMPLE
    .\tools\screenshots.ps1

.EXAMPLE
    .\tools\screenshots.ps1 -Only months,sweep
    Recapture just those two.
#>

[CmdletBinding()]
param(
    [string[]]$Only,
    # Some devices refuse shell writes to /sdcard. /data/local/tmp is always writable by the shell
    # user, so it is the fallback when a capture comes back empty.
    [string]$DeviceDir = "/sdcard"
)

$ErrorActionPreference = 'Stop'

function Find-Adb {
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    foreach ($c in @(
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "C:\platform-tools\adb.exe",
        "$env:USERPROFILE\platform-tools\adb.exe"
    )) { if (Test-Path $c) { return $c } }
    throw "adb not found. Unzip SDK platform-tools to C:\platform-tools, or add it to PATH."
}

$adb = Find-Adb

function Invoke-Adb {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$AdbArgs)
    $ErrorActionPreference = 'Continue'
    return (& $adb @AdbArgs 2>&1 | Out-String)
}

# Same trimming as install.ps1: a trailing carriage return on each line breaks any anchored match.
$entries = (Invoke-Adb devices) -split "`r?`n" |
    ForEach-Object { $_.Trim() } |
    Where-Object { $_ -and $_ -notmatch '^List of devices' -and $_ -notmatch '^\*' }

if (-not ($entries | Where-Object { $_ -match '\sdevice$' })) {
    throw "No authorised phone detected. Run .\tools\install.ps1 first — it explains what to switch on."
}

$outDir = Join-Path $PSScriptRoot "..\docs\screenshots"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$outDir = (Resolve-Path $outDir).Path

# Order matters: it walks the app the way a person actually moves through it, so you are never
# asked to jump backwards.
$shots = @(
    @{ name = 'months';  title = 'Month grid';
       setup = 'Open PicSift and stay on the home grid. Ideally with a few months part-done, so the progress bars and colours show.' }
    @{ name = 'sweep';   title = 'Sweeping a month';
       setup = 'Tap into a month so a photo card is showing with the action buttons.' }
    @{ name = 'swipe';   title = 'Mid-swipe';
       setup = 'Drag a card most of the way left or right and HOLD it there. Do not let go until the countdown ends.' }
    @{ name = 'video';   title = 'Video with trim';
       setup = 'Get to a video card so the play badge and the scissors button are visible.' }
    @{ name = 'trim';    title = 'Trim editor';
       setup = 'Tap the scissors and drag the handles in a bit, so the selection and timestamp show.' }
    @{ name = 'summary'; title = 'Delete review';
       setup = 'Finish a month (or open a completed one) to reach the review screen with items marked.' }
)

if ($Only) { $shots = $shots | Where-Object { $Only -contains $_.name } }
if (-not $shots) { throw "Nothing matched -Only. Valid names: months, sweep, swipe, video, trim, summary." }

Write-Host "`nCapturing $($shots.Count) screenshot(s) into docs\screenshots\`n" -ForegroundColor Cyan

foreach ($shot in $shots) {
    Write-Host "── $($shot.title)" -ForegroundColor Yellow
    Write-Host "   $($shot.setup)"
    Read-Host "   Press Enter when the screen is ready"

    # A short countdown so you can settle a held gesture before the shutter.
    foreach ($n in 3..1) {
        Write-Host "   $n..." -NoNewline
        Start-Sleep -Seconds 1
        Write-Host "`r" -NoNewline
    }

    $device = "$DeviceDir/picsift-shot.png"
    $target = Join-Path $outDir "$($shot.name).png"

    # adb's own output is the only diagnostic there is, so it is kept rather than piped to Out-Null.
    # Swallowing it was why a failure here said nothing useful.
    $capOut  = Invoke-Adb shell screencap -p $device
    $pullOut = Invoke-Adb pull $device $target
    Invoke-Adb shell rm -f $device | Out-Null

    $ok = (Test-Path $target) -and ((Get-Item $target).Length -gt 1024)

    if ($ok) {
        $kb = [math]::Round((Get-Item $target).Length / 1KB)
        Write-Host "   Saved $($shot.name).png ($kb KB)`n" -ForegroundColor Green
    } else {
        Write-Host "   Capture FAILED for $($shot.name)" -ForegroundColor Red
        if ($capOut.Trim())  { Write-Host "   screencap: $($capOut.Trim())"  -ForegroundColor DarkGray }
        if ($pullOut.Trim()) { Write-Host "   pull:      $($pullOut.Trim())" -ForegroundColor DarkGray }
        if ((Test-Path $target) -and ((Get-Item $target).Length -le 1024)) {
            Write-Host "   The file arrived but is empty, which usually means screencap could not" -ForegroundColor DarkGray
            Write-Host "   write to /sdcard. Try -DeviceDir /data/local/tmp" -ForegroundColor DarkGray
            Remove-Item $target -Force
        }
        Write-Host ""
    }
}

Write-Host "Done. The README already points at these filenames, so nothing else to change." -ForegroundColor Cyan
Write-Host "Commit them with:  git add docs/screenshots && git commit -m `"docs: screenshots`"`n"
