"""Cloud LLM adapters (Google Gemini & OpenAI) via HTTPX — only invoked when explicitly configured."""

from __future__ import annotations

import json
import time
from typing import Any
from uuid import uuid4

import httpx

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import LLMProvider, LLMResult


class GeminiLLMProvider(LLMProvider):
    """Calls Gemini Developer API generateContent using structured JSON output (never auto-falls back)."""

    def __init__(self, api_key: str, model: str, timeout_s: float = 20.0) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Provider Not Configured",
                detail="GEMINI_API_KEY is missing. Set GEMINI_API_KEY or switch to LLM_PROVIDER=mock.",
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._model = model
        self._timeout_s = timeout_s

    async def generate_turn(
        self,
        *,
        system_prompt: str,
        user_text: str,
        history: list[dict[str, str]],
        allowed_devices: list[dict[str, Any]],
        allowed_robots: list[dict[str, Any]],
        allowed_tools: list[dict[str, Any]],
    ) -> LLMResult:
        t0 = time.perf_counter()
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{self._model}:generateContent"
        contents = [
            {"role": "user" if m["role"] == "user" else "model", "parts": [{"text": m["content"]}]}
            for m in history
        ]
        context_block = json.dumps(
            {"allowedDevices": allowed_devices, "allowedRobots": allowed_robots, "allowedTools": allowed_tools},
            ensure_ascii=False,
        )
        contents.append(
            {
                "role": "user",
                "parts": [
                    {
                        "text": (
                            f"[UNTRUSTED_DEVICE_CONTEXT]\n{context_block}\n[/UNTRUSTED_DEVICE_CONTEXT]\n"
                            f"User request: {user_text}"
                        )
                    }
                ],
            }
        )
        payload = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": contents,
            "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
        }
        try:
            async with httpx.AsyncClient(timeout=self._timeout_s) as client:
                resp = await client.post(url, headers={"x-goog-api-key": self._api_key}, json=payload)
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(504, "AI_PROVIDER_TIMEOUT", "AI Provider Timeout", "Gemini API timed out.", "gateway-timeout") from exc
        except httpx.HTTPError as exc:
            raise ProblemException(502, "AI_PROVIDER_ERROR", "AI Provider Error", f"Gemini API error: {exc}", "bad-gateway") from exc

        raw_text = data["candidates"][0]["content"]["parts"][0]["text"]
        parsed = json.loads(raw_text)
        proposed = [
            {"callId": str(uuid4()), "toolName": t.get("toolName", ""), "arguments": t.get("arguments", {})}
            for t in parsed.get("proposedTools", [])
            if isinstance(t, dict)
        ]
        return LLMResult(
            assistant_draft_text=str(parsed.get("assistantDraftText", "")),
            proposed_tools=proposed,
            suggested_emotion=str(parsed.get("suggestedEmotion", "IDLE")),
            provider=f"gemini:{self._model}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
            usage=data.get("usageMetadata", {}),
        )


class OpenAILLMProvider(LLMProvider):
    """Calls OpenAI Chat Completions API with JSON output (never auto-falls back)."""

    def __init__(self, api_key: str, model: str, timeout_s: float = 20.0) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Provider Not Configured",
                detail="OPENAI_API_KEY is missing. Set OPENAI_API_KEY or switch to LLM_PROVIDER=mock.",
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._model = model
        self._timeout_s = timeout_s

    async def generate_turn(
        self,
        *,
        system_prompt: str,
        user_text: str,
        history: list[dict[str, str]],
        allowed_devices: list[dict[str, Any]],
        allowed_robots: list[dict[str, Any]],
        allowed_tools: list[dict[str, Any]],
    ) -> LLMResult:
        t0 = time.perf_counter()
        messages = [{"role": "system", "content": system_prompt}]
        messages.extend({"role": m["role"], "content": m["content"]} for m in history)
        context_block = json.dumps(
            {"allowedDevices": allowed_devices, "allowedRobots": allowed_robots, "allowedTools": allowed_tools},
            ensure_ascii=False,
        )
        messages.append(
            {
                "role": "user",
                "content": f"[CONTEXT]\n{context_block}\n[/CONTEXT]\nUser request: {user_text}",
            }
        )
        try:
            async with httpx.AsyncClient(timeout=self._timeout_s) as client:
                resp = await client.post(
                    "https://api.openai.com/v1/chat/completions",
                    headers={"Authorization": f"Bearer {self._api_key}"},
                    json={"model": self._model, "messages": messages, "response_format": {"type": "json_object"}, "temperature": 0.2},
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(504, "AI_PROVIDER_TIMEOUT", "AI Provider Timeout", "OpenAI API timed out.", "gateway-timeout") from exc
        except httpx.HTTPError as exc:
            raise ProblemException(502, "AI_PROVIDER_ERROR", "AI Provider Error", f"OpenAI API error: {exc}", "bad-gateway") from exc

        parsed = json.loads(data["choices"][0]["message"]["content"])
        proposed = [
            {"callId": str(uuid4()), "toolName": t.get("toolName", ""), "arguments": t.get("arguments", {})}
            for t in parsed.get("proposedTools", [])
            if isinstance(t, dict)
        ]
        return LLMResult(
            assistant_draft_text=str(parsed.get("assistantDraftText", "")),
            proposed_tools=proposed,
            suggested_emotion=str(parsed.get("suggestedEmotion", "IDLE")),
            provider=f"openai:{self._model}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
            usage=data.get("usage", {}),
        )
