"""Vision/OCR service with strict base64, size (<= 4 MB), and magic-byte validation."""

from __future__ import annotations

import base64
import binascii

from app.core.config import Settings
from app.core.exceptions import ProblemException
from app.schemas.vision import (
    DetectedFaceBox,
    FaceAnalyzeRequest,
    FaceAnalyzeResponse,
    VisionAnalyzeRequest,
    VisionAnalyzeResponse,
)
from app.vision.provider import GeminiVisionProvider, MockVisionProvider, VisionProvider

_PNG_MAGIC = b"\x89PNG\r\n\x1a\n"
_JPEG_MAGIC = b"\xff\xd8\xff"


def decode_and_validate_image(image_base64: str, mime_type: str, max_bytes: int) -> bytes:
    """Decode base64 image payload and enforce size limit + magic-byte signature match."""
    raw_b64 = image_base64.strip()
    if "," in raw_b64 and raw_b64.lower().startswith("data:"):
        raw_b64 = raw_b64.split(",", 1)[1].strip()

    # Fast pre-check before allocating full decoded buffer
    max_b64_len = ((max_bytes + 2) // 3) * 4 + 64
    if len(raw_b64) > max_b64_len:
        raise ProblemException(
            status_code=422,
            error_code="VISION_IMAGE_TOO_LARGE",
            title="Image Payload Too Large",
            detail=f"Image payload exceeds the maximum allowed size of {max_bytes} bytes (4 MB).",
            problem_type="validation-failed",
        )

    try:
        image_bytes = base64.b64decode(raw_b64, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise ProblemException(
            status_code=400,
            error_code="VISION_INVALID_BASE64",
            title="Invalid Image Base64",
            detail="imageBase64 is not valid base64 data.",
            problem_type="validation-failed",
        ) from exc

    if not image_bytes:
        raise ProblemException(
            status_code=400,
            error_code="VISION_EMPTY_IMAGE",
            title="Empty Image Payload",
            detail="Decoded image payload is empty.",
            problem_type="validation-failed",
        )

    if len(image_bytes) > max_bytes:
        raise ProblemException(
            status_code=422,
            error_code="VISION_IMAGE_TOO_LARGE",
            title="Image Payload Too Large",
            detail=f"Decoded image size ({len(image_bytes)} bytes) exceeds limit of {max_bytes} bytes.",
            problem_type="validation-failed",
        )

    if not _matches_magic_bytes(image_bytes, mime_type):
        raise ProblemException(
            status_code=400,
            error_code="VISION_INVALID_MAGIC_BYTES",
            title="Invalid Image Signature",
            detail=f"Image magic bytes do not match declared mimeType '{mime_type}'.",
            problem_type="validation-failed",
        )

    return image_bytes


def _matches_magic_bytes(data: bytes, mime_type: str) -> bool:
    if mime_type == "image/jpeg":
        return data.startswith(_JPEG_MAGIC)
    if mime_type == "image/png":
        return data.startswith(_PNG_MAGIC)
    if mime_type == "image/webp":
        return len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP"
    return False


class VisionService:
    def __init__(self, settings: Settings, provider: VisionProvider | None = None) -> None:
        self._settings = settings
        self._provider = provider or self._build_provider(settings)

    @staticmethod
    def _build_provider(settings: Settings) -> VisionProvider:
        kind = settings.effective_vision_provider()
        if kind == "gemini" and settings.gemini_api_key and not settings.gemini_api_key.startswith("CHANGE_ME"):
            model = settings.gemini_vision_model.strip() or settings.gemini_model
            return GeminiVisionProvider(
                api_key=settings.gemini_api_key,
                model=model,
                timeout_s=settings.ai_request_timeout_seconds,
            )
        return MockVisionProvider()

    async def analyze(self, req: VisionAnalyzeRequest) -> VisionAnalyzeResponse:
        image_bytes = decode_and_validate_image(
            req.imageBase64,
            req.mimeType,
            max_bytes=self._settings.ai_max_image_bytes,
        )
        result = await self._provider.analyze(
            image_bytes=image_bytes,
            mime_type=req.mimeType,
            mode=req.mode,
            prompt=req.prompt,
        )
        return VisionAnalyzeResponse(
            mode=req.mode,
            extractedText=result.extracted_text,
            summary=result.summary,
            provider=result.provider,
            model=result.model,
            simulated=result.simulated,
            latencyMs=result.latency_ms,
        )

    async def analyze_faces(self, req: FaceAnalyzeRequest) -> FaceAnalyzeResponse:
        image_bytes = decode_and_validate_image(
            req.imageBase64,
            req.mimeType,
            max_bytes=self._settings.ai_max_image_bytes,
        )
        enrolled: list[tuple[str, str, bytes, str]] = []
        for ref in req.enrolledFaces[:5]:
            ref_bytes = decode_and_validate_image(
                ref.imageBase64,
                ref.mimeType,
                max_bytes=self._settings.ai_max_image_bytes,
            )
            enrolled.append((ref.profileId, ref.name, ref_bytes, ref.mimeType))

        result = await self._provider.analyze_faces(
            image_bytes=image_bytes,
            mime_type=req.mimeType,
            enrolled_faces=enrolled,
        )
        return FaceAnalyzeResponse(
            faceCount=len(result.faces),
            faces=[
                DetectedFaceBox(
                    x=face.x,
                    y=face.y,
                    w=face.w,
                    h=face.h,
                    score=face.score,
                    matchedProfileId=face.matched_profile_id,
                    matchedName=face.matched_name,
                    confidence=face.confidence,
                    expression=face.expression,
                )
                for face in result.faces
            ],
            summary=result.summary,
            provider=result.provider,
            model=result.model,
            simulated=result.simulated,
            latencyMs=result.latency_ms,
        )
