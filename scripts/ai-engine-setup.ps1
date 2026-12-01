<#
.SYNOPSIS
    Sets up isolated Python virtual environment and installs dependencies for apps/ai-engine.
#>
[CmdletBinding()]
param(
    [ValidateSet("core", "test", "cloud", "local-speech", "dev")]
    [string]$Extras = "test"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$aiDir = Join-Path $root "apps\ai-engine"
$venvDir = Join-Path $aiDir ".venv"
$pythonExe = Join-Path $venvDir "Scripts\python.exe"

if (-not (Test-Path $pythonExe)) {
    Write-Host "Creating Python venv at $venvDir..." -ForegroundColor Cyan
    if (Get-Command py -ErrorAction SilentlyContinue) {
        & py -3 -m venv $venvDir
    } elseif (Get-Command python -ErrorAction SilentlyContinue) {
        & python -m venv $venvDir
    } else {
        Write-Error "Python interpreter not found on host."
        exit 1
    }
}

Push-Location $aiDir
try {
    & $pythonExe -m pip install --upgrade pip
    $targetSpec = if ($Extras -eq "core") { "-e ." } else { "-e .[$Extras]" }
    Write-Host "Installing apps/ai-engine dependencies ($targetSpec)..." -ForegroundColor Cyan
    & $pythonExe -m pip install $targetSpec
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
