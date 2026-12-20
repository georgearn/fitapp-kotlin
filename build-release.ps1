# Builds the signed release APK.
# Usage: powershell -ExecutionPolicy Bypass -File .\build-release.ps1

. "$env:USERPROFILE\.android-keystores\set-env.ps1"

Set-Location $PSScriptRoot
& .\gradlew.bat assembleRelease
if ($LASTEXITCODE -eq 0) {
    Write-Host "`nBuild succeeded: app\build\outputs\apk\release\app-release.apk"
} else {
    Write-Host "`nBuild failed (exit code $LASTEXITCODE)"
}
