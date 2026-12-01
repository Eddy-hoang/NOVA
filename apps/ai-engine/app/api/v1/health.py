"""Internal health endpoint (/internal/v1/health)."""

from __future__ import annotations

import platform

from fastapi import APIRouter, Depends

from app.core.config import Settings, get_settings
from app.schemas.common import InternalHealthResponse

router = APIRouter(tags=["InternalHealth"])


@router.get("/health", response_model=InternalHealthResponse)
async def get_internal_health(settings: Settings = Depends(get_settings)) -> InternalHealthResponse:
    return InternalHealthResponse(
        status="UP",
        providerMode=settings.ai_provider_mode,
        pythonVersion=platform.python_version(),
        computeProfile=settings.local_compute_profile,
        llmProvider=settings.effective_llm_provider(),
        sttProvider=settings.effective_stt_provider(),
        ttsProvider=settings.effective_tts_provider(),
    )
