param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp
)

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $root '.toolchain\android-sdk\platform-tools\adb.exe'
if (!(Test-Path $adb)) { $adb = 'adb' }

$target = if ($TvIp -match ':') { $TvIp } else { "${TvIp}:5555" }
$guardSvc = 'com.tongting.tv/com.tongting.tv.guard.TongTingHomeGuardService'
$revivalSvc = 'com.tongting.tv/com.tongting.tv.guard.TongTingRevivalListener'

Write-Host "[1/5] Connecting to FFALCON TV at $target ..." -ForegroundColor Cyan
& $adb connect $target
Start-Sleep -Seconds 1

Write-Host "[2/5] Removing TongTingTV from AccessibilityService (preserving com.tcl.walleve)..." -ForegroundColor Cyan
$existing = (& $adb -s $target shell settings get secure enabled_accessibility_services).Trim()
if ($existing -and $existing -ne 'null') {
    $kept = $existing.Split(':') | Where-Object { $_ -and $_ -ne $guardSvc -and $_ -ne 'com.tongting.tv/.guard.TongTingHomeGuardService' }
    $restored = ($kept -join ':')
    & $adb -s $target shell settings put secure enabled_accessibility_services $restored
    Write-Host "  Restored accessibility services -> $restored" -ForegroundColor DarkGray
}

Write-Host "[3/5] Disallowing NotificationListener and resetting TCL auto-start ops..." -ForegroundColor Cyan
& $adb -s $target shell cmd notification disallow_listener $revivalSvc
& $adb -s $target shell appops set com.tongting.tv APP_AUTO_START default
& $adb -s $target shell appops set com.tongting.tv APP_ASSOC_START default

Write-Host "[4/5] Restoring TCL boot_app_mode & boot_app_componentname..." -ForegroundColor Cyan
$origMode = (& $adb -s $target shell settings get global tongting_orig_boot_app_mode).Trim()
$origComp = (& $adb -s $target shell settings get global tongting_orig_boot_app_componentname).Trim()
if ($origMode -and $origMode -ne 'null') {
    & $adb -s $target shell settings put system boot_app_mode $origMode
} else {
    & $adb -s $target shell settings delete system boot_app_mode
}
if ($origComp -and $origComp -ne 'null') {
    & $adb -s $target shell settings put system boot_app_componentname $origComp
} else {
    & $adb -s $target shell settings delete system boot_app_componentname
}

Write-Host "[5/5] Switching back to FFALCON original launcher (com.tcl.cyberui)..." -ForegroundColor Green
& $adb -s $target shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
Write-Host "Restored cleanly!" -ForegroundColor Yellow
