"""Internal orchestrator endpoints (/internal/v1/orchestrator/*)."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_service_auth
from app.orchestrator.agent import TurnOrchestrator
from app.providers.factory import ProviderRegistry, get_provider_registry
from app.schemas.orchestrator import (
    OrchestratorRespondRequest,
    OrchestratorRespondResponse,
    OrchestratorTurnRequest,
    OrchestratorTurnResponse,
)

router = APIRouter(prefix="/orchestrator", tags=["Orchestrator"], dependencies=[Depends(verify_internal_service_auth)])


@router.post("/turn", response_model=OrchestratorTurnResponse)
async def plan_turn(
    req: OrchestratorTurnRequest,
    settings: Settings = Depends(get_settings),
    registry: ProviderRegistry = Depends(get_provider_registry),
) -> OrchestratorTurnResponse:
    orchestrator = TurnOrchestrator(settings, registry)
    return await orchestrator.plan_turn(req)


@router.post("/respond", response_model=OrchestratorRespondResponse)
async def respond_after_tools(
    req: OrchestratorRespondRequest,
    settings: Settings = Depends(get_settings),
    registry: ProviderRegistry = Depends(get_provider_registry),
) -> OrchestratorRespondResponse:
    orchestrator = TurnOrchestrator(settings, registry)
    return await orchestrator.build_final_response(req)
