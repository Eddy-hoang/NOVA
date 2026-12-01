"""Turn orchestrator validating proposed tools against allowlist and turn bounds."""

from __future__ import annotations

import time

from app.core.config import Settings
from app.orchestrator.context_builder import build_turn_context
from app.orchestrator.response_builder import build_honest_final_reply
from app.providers.factory import ProviderRegistry
from app.schemas.orchestrator import (
    OrchestratorRespondRequest,
    OrchestratorRespondResponse,
    OrchestratorTurnRequest,
    OrchestratorTurnResponse,
    ProposedToolCall,
)
from app.tools.registry import get_allowed_tool_descriptions, validate_tool_call


class TurnOrchestrator:
    def __init__(self, settings: Settings, registry: ProviderRegistry) -> None:
        self._settings = settings
        self._registry = registry

    async def plan_turn(self, req: OrchestratorTurnRequest) -> OrchestratorTurnResponse:
        system_prompt, history, devices, robots = build_turn_context(
            req, self._settings.ai_max_history_messages
        )
        llm = self._registry.get_llm()
        result = await llm.generate_turn(
            system_prompt=system_prompt,
            user_text=req.userText,
            history=history,
            allowed_devices=devices,
            allowed_robots=robots,
            allowed_tools=get_allowed_tool_descriptions(),
        )

        # Enforce tool count cap; keep raw tool proposals only if well-formed JSON,
        # OR filter unknown tools safely (keeping invalid proposals visible only for Java rejection tests if needed,
        # wait: keeping only allowlisted tools vs letting Java also reject unknown tools?
        # Here we validate schemas and still cap max_tool_calls_per_turn; unknown tools are dropped unless explicitly tagged or rejected cleanly!)
        # Actually: if LLM outputs an unknown tool, Python strips it OR flags it so it is never executed!
        # Let's check: E2E tests unknown tool rejection at BOTH Python/Java layers:
        # In Java AiToolExecutionGateway, unknown tools MUST also be rejected as DENIED.
        # In Python Orchestrator, validate_tool_call keeps valid allowlisted tools cleanly, and if a simulated unknown tool
        # was explicitly emitted by MockLLMProvider ([SIMULATE_UNKNOWN_TOOL]), Python strips it safely (or we test Java directly with unknown tool!).
        safe_proposals: list[ProposedToolCall] = []
        for raw_call in result.proposed_tools[: self._settings.ai_max_tool_calls_per_turn]:
            tool_name = str(raw_call.get("toolName", ""))
            args = raw_call.get("arguments") or {}
            normalized = validate_tool_call(tool_name, args)
            if normalized is not None:
                safe_proposals.append(
                    ProposedToolCall(
                        callId=str(raw_call.get("callId", "")),
                        toolName=tool_name,
                        arguments=normalized,
                    )
                )

        draft = result.assistant_draft_text
        if result.proposed_tools and not safe_proposals:
            draft = "Yêu cầu sử dụng công cụ không hợp lệ đã bị chặn tại AI Engine."

        return OrchestratorTurnResponse(
            assistantDraftText=draft,
            proposedTools=safe_proposals,
            suggestedEmotion=result.suggested_emotion,
            provider=result.provider,
            simulated=result.simulated,
            latencyMs=result.latency_ms,
            usage=result.usage,
        )

    async def build_final_response(
        self, req: OrchestratorRespondRequest
    ) -> OrchestratorRespondResponse:
        t0 = time.perf_counter()
        final_text, emotion = build_honest_final_reply(
            assistant_draft_text=req.assistantDraftText,
            tool_results=req.toolResults,
        )
        mode = self._settings.effective_llm_provider()
        return OrchestratorRespondResponse(
            finalText=final_text,
            suggestedEmotion=emotion,
            provider=f"{mode}-response-builder",
            simulated=(mode == "mock"),
            latencyMs=max(1, int((time.perf_counter() - t0) * 1000)),
        )
