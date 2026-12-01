<#
.SYNOPSIS
    Runs apps/backend Spring Boot service locally using .env variables.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $root "apps\backend"
$envFile = Join-Path $root ".env"

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Write-Error "JDK 21 not found on PATH."
    exit 1
}
if (-not (Test-Path $envFile)) {
    Write-Error "Missing $envFile. Copy .env.example to .env and configure local secrets first."
    exit 1
}

Get-Content $envFile | Where-Object { $_ -match '^[A-Za-z0-9_]+=' } | ForEach-Object {
    $parts = $_ -split '=', 2
    [Environment]::SetEnvironmentVariable($parts[0], $parts[1], "Process")
}

$mvnw = Join-Path $backendDir "mvnw.cmd"
Push-Location $backendDir
try {
    if (Test-Path $mvnw) {
        & $mvnw spring-boot:run
    } elseif (Get-Command mvn -ErrorAction SilentlyContinue) {
        & mvn spring-boot:run
    } else {
        Write-Error "Neither mvnw.cmd nor mvn found."
        exit 1
    }
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
