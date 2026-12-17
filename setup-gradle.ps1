$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$jar = Join-Path $PSScriptRoot 'gradle\wrapper\gradle-wrapper.jar'
if (!(Test-Path $jar)) {
    $tmp = "$jar.download"
    Invoke-WebRequest -UseBasicParsing -Uri 'https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradle/wrapper/gradle-wrapper.jar' -OutFile $tmp
    Move-Item -Force $tmp $jar
}
Write-Host 'Gradle wrapper ready. Open this folder in Android Studio.'
