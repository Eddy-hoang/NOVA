<#
.SYNOPSIS
    Validates Phase 2 deliverables, simulator unit tests, and checks M2.0 blockers (JDK 21 + Docker Engine).
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$failures = 0
$blockers = 0

Write-Host "=== NOVA AIoT — Phase 2 Validation Suite ===" -ForegroundColor Cyan

Write-Host "`n[1/4] Running Phase 1 validation suite..." -ForegroundColor Cyan
& powershell -ExecutionPolicy Bypass -File (Join-Path $root "scripts\validate-phase1.ps1")
if ($LASTEXITCODE -ne 0) { $failures++ }

Write-Host "`n[2/4] Running Robot & IoT Simulator pytest suites..." -ForegroundColor Cyan
$pytestExe = Join-Path $root "tools\.venv-sim\Scripts\pytest.exe"
if (Test-Path $pytestExe) {
    & $pytestExe -v (Join-Path $root "tools\robot-simulator\tests") (Join-Path $root "tools\iot-simulator\tests")
    if ($LASTEXITCODE -ne 0) { $failures++ }
} else {
    Write-Host "MISSING: $pytestExe" -ForegroundColor Red
    $failures++
}

Write-Host "`n[3/4] Checking Phase 2 backend skeleton & scripts..." -ForegroundColor Cyan
$requiredPhase2 = @(
    "apps/backend/pom.xml",
    "apps/backend/README.md",
    "apps/backend/src/main/resources/application.yml",
    "apps/backend/src/main/resources/db/migration/V1__init_phase2_core_tables.sql",
    "apps/backend/src/main/java/com/nova/NovaApplication.java",
    "apps/backend/src/main/java/com/nova/common/GlobalExceptionHandler.java",
    "scripts/infra-up.ps1",
    "scripts/infra-down.ps1",
    "scripts/backend-build.ps1",
    "scripts/backend-run.ps1",
    "scripts/run-robot-simulator.ps1",
    "scripts/run-iot-simulator.ps1"
)
foreach ($rel in $requiredPhase2) {
    if (-not (Test-Path (Join-Path $root $rel))) {
        Write-Host "MISSING: $rel" -ForegroundColor Red
        $failures++
    }
}

Write-Host "`n[4/4] Checking M2.0 Runtime Readiness (JDK 21 + Docker Daemon)..." -ForegroundColor Cyan
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Write-Host "BLOCKER: JDK 21 (java/javac) is not installed on PATH." -ForegroundColor Yellow
    $blockers++
}
$null = & docker info 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Host "BLOCKER: Docker Engine daemon is not running." -ForegroundColor Yellow
    $blockers++
}

if ($failures -gt 0) {
    Write-Host "`nPhase 2 validation FAILED with $failures error(s)." -ForegroundColor Red
    exit 1
}

if ($blockers -gt 0) {
    Write-Host "`nAutomated artifacts & simulator tests PASSED, but $blockers runtime blocker(s) remain for Maven/Docker/E2E." -ForegroundColor Yellow
    exit 2
}

Write-Host "`nALL PHASE 2 CHECKS READY AND PASSED." -ForegroundColor Green
exit 0
