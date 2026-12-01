"""Typed tool schemas matching verified Phase 2 Java capabilities."""

from __future__ import annotations

from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field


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
