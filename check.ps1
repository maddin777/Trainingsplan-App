# /PF8010/ CI-Schritt "check" (lokal): Unit-Tests aller Module + Debug-Build.
# TODO: Detekt, ktlint und Lint-Regeln (/PF2100/) ergänzen, sobald die Plugins eingebunden sind.
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'D:\Tools\jdk-17.0.21+9' }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = 'D:\Android\Sdk' }
Set-Location $PSScriptRoot
.\gradlew.bat test assembleDebug --console=plain
exit $LASTEXITCODE
