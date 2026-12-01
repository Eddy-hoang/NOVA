<#
.SYNOPSIS
    Safely stops development containers WITHOUT deleting Docker volumes or data.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $root "infrastructure\docker-compose.yml"
$envFile = Join-Path $root ".env"
if (-not (Test-Path $envFile)) { $envFile = Join-Path $root ".env.example" }

$null = & docker info 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Error "Docker Engine daemon is not running."
    exit 1
}

# Never pass -v / --volumes
& docker compose --env-file $envFile -f $composeFile down
exit $LASTEXITCODE
