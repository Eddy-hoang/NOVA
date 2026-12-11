"""Internal AI Learning endpoints (/internal/v1/learning/*): Tutor, Quiz, Flashcards."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.api.v1.rag import get_rag_service
from app.core.config import Settings, get_settings
from app.core.security import verify_internal_service_auth
from app.learning.service import LearningService
from app.rag.service import RagService
from app.schemas.learning import (
    FlashcardGenerateRequest,
    FlashcardGenerateResponse,
    QuizGenerateRequest,
    QuizGenerateResponse,
    TutorRequest,
    TutorResponse,
)

router = APIRouter(prefix="/learning", tags=["Learning"], dependencies=[Depends(verify_internal_service_auth)])


@router.post("/tutor", response_model=TutorResponse)
async def learning_tutor(
    req: TutorRequest,
    settings: Settings = Depends(get_settings),
    rag_service: RagService = Depends(get_rag_service),
) -> TutorResponse:
    service = LearningService(settings=settings, rag_service=rag_service)
    return await service.tutor(req)


@router.post("/quiz/generate", response_model=QuizGenerateResponse)
async def generate_quiz(
    req: QuizGenerateRequest,
    settings: Settings = Depends(get_settings),
    rag_service: RagService = Depends(get_rag_service),
) -> QuizGenerateResponse:
    service = LearningService(settings=settings, rag_service=rag_service)
    return await service.generate_quiz(req)


@router.post("/flashcards/generate", response_model=FlashcardGenerateResponse)
async def generate_flashcards(
    req: FlashcardGenerateRequest,
    settings: Settings = Depends(get_settings),
    rag_service: RagService = Depends(get_rag_service),
) -> FlashcardGenerateResponse:
    service = LearningService(settings=settings, rag_service=rag_service)
    return await service.generate_flashcards(req)
