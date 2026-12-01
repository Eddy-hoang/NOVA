"""Common internal API schemas."""

from __future__ import annotations

from typing import Literal

from pydantic import BaseModel


class InternalHealthResponse(BaseModel):
    status: Literal["UP", "DEGRADED"]
    providerMode: Literal["mock", "cloud", "local"]
    pythonVersion: str
    computeProfile: Literal["cpu", "cuda"]
    llmProvider: str
    sttProvider: str
    ttsProvider: str
