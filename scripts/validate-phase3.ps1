<#
.SYNOPSIS
    Validates Phase 3 deliverables: Phase 2 checks, Python AI Engine pytest, and required Phase 3 artifacts.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$failures = 0

Write-Host "=== NOVA AIoT — Phase 3 Validation Suite ===" -ForegroundColor Cyan

Write-Host "`n[1/3] Running Phase 2 validation suite (includes Phase 1, Simulators, Java Testcontainers)..." -ForegroundColor Cyan
& powershell -ExecutionPolicy Bypass -File (Join-Path $root "scripts\validate-phase2.ps1")
if ($LASTEXITCODE -ne 0) {
    Write-Host "Phase 2 validation FAILED." -ForegroundColor Red
    $failures++
}

Write-Host "`n[2/3] Running Python AI Engine pytest suite..." -ForegroundColor Cyan
& powershell -ExecutionPolicy Bypass -File (Join-Path $root "scripts\ai-engine-test.ps1")
if ($LASTEXITCODE -ne 0) {
    Write-Host "AI Engine pytest FAILED." -ForegroundColor Red
    $failures++
}

Write-Host "`n[3/3] Checking required Phase 3 deliverables..." -ForegroundColor Cyan
$requiredPhase3 = @(
    "apps/ai-engine/pyproject.toml",
    "apps/ai-engine/.env.example",
    "apps/ai-engine/requirements.lock",
    "apps/ai-engine/README.md",
    "apps/ai-engine/app/main.py",
    "apps/ai-engine/app/providers/mock/providers.py",
    "apps/ai-engine/app/providers/llm/cloud_adapters.py",
    "apps/ai-engine/app/providers/stt/local_whisper.py",
    "apps/ai-engine/app/providers/tts/piper_tts.py",
    "apps/ai-engine/app/providers/tts/google_cloud_tts.py",
    "apps/ai-engine/eval/vietnamese_tool_eval_50.json",
    "apps/ai-engine/eval/run_eval.py",
    "tools/voice-demo/voice_client.py",
    "apps/ai-engine/app/orchestrator/agent.py",
    "apps/ai-engine/app/speech/audio_processor.py",
    "apps/backend/src/main/resources/db/migration/V3__add_conversations_and_messages.sql",
    "apps/backend/src/main/java/com/nova/integration/ai/AiEngineClient.java",
    "apps/backend/src/main/java/com/nova/integration/ai/InternalServiceJwtService.java",
    "apps/backend/src/main/java/com/nova/conversation/AiToolExecutionGateway.java",
    "apps/backend/src/main/java/com/nova/conversation/ConversationService.java",
    "apps/backend/src/main/java/com/nova/conversation/ConversationController.java",
    "apps/backend/src/test/java/com/nova/conversation/ConversationAndAiToolIntegrationTest.java",
    "scripts/ai-engine-setup.ps1",
    "scripts/ai-engine-run.ps1",
    "scripts/ai-engine-test.ps1",
    "scripts/run-voice-demo.ps1",
    "tests/e2e_phase3.py",
    "docs/05-engineering/ai-engineering.md",
    "docs/00-project-status/phase-3-completion-report.md",
    "docs/00-project-status/phase-3.1-completion-report.md",
    "docs/00-project-status/project-progress.md"
)

foreach ($rel in $requiredPhase3) {
    if (-not (Test-Path (Join-Path $root $rel))) {
        Write-Host "MISSING: $rel" -ForegroundColor Red
        $failures++
    }
}

if ($failures -gt 0) {
    Write-Host "`nPhase 3 validation FAILED with $failures error(s)." -ForegroundColor Red
    exit 1
}

Write-Host "`nALL PHASE 3 CHECKS AND TESTS PASSED." -ForegroundColor Green
exit 0
