<#
.SYNOPSIS
    Runs all reproducible Phase 0 and Phase 1 validation checks for NOVA AIoT.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$venvPy = Join-Path $root ".venv-tools\Scripts\python.exe"
$venvOpenApi = Join-Path $root ".venv-tools\Scripts\openapi-spec-validator.exe"
$failures = 0

Write-Host "=== NOVA AIoT — Phase 1 Validation Suite ===" -ForegroundColor Cyan

if (-not (Test-Path $venvPy)) {
    Write-Error "Missing project-local .venv-tools at $venvPy"
    exit 1
}

Write-Host "`n[1/4] Running validate_phase0.py..." -ForegroundColor Cyan
& $venvPy "$root\scripts\validate_phase0.py"
if ($LASTEXITCODE -ne 0) { $failures++ }

Write-Host "`n[2/4] Running openapi-spec-validator (OpenAPI 3.1.0)..." -ForegroundColor Cyan
foreach ($spec in @("$root\packages\api-contracts\public-api.v1.yaml", "$root\packages\api-contracts\internal-ai-api.v1.yaml")) {
    Write-Host "Validating $spec ..."
    & $venvOpenApi --schema 3.1.0 $spec
    if ($LASTEXITCODE -ne 0) {
        Write-Host "FAILED: $spec" -ForegroundColor Red
        $failures++
    } else {
        Write-Host "OK: $spec" -ForegroundColor Green
    }
}

Write-Host "`n[3/4] Validating Docker Compose syntax (infrastructure/docker-compose.yml)..." -ForegroundColor Cyan
& docker compose --env-file "$root\.env.example" -f "$root\infrastructure\docker-compose.yml" config --quiet
if ($LASTEXITCODE -ne 0) {
    Write-Host "FAILED: docker compose config" -ForegroundColor Red
    $failures++
} else {
    Write-Host "OK: docker-compose.yml valid against .env.example" -ForegroundColor Green
}

Write-Host "`n[4/4] Checking required Phase 1 deliverables..." -ForegroundColor Cyan
$requiredPhase1 = @(
    "infrastructure/docker-compose.yml",
    "infrastructure/postgres/init/01-init-schemas-and-roles.sh",
    "infrastructure/mosquitto/config/mosquitto.conf",
    "infrastructure/mosquitto/config/acl.conf",
    "scripts/audit-environment.ps1",
    "scripts/check-esp32-readonly.ps1",
    "scripts/validate-phase1.ps1",
    "scripts/setup-dev-tools-guide.ps1",
    "hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md",
    "hardware/bom/bom-v1.md",
    "docs/05-engineering/environment-audit.md",
    "docs/05-engineering/environment-installation-guide.md",
    "docs/05-engineering/hardware-verification-checklist.md",
    "docs/05-engineering/hardware-test-plan.md",
    "docs/05-engineering/local-ai-hardware-assessment.md",
    "docs/05-engineering/infrastructure-setup.md",
    "docs/00-project-status/phase-1-completion-report.md"
)
foreach ($rel in $requiredPhase1) {
    $full = Join-Path $root $rel
    if (-not (Test-Path $full)) {
        Write-Host "MISSING: $rel" -ForegroundColor Red
        $failures++
    }
}

$aclLines = Get-Content (Join-Path $root "infrastructure\mosquitto\config\acl.conf") | Where-Object { $_ -notmatch '^\s*#' -and $_ -match 'nova/\+/' }
if ($aclLines) {
    Write-Host "SECURITY ERROR: Mosquitto acl.conf contains active tenant wildcard 'nova/+/'" -ForegroundColor Red
    $failures++
} else {
    Write-Host "OK: Mosquitto acl.conf enforces explicit tenantId/deviceId (no active 'nova/+/' wildcard)" -ForegroundColor Green
}

if ($failures -gt 0) {
    Write-Host "`nPhase 1 validation FAILED with $failures error(s)." -ForegroundColor Red
    exit 1
}

Write-Host "`nALL PHASE 1 AUTOMATED CHECKS PASSED." -ForegroundColor Green
exit 0
