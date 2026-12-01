<#
.SYNOPSIS
    Safely starts PostgreSQL + pgvector and Mosquitto containers for NOVA AIoT Phase 2.
#>
[CmdletBinding()]
param(
    [switch]$WithRedis
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root ".env"
$composeFile = Join-Path $root "infrastructure\docker-compose.yml"

if (-not (Test-Path $envFile)) {
    Write-Error "Missing $envFile. Copy .env.example to .env and replace all CHANGE_ME_* values first."
    exit 1
}

$null = & docker info 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Error "Docker Engine daemon is not running. Start Docker Desktop first."
    exit 1
}

$composeArgs = @("--env-file", $envFile, "-f", $composeFile)
if ($WithRedis) { $composeArgs += @("--profile", "cache") }
$composeArgs += @("up", "-d")

& docker compose @composeArgs
exit $LASTEXITCODE
