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

# --- Is a phone actually attached and authorised? ---------------------------------
$devices = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\S' }
$ready   = $devices | Where-Object { $_ -match "`tdevice$" }

if (-not $ready) {
    if ($devices | Where-Object { $_ -match 'unauthorized' }) {
        throw "Phone is connected but not authorised. Unlock it and accept the USB debugging prompt, then re-run."
    }
    throw "No phone detected. Check the cable is a data cable (not charge-only) and that USB debugging is on."
}
Write-Host "Device ready." -ForegroundColor Green

# --- Crash-only mode: no install, just the trace ----------------------------------
if ($Crash) {
    Write-Host "`nLast crash trace:`n" -ForegroundColor Yellow
    & $adb logcat -b crash -d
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

$installOutput = & $adb install -r $apkPath 2>&1 | Out-String

if ($installOutput -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
    # Happens when the signing key changes between builds, which CI can do. Reinstalling clears the
    # app's data too, so the decision ledger starts empty -- worth saying out loud.
    Write-Host "Signature mismatch. Uninstalling the old build first (this clears saved decisions)." -ForegroundColor Yellow
    & $adb uninstall $PackageName | Out-Null
    $installOutput = & $adb install -r $apkPath 2>&1 | Out-String
}

if ($installOutput -notmatch 'Success') {
    Write-Host $installOutput -ForegroundColor Red
    throw "Install failed."
}
Write-Host "Installed." -ForegroundColor Green

if (-not $NoLaunch) {
    & $adb shell am start -n $Activity | Out-Null
    Write-Host "Launched." -ForegroundColor Green
}

if ($Logs) {
    Write-Host "`nStreaming logs. Ctrl+C to stop.`n" -ForegroundColor Yellow
    & $adb logcat -c
    # Filtered to this app's process so the output is readable rather than the whole system.
    $pidValue = (& $adb shell pidof $PackageName).Trim()
    if ($pidValue) {
        & $adb logcat --pid=$pidValue
    } else {
        & $adb logcat "*:E"
    }
}
