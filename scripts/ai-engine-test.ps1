<#
.SYNOPSIS
    Runs pytest unit, integration, and OpenAPI contract suites for apps/ai-engine.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$aiDir = Join-Path $root "apps\ai-engine"
$pytestExe = Join-Path $aiDir ".venv\Scripts\pytest.exe"

if (-not (Test-Path $pytestExe)) {
    Write-Error "Missing $pytestExe. Run scripts/ai-engine-setup.ps1 first."
    exit 1
}

Push-Location $aiDir
try {
    & $pytestExe -v (Join-Path $aiDir "tests")
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
