"""Orchestrator & tool proposal schemas matching internal-ai-api.v1.yaml."""

from __future__ import annotations

from typing import Any, Literal
from uuid import UUID

from pydantic import BaseModel, Field


class DeviceContextSummary(BaseModel):
    deviceId: UUID
    name: str
    deviceType: str
    currentState: dict[str, Any] = Field(default_factory=dict)


class RobotContextSummary(BaseModel):
    robotId: UUID
    name: str
    status: str
    volume: int | None = None
    brightness: int | None = None


class ConversationTurnItem(BaseModel):
    role: Literal["user", "assistant"]
    content: str


class ProposedToolCall(BaseModel):
    callId: str
    toolName: str
    arguments: dict[str, Any] = Field(default_factory=dict)


class ExecutedToolResultItem(BaseModel):
    callId: str
    toolName: str
    outcome: Literal["ACKNOWLEDGED", "PENDING_ACK", "DENIED", "FAILED", "TIMEOUT"]
    detail: str | None = None
    data: dict[str, Any] | None = None


class OrchestratorTurnRequest(BaseModel):
    tenantId: UUID
    userId: UUID
    conversationId: UUID
    userText: str = Field(min_length=1, max_length=4000)
    recentHistory: list[ConversationTurnItem] = Field(default_factory=list)
    allowedDevices: list[DeviceContextSummary] = Field(default_factory=list)
    allowedRobots: list[RobotContextSummary] = Field(default_factory=list)
    useRag: bool = False


class OrchestratorTurnResponse(BaseModel):
    assistantDraftText: str
    proposedTools: list[ProposedToolCall] = Field(default_factory=list)
    suggestedEmotion: str = "IDLE"
    provider: str
    simulated: bool = False
    latencyMs: int = 0
    usage: dict[str, Any] = Field(default_factory=dict)


class OrchestratorRespondRequest(BaseModel):
    tenantId: UUID
    userId: UUID
    conversationId: UUID
    userText: str
    assistantDraftText: str
    toolResults: list[ExecutedToolResultItem] = Field(default_factory=list)


class OrchestratorRespondResponse(BaseModel):
    finalText: str
    suggestedEmotion: str
    provider: str
    simulated: bool = False
    latencyMs: int = 0
