<#
.SYNOPSIS
    Strict READ-ONLY ESP32-S3 hardware identification via esptool in .venv-tools.
.DESCRIPTION
    Runs only 'chip_id' and 'flash_id'. Never flashes, erases, or modifies eFuses.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $false)]
    [string]$Port = "COM11"
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$venvPy = Join-Path $repoRoot ".venv-tools\Scripts\python.exe"

if (-not (Test-Path $venvPy)) {
    Write-Error "Project-local .venv-tools not found at $venvPy"
    exit 1
}

Write-Host "=== Read-Only ESP32 Identification on $Port ===" -ForegroundColor Cyan
Write-Host "[1/2] Running: esptool --port $Port chip-id"
& $venvPy -m esptool --port $Port chip-id
if ($LASTEXITCODE -ne 0) {
    Write-Error "esptool chip-id failed on $Port (exit $LASTEXITCODE)."
    exit $LASTEXITCODE
}

Write-Host "`n[2/2] Running: esptool --port $Port flash-id"
& $venvPy -m esptool --port $Port flash-id
if ($LASTEXITCODE -ne 0) {
    Write-Error "esptool flash-id failed on $Port (exit $LASTEXITCODE)."
    exit $LASTEXITCODE
}

Write-Host "`nRead-only ESP32 identification completed successfully." -ForegroundColor Green
exit 0
