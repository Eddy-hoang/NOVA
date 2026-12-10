<#
.SYNOPSIS
    Non-destructive Phase 4 validation gate (Pre-Flash Safety Verification).
.DESCRIPTION
    Runs Phase 3 regression validation, firmware environment check, ESP-IDF v5.4.4
    esp32s3 firmware build, host-side firmware unit/contract tests, and required
    Phase 4 file/safety checks. NEVER flashes, erases, or modifies hardware.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "  NOVA AIoT — Phase 4 Non-Destructive Validation Suite    " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# 1. Phase 0/1/2/3 regression validation
Write-Host "`n[1/5] Running Phase 3 regression validation (scripts/validate-phase3.ps1)..." -ForegroundColor Cyan
& (Join-Path $PSScriptRoot "validate-phase3.ps1")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# 2. Firmware environment check (read-only)
Write-Host "`n[2/5] Running firmware environment check (scripts/firmware-env-check.ps1)..." -ForegroundColor Cyan
& (Join-Path $PSScriptRoot "firmware-env-check.ps1")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# 3. ESP-IDF v5.4.4 build for esp32s3
Write-Host "`n[3/5] Running ESP-IDF v5.4.4 firmware build (scripts/firmware-build.ps1)..." -ForegroundColor Cyan
& (Join-Path $PSScriptRoot "firmware-build.ps1")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# 4. Host-side firmware logic & safety contract tests
Write-Host "`n[4/5] Running host-side firmware logic tests (pytest)..." -ForegroundColor Cyan
$pytest = Join-Path $RepoRoot "tools\.venv-sim\Scripts\pytest.exe"
if (-not (Test-Path $pytest)) {
    $pytest = Join-Path $RepoRoot "apps\ai-engine\.venv\Scripts\pytest.exe"
}
& $pytest -v (Join-Path $RepoRoot "firmware\robot\tests")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# 5. Required Phase 4 files & git hygiene check
Write-Host "`n[5/5] Verifying Phase 4 artifacts and Git secret hygiene..." -ForegroundColor Cyan
$requiredFiles = @(
    "firmware\robot\CMakeLists.txt",
    "firmware\robot\partitions.csv",
    "firmware\robot\sdkconfig.defaults",
    "firmware\robot\README.md",
    "firmware\robot\build\nova_robot.bin",
    "firmware\robot\components\board\include\nova_board_config.h",
    "firmware\robot\tests\test_firmware_logic.py",
    "apps\ai-engine\eval\vietnamese_heldout_eval_20.json",
    "scripts\firmware-env-check.ps1",
    "scripts\firmware-build.ps1",
    "scripts\firmware-monitor.ps1",
    "scripts\firmware-backup.ps1",
    "PROGRESS.md",
    "docs\00-project-status\phase-4-completion-report.md"
)

foreach ($rel in $requiredFiles) {
    $full = Join-Path $RepoRoot $rel
    if (-not (Test-Path $full)) {
        Write-Error "Missing required Phase 4 artifact: $rel"
        exit 1
    }
}

$trackedSecrets = & git -C $RepoRoot ls-files .env apps/ai-engine/.models backups firmware/robot/build
if ($trackedSecrets) {
    Write-Error "Forbidden untracked/secret paths are tracked by Git: $trackedSecrets"
    exit 1
}

Write-Host "`n==========================================================" -ForegroundColor Green
Write-Host "  ALL PHASE 4 NON-DESTRUCTIVE CHECKS PASSED (EXIT 0)      " -ForegroundColor Green
Write-Host "  Hardware Flash Status: NOT FLASHED (Awaiting Gate Auth) " -ForegroundColor Yellow
Write-Host "==========================================================" -ForegroundColor Green
exit 0
