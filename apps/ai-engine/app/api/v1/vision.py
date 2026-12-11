"""Internal Vision/OCR endpoint (/internal/v1/vision/analyze)."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_service_auth
from app.schemas.vision import VisionAnalyzeRequest, VisionAnalyzeResponse
from app.vision.service import VisionService

router = APIRouter(prefix="/vision", tags=["Vision"], dependencies=[Depends(verify_internal_service_auth)])


@router.post("/analyze", response_model=VisionAnalyzeResponse)
async def analyze_vision(
    req: VisionAnalyzeRequest,
    settings: Settings = Depends(get_settings),
) -> VisionAnalyzeResponse:
    service = VisionService(settings=settings)
    return await service.analyze(req)
