"""Typed tool schemas matching verified Java backend capabilities (Phase 2..7)."""

from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class IotListDevicesArgs(BaseModel):
    pass


class IotGetDeviceStatusArgs(BaseModel):
    deviceId: UUID


class IotSetPowerArgs(BaseModel):
    deviceId: UUID
    power: bool


class RobotGetStatusArgs(BaseModel):
    robotId: UUID


class RobotSetVolumeArgs(BaseModel):
    robotId: UUID
    volume: int = Field(ge=0, le=100)


class RobotSetBrightnessArgs(BaseModel):
    robotId: UUID
    brightness: int = Field(ge=0, le=100)


class SceneExecuteArgs(BaseModel):
    model_config = ConfigDict(extra="forbid")

    sceneId: UUID


class ReminderCreateArgs(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str = Field(min_length=1, max_length=200)
    dueAt: datetime
    timezone: str | None = Field(default=None, max_length=64)
    recurrenceRule: str | None = Field(default=None, max_length=120)


class LearningStartPomodoroArgs(BaseModel):
    model_config = ConfigDict(extra="forbid")

    focusMinutes: int = Field(ge=1, le=180)
    breakMinutes: int = Field(default=5, ge=1, le=60)
    topic: str = Field(default="Focus Session", min_length=1, max_length=160)


class LearningStopPomodoroArgs(BaseModel):
    model_config = ConfigDict(extra="forbid")

    sessionId: UUID | None = None
    completed: bool = True
