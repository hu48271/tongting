param(
    [switch]$RunTests,
    [switch]$Release
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$toolchain = Join-Path $root '.toolchain'

$env:JAVA_HOME = Join-Path $toolchain 'jdk17'
$env:ANDROID_HOME = Join-Path $toolchain 'android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$gradleBat = Join-Path $toolchain 'gradle-8.7\bin\gradle.bat'

if (!(Test-Path $gradleBat)) {
    throw "Gradle not found at $gradleBat. Please ensure .toolchain is initialized."
}

Push-Location $root
try {
    if ($RunTests) {
        Write-Host "Running JVM unit tests..." -ForegroundColor Cyan
        & $gradleBat testDebugUnitTest --no-daemon
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }

    $task = if ($Release) { 'assembleRelease' } else { 'assembleDebug' }
    Write-Host "Building APK ($task)..." -ForegroundColor Cyan
    & $gradleBat $task --no-daemon
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $apkPath = if ($Release) {
        Join-Path $root 'app\build\outputs\apk\release\app-release-unsigned.apk'
    } else {
        Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
    }
    Write-Host "Build succeeded! APK: $apkPath" -ForegroundColor Green
} finally {
    Pop-Location
}
