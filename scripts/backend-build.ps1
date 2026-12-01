<#
.SYNOPSIS
    Builds and tests apps/backend using Maven Wrapper (or Maven) with JDK 21 check.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $root "apps\backend"

$javaCmd = Get-Command java -ErrorAction SilentlyContinue
if (-not $javaCmd) {
    Write-Error "JDK 21 not found on PATH. Install Eclipse Temurin JDK 21 (winget install EclipseAdoptium.Temurin.21.JDK)."
    exit 1
}

$mvnw = Join-Path $backendDir "mvnw.cmd"
Push-Location $backendDir
try {
    if (Test-Path $mvnw) {
        & $mvnw test
    } elseif (Get-Command mvn -ErrorAction SilentlyContinue) {
        & mvn test
    } else {
        Write-Error "Neither mvnw.cmd nor mvn found in $backendDir. Bootstrap Maven Wrapper first."
        exit 1
    }
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
