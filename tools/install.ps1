<#
.SYNOPSIS
    Installs the latest PicSift debug build on the connected phone and launches it.

.DESCRIPTION
    Replaces the download-unzip-tap-through-installer routine with one command.

    Finds an APK in this order:
      1. GitHub CLI, if installed  - downloads the newest successful CI artifact
      2. Newest picsift*.apk in Downloads
      3. Newest picsift*.zip in Downloads (the raw GitHub artifact), extracted automatically

.EXAMPLE
    .\tools\install.ps1
    Install the newest build and launch it.

.EXAMPLE
    .\tools\install.ps1 -Logs
    Install, launch, then stream the app's log until you press Ctrl+C.

.EXAMPLE
    .\tools\install.ps1 -Crash
    Print the last crash trace. Use this after the app dies on launch.
#>

[CmdletBinding()]
param(
    [switch]$Logs,
    [switch]$Crash,
    [switch]$NoLaunch,
    [string]$Apk
)

$ErrorActionPreference = 'Stop'

$PackageName = 'com.raef.picsift.debug'
$Activity    = 'com.raef.picsift/.MainActivity'

function Find-Adb {
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }

    $candidates = @(
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "C:\platform-tools\adb.exe",
        "$env:USERPROFILE\platform-tools\adb.exe"
    )
    foreach ($c in $candidates) { if (Test-Path $c) { return $c } }

    throw "adb not found. Unzip SDK platform-tools to C:\platform-tools, or add it to PATH. See SETUP.md section 3b."
}

$adb = Find-Adb

# adb writes ordinary progress ("daemon not running; starting now") to stderr. Under
# $ErrorActionPreference = 'Stop' that becomes a *terminating* error, which is what killed the
# script before its own recovery branch could run. Native commands get their own relaxed scope
# here; the output text is the real signal.
#
# Not named $Args: that is a PowerShell automatic variable and shadowing it breaks argument binding.
function Invoke-Adb {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$AdbArgs)
    $ErrorActionPreference = 'Continue'
    return (& $adb @AdbArgs 2>&1 | Out-String)
}

# --- Is a phone actually attached and authorised? ---------------------------------
#
# Two bugs lived here. Splitting on "`n" leaves a trailing carriage return on every line, so the
# anchored pattern "`tdevice$" never matched even with a perfectly connected phone. And skipping the
# first line assumed it was the header, when adb often prints "* daemon not running; starting now"
# above it — so the header survived and a real device got skipped instead.
#
# Lines are now trimmed and selected by content rather than position.
$rawDevices = Invoke-Adb devices
$entries = $rawDevices -split "`r?`n" |
    ForEach-Object { $_.Trim() } |
    Where-Object { $_ -and $_ -notmatch '^List of devices' -and $_ -notmatch '^\*' }

$ready        = $entries | Where-Object { $_ -match '\sdevice$' }
$unauthorized = $entries | Where-Object { $_ -match '\sunauthorized$' }
$offline      = $entries | Where-Object { $_ -match '\soffline$' }

if (-not $ready) {
    Write-Host "`nadb reported:" -ForegroundColor DarkGray
    Write-Host ($rawDevices.Trim() -replace '(?m)^', '  ') -ForegroundColor DarkGray
    Write-Host ""

    if ($unauthorized) {
        throw "Phone is connected but not authorised. Unlock the screen, look for the 'Allow USB debugging?' prompt, tick 'Always allow', then re-run."
    }
    if ($offline) {
        throw "Phone is listed but offline. Unplug and replug it, or run: adb kill-server"
    }
    throw @"
No phone detected by adb.

Seeing files in Explorer only proves the cable carries data - that is MTP, which is a
separate channel from adb. adb needs one more thing switched on:

  1. Settings -> About phone -> tap 'Build number' seven times
  2. Settings -> System -> Developer options -> USB debugging: ON
  3. Unplug, replug, then watch the phone for an 'Allow USB debugging?' prompt and accept it
  4. Some phones need USB mode set to 'File transfer' rather than 'Charging only'

Then re-run this script.
"@
}
Write-Host "Device ready." -ForegroundColor Green

# --- Crash-only mode: no install, just the trace ----------------------------------
if ($Crash) {
    Write-Host "`nLast crash trace:`n" -ForegroundColor Yellow
    Write-Host (Invoke-Adb logcat -b crash -d)
    exit 0
}

