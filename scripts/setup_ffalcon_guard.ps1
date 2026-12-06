param(
    [Parameter(Mandatory = $true)]
    [string]$TvIp,
    [switch]$SkipBootApp
)

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $root '.toolchain\android-sdk\platform-tools\adb.exe'
if (!(Test-Path $adb)) { $adb = 'adb' }

$target = if ($TvIp -match ':') { $TvIp } else { "${TvIp}:5555" }
$guardSvc = 'com.tongting.tv/com.tongting.tv.guard.TongTingHomeGuardService'
$revivalSvc = 'com.tongting.tv/com.tongting.tv.guard.TongTingRevivalListener'

Write-Host "[1/6] Connecting to FFALCON TV at $target ..." -ForegroundColor Cyan
& $adb connect $target
Start-Sleep -Seconds 1

Write-Host "[2/6] Granting storage, overlay, WRITE_SECURE_SETTINGS & TCL auto-start permissions..." -ForegroundColor Cyan
& $adb -s $target shell pm grant com.tongting.tv android.permission.WRITE_SECURE_SETTINGS
& $adb -s $target shell pm grant com.tongting.tv android.permission.READ_EXTERNAL_STORAGE 2>$null
& $adb -s $target shell appops set com.tongting.tv MANAGE_EXTERNAL_STORAGE allow
& $adb -s $target shell appops set com.tongting.tv SYSTEM_ALERT_WINDOW allow
& $adb -s $target shell appops set com.tongting.tv APP_AUTO_START allow
& $adb -s $target shell appops set com.tongting.tv APP_ASSOC_START allow

Write-Host "[3/6] Allowing passive NotificationListener revival hook (for post-standby revival)..." -ForegroundColor Cyan
& $adb -s $target shell cmd notification allow_listener $revivalSvc

Write-Host "[4/6] Enabling HomeGuard AccessibilityService (strictly preserving com.tcl.walleve)..." -ForegroundColor Cyan
$existing = (& $adb -s $target shell settings get secure enabled_accessibility_services).Trim()
if ($existing -eq 'null' -or [string]::IsNullOrWhiteSpace($existing)) {
    $newList = $guardSvc
} else {
    $parts = $existing.Split(':') | Where-Object { $_ -and $_ -ne $guardSvc -and $_ -ne 'com.tongting.tv/.guard.TongTingHomeGuardService' }
    $newList = (($parts + $guardSvc) -join ':')
}
Write-Host "  Accessibility services -> $newList" -ForegroundColor DarkGray
& $adb -s $target shell settings put secure enabled_accessibility_services $newList
& $adb -s $target shell settings put secure accessibility_enabled 1

if (-not $SkipBootApp) {
    Write-Host "[5/6] Configuring TCL boot-into-app (boot_app_mode + boot_app_componentname)..." -ForegroundColor Cyan
    $origMode = (& $adb -s $target shell settings get system boot_app_mode).Trim()
    $origComp = (& $adb -s $target shell settings get system boot_app_componentname).Trim()
    if ($origMode -and $origMode -ne 'null' -and $origMode -ne 'boot_launcher') {
        & $adb -s $target shell settings put global tongting_orig_boot_app_mode $origMode
    }
    if ($origComp -and $origComp -ne 'null' -and $origComp -ne 'com.tongting.tv/.MainActivity') {
        & $adb -s $target shell settings put global tongting_orig_boot_app_componentname $origComp
    }
    & $adb -s $target shell settings put system boot_app_mode boot_launcher
    & $adb -s $target shell settings put system boot_app_componentname com.tongting.tv/.MainActivity
}

Write-Host "[6/6] Launching TongTingTV and verifying guard binding..." -ForegroundColor Green
& $adb -s $target shell am start -n com.tongting.tv/.MainActivity
Start-Sleep -Seconds 3
Write-Output ("ENABLED_ACCESSIBILITY=" + (& $adb -s $target shell settings get secure enabled_accessibility_services))
Write-Output ("BOOT_APP_MODE=" + (& $adb -s $target shell settings get system boot_app_mode))
Write-Output ("BOOT_APP_COMP=" + (& $adb -s $target shell settings get system boot_app_componentname))
Write-Output ("APP_AUTO_START=" + (& $adb -s $target shell appops get com.tongting.tv APP_AUTO_START))
Write-Host "Guard setup complete! Your FFALCON TV will now return to TongTingTV on wake & boot." -ForegroundColor Yellow
