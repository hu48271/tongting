param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp,
    [string]$ApkPath = ""
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($ApkPath)) {
    $ApkPath = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
}

if (!(Test-Path $ApkPath)) {
    throw "APK not found: $ApkPath. Run .\scripts\build_apk.ps1 first."
}

$adb = Join-Path $root '.toolchain\android-sdk\platform-tools\adb.exe'
if (!(Test-Path $adb)) { $adb = 'adb' }

$target = if ($TvIp -match ':') { $TvIp } else { "${TvIp}:5555" }

Write-Host "[1/4] Connecting to FFALCON TV at $target ..." -ForegroundColor Cyan
& $adb connect $target
if ($LASTEXITCODE -ne 0) { throw "adb connect failed. Ensure ADB debugging is enabled on TV." }

Write-Host "[2/4] Installing TongTingTV APK..." -ForegroundColor Cyan
& $adb -s $target install -r -g $ApkPath
if ($LASTEXITCODE -ne 0) { throw "APK install failed." }

Write-Host "[3/4] Granting storage & overlay permissions for USB scan and boot auto-start..." -ForegroundColor Cyan
& $adb -s $target shell appops set com.tongting.tv MANAGE_EXTERNAL_STORAGE allow 2>$null
& $adb -s $target shell appops set com.tongting.tv SYSTEM_ALERT_WINDOW allow 2>$null

Write-Host "[4/4] Launching TongTingTV now..." -ForegroundColor Green
& $adb -s $target shell am start -n com.tongting.tv/.MainActivity
Write-Host "Done! Default parent PIN is: UP, UP, DOWN, DOWN." -ForegroundColor Yellow