# --- Locate an APK ----------------------------------------------------------------
function Resolve-Apk {
    if ($Apk) {
        if (-not (Test-Path $Apk)) { throw "No APK at $Apk" }
        return (Resolve-Path $Apk).Path
    }

    # 1. GitHub CLI, if it happens to be installed. Nothing here requires it.
    if (Get-Command gh -ErrorAction SilentlyContinue) {
        Write-Host "Fetching the latest CI artifact with gh..." -ForegroundColor Cyan
        $tmp = Join-Path $env:TEMP "picsift-artifact"
        Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
        New-Item -ItemType Directory -Path $tmp | Out-Null
        # Fails harmlessly when not authenticated or offline; we fall through to Downloads.
        gh run download --name picsift-debug-apk --dir $tmp 2>$null
        $fromGh = Get-ChildItem $tmp -Filter *.apk -Recurse -ErrorAction SilentlyContinue |
                  Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($fromGh) { return $fromGh.FullName }
        Write-Host "  gh could not fetch it; falling back to Downloads." -ForegroundColor DarkGray
    }

    $downloads = Join-Path $env:USERPROFILE 'Downloads'

    # 2. A loose .apk
    $apkFile = Get-ChildItem $downloads -Filter 'picsift*.apk' -ErrorAction SilentlyContinue |
               Sort-Object LastWriteTime -Descending | Select-Object -First 1

    # 3. The raw artifact .zip, if it is newer than any loose apk
    $zipFile = Get-ChildItem $downloads -Filter 'picsift*.zip' -ErrorAction SilentlyContinue |
               Sort-Object LastWriteTime -Descending | Select-Object -First 1

    if ($zipFile -and (-not $apkFile -or $zipFile.LastWriteTime -gt $apkFile.LastWriteTime)) {
        Write-Host "Extracting $($zipFile.Name)..." -ForegroundColor Cyan
        $dest = Join-Path $env:TEMP "picsift-zip"
        Remove-Item $dest -Recurse -Force -ErrorAction SilentlyContinue
        Expand-Archive -Path $zipFile.FullName -DestinationPath $dest -Force
        $fromZip = Get-ChildItem $dest -Filter *.apk -Recurse |
                   Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($fromZip) { return $fromZip.FullName }
    }

    if ($apkFile) { return $apkFile.FullName }

    throw "No PicSift APK found. Download 'picsift-debug-apk' from the Actions run into your Downloads folder, then re-run."
}

$apkPath = Resolve-Apk
$apkInfo = Get-Item $apkPath
Write-Host "Installing $($apkInfo.Name)  ($([math]::Round($apkInfo.Length / 1MB, 1)) MB, built $($apkInfo.LastWriteTime.ToString('HH:mm')))" -ForegroundColor Cyan

$installOutput = Invoke-Adb install -r $apkPath

if ($installOutput -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
    # Should no longer happen: the debug keystore is committed, so every build is signed identically.
    # Kept for the one-time transition from an older, differently-signed install.
    Write-Host "Signature mismatch with the installed build." -ForegroundColor Yellow
    Write-Host "Uninstalling it first. This clears saved decisions once; future updates will not." -ForegroundColor Yellow
    Invoke-Adb uninstall $PackageName | Out-Null
    $installOutput = Invoke-Adb install -r $apkPath
}

if ($installOutput -notmatch 'Success') {
    Write-Host $installOutput -ForegroundColor Red
    throw "Install failed."
}
Write-Host "Installed." -ForegroundColor Green

if (-not $NoLaunch) {
    Invoke-Adb shell am start -n $Activity | Out-Null
    Write-Host "Launched." -ForegroundColor Green
}

if ($Logs) {
    Write-Host "`nStreaming logs. Ctrl+C to stop.`n" -ForegroundColor Yellow
    Invoke-Adb logcat -c | Out-Null
    # Give the process a moment to exist before asking for its id.
    Start-Sleep -Milliseconds 800
    $pidValue = (Invoke-Adb shell pidof $PackageName).Trim()
    $ErrorActionPreference = 'Continue'
    if ($pidValue -match '^\d+$') {
        # Filtered to this app's process, so the output is readable rather than the whole system.
        & $adb logcat --pid=$pidValue
    } else {
        & $adb logcat "*:E"
    }
}
