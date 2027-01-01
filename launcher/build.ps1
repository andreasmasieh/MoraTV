$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")

$env:ANDROID_HOME = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }

Write-Host "Building MoraTV launcher (launcher-compose)..."
& .\gradlew.bat :launcher-compose:assembleDebug

$apk = "launcher-compose\build\outputs\apk\debug\launcher-compose-debug.apk"
Write-Host "Built: $apk"
Get-Item $apk | Select-Object FullName, Length, LastWriteTime