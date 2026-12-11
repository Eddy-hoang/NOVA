"""Phase 8 learning schemas: AI Tutor, Quiz, Flashcards (strictly validated)."""

from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.schemas.rag import Citation


class TutorHistoryItem(BaseModel):
    role: str = Field(min_length=1, max_length=32)
    content: str = Field(max_length=8000)


class TutorRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    topic: str = Field(min_length=1, max_length=300)
    question: str = Field(min_length=1, max_length=4000)
    level: Literal["BEGINNER", "INTERMEDIATE", "ADVANCED"] = "INTERMEDIATE"
    useRag: bool = True
    history: list[TutorHistoryItem] = Field(default_factory=list)


class TutorResponse(BaseModel):
    reply: str
    keyConcepts: list[str]
    followUpQuestions: list[str]
    citations: list[Citation]
    provider: str
    model: str
    simulated: bool


class QuizQuestion(BaseModel):
    """Strict quiz question: exactly 4 distinct non-empty options and a valid correctIndex."""

    model_config = ConfigDict(extra="ignore")

    question: str
    options: list[str]
    correctIndex: int = Field(ge=0, le=3, strict=True)
    explanation: str = ""

    @field_validator("question")
    @classmethod
    def _question_not_empty(cls, v: str) -> str:
        v = v.strip()
        if not v:
            raise ValueError("question must not be empty")
        return v

    @field_validator("options")
    @classmethod
    def _four_distinct_options(cls, v: list[str]) -> list[str]:
        if len(v) != 4:
            raise ValueError("options must contain exactly 4 items")
        cleaned = [str(o).strip() for o in v]
        if any(not o for o in cleaned):
            raise ValueError("options must not contain empty items")
        if len({o.casefold() for o in cleaned}) != 4:
            raise ValueError("options must be distinct")
        return cleaned

    @field_validator("explanation")
    @classmethod
    def _strip_explanation(cls, v: str) -> str:
        return v.strip()


class QuizGenerateRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    topic: str = Field(min_length=1, max_length=300)
    difficulty: Literal["EASY", "MEDIUM", "HARD"] = "MEDIUM"
    questionCount: int = Field(default=5, ge=1, le=10)
    sourceText: str | None = Field(default=None, max_length=50000)
    useRag: bool = True


class QuizGenerateResponse(BaseModel):
    title: str
    topic: str
    difficulty: str
    questions: list[QuizQuestion]
    provider: str
    model: str
    simulated: bool


class Flashcard(BaseModel):
    model_config = ConfigDict(extra="ignore")

    front: str
    back: str
    hint: str | None = None

    @model_validator(mode="after")
    def _sides_not_empty(self) -> "Flashcard":
        self.front = self.front.strip()
        self.back = self.back.strip()
        if not self.front or not self.back:
            raise ValueError("flashcard front/back must not be empty")
        if self.hint is not None:
            self.hint = self.hint.strip() or None
        return self


class FlashcardGenerateRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    topic: str = Field(min_length=1, max_length=300)
    cardCount: int = Field(default=5, ge=1, le=15)
    sourceText: str | None = Field(default=None, max_length=50000)
    useRag: bool = True


class FlashcardGenerateResponse(BaseModel):
    deckTitle: str
    topic: str
    cards: list[Flashcard]
    provider: str
    model: str
    simulated: bool
