"""Common internal API schemas."""

from __future__ import annotations

from typing import Any, Literal

from pydantic import BaseModel, Field


class InternalHealthResponse(BaseModel):
    status: Literal["UP", "DEGRADED"]
    providerMode: Literal["mock", "hybrid", "cloud", "local"]
    pythonVersion: str
    computeProfile: Literal["cpu", "cuda"]
    llmProvider: str
    sttProvider: str
    ttsProvider: str
    capabilities: dict[str, dict[str, Any]] = Field(default_factory=dict)
