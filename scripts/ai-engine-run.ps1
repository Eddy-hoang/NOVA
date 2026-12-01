<#
.SYNOPSIS
    Runs apps/ai-engine FastAPI service locally using .env variables (internal port 8000).
#>
[CmdletBinding()]
param(
    [int]$Port = 8000
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$aiDir = Join-Path $root "apps\ai-engine"
$uvicornExe = Join-Path $aiDir ".venv\Scripts\uvicorn.exe"
$envFile = Join-Path $root ".env"

if (-not (Test-Path $uvicornExe)) {
    Write-Error "Missing $uvicornExe. Run scripts/ai-engine-setup.ps1 first."
    exit 1
}

if (Test-Path $envFile) {
    Get-Content $envFile | Where-Object { $_ -match '^[A-Za-z0-9_]+=' } | ForEach-Object {
        $parts = $_ -split '=', 2
        [Environment]::SetEnvironmentVariable($parts[0], $parts[1], "Process")
    }
} else {
    Write-Warning ".env not found at $envFile; relying on defaults / existing environment variables."
}

Push-Location $aiDir
try {
    & $uvicornExe app.main:app --host 127.0.0.1 --port $Port
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
