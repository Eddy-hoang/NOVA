"""Cloud LLM adapters (Google Gemini & OpenAI) with Native Tool Calling & hardened error mapping."""

from __future__ import annotations

import json
import time
from typing import Any
from uuid import uuid4

import httpx

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import LLMProvider, LLMResult


def _sanitize_gemini_schema(schema: dict[str, Any]) -> dict[str, Any]:
    """Strip JSON-schema keys unsupported by Gemini FunctionDeclaration parameters."""
    if "anyOf" in schema and isinstance(schema["anyOf"], list):
        non_null = [
            branch
            for branch in schema["anyOf"]
            if isinstance(branch, dict) and branch.get("type") != "null"
        ]
        if non_null:
            merged = {k: v for k, v in schema.items() if k != "anyOf"}
            merged.update(non_null[0])
            return _sanitize_gemini_schema(merged)

    cleaned: dict[str, Any] = {}
    for k, v in schema.items():
        if k in {"$schema", "title", "additionalProperties", "default"}:
            continue
        if k == "properties" and isinstance(v, dict):
            cleaned["properties"] = {
                prop_name: _sanitize_gemini_schema(prop_schema)
                if isinstance(prop_schema, dict)
                else prop_schema
                for prop_name, prop_schema in v.items()
            }
            continue
        if isinstance(v, dict):
            cleaned[k] = _sanitize_gemini_schema(v)
        elif isinstance(v, list):
            cleaned[k] = [
                _sanitize_gemini_schema(item) if isinstance(item, dict) else item for item in v
            ]
        else:
            cleaned[k] = v
    if cleaned.get("type") == "object" and "properties" not in cleaned:
        cleaned["properties"] = {}
    return cleaned


def _map_upstream_http_error(provider_label: str, exc: httpx.HTTPStatusError) -> ProblemException:
    code = exc.response.status_code
    if code in (401, 403):
        return ProblemException(
            502,
            "AI_PROVIDER_AUTH_FAILED",
            "AI Provider Authentication Failed",
            f"{provider_label} rejected the configured API credentials (HTTP {code}).",
            "bad-gateway",
        )
    if code == 404:
        return ProblemException(
            502,
            "AI_PROVIDER_INVALID_MODEL",
            "Invalid AI Model Configuration",
            f"{provider_label} reported model or endpoint not found (HTTP 404).",
            "bad-gateway",
        )
    if code == 429:
        return ProblemException(
            429,
            "AI_PROVIDER_RATE_LIMITED",
            "AI Provider Rate Limited",
            f"{provider_label} rate limit exceeded (HTTP 429). Retry shortly.",
            "rate-limited",
        )
    if code >= 500:
        return ProblemException(
            503,
            "AI_PROVIDER_UNAVAILABLE",
            "AI Provider Unavailable",
            f"{provider_label} returned upstream server error (HTTP {code}).",
            "service-unavailable",
        )
    return ProblemException(
        502,
        "AI_PROVIDER_ERROR",
        "AI Provider Error",
        f"{provider_label} rejected the request (HTTP {code}).",
        "bad-gateway",
    )


def _parse_json_fallback(raw_text: str) -> tuple[str, list[dict[str, Any]], str]:
    stripped = raw_text.strip()
    if stripped.startswith("{"):
        try:
            parsed = json.loads(stripped)
            if isinstance(parsed, dict):
                draft = str(parsed.get("assistantDraftText", "")).strip()
                tools = [
                    {
                        "callId": str(uuid4()),
                        "toolName": str(t.get("toolName", "")),
                        "arguments": t.get("arguments") or {},
                    }
                    for t in parsed.get("proposedTools", [])
                    if isinstance(t, dict)
                ]
                emotion = str(parsed.get("suggestedEmotion", "SPEAKING"))
                return draft, tools, emotion
        except json.JSONDecodeError:
            pass
    return stripped, [], "SPEAKING"


class GeminiLLMProvider(LLMProvider):
    """Calls Gemini Developer API generateContent with native function declarations."""

    def __init__(
        self,
        api_key: str,
        model: str,
        timeout_s: float = 20.0,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Provider Not Configured",
                detail="GEMINI_API_KEY is missing. Set GEMINI_API_KEY or switch to LLM_PROVIDER=mock.",
                problem_type="service-unavailable",
            )
        if not model or not model.strip():
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Model Not Configured",
                detail="GEMINI_MODEL must not be empty.",
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._model = model.strip()
        self._timeout_s = timeout_s
        self._transport = transport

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
            {"allowedDevices": allowed_devices, "allowedRobots": allowed_robots},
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

        declarations = [
            {
                "name": t["name"],
                "description": t.get("description", t["name"]),
                "parameters": _sanitize_gemini_schema(t.get("parameters", {"type": "object"})),
            }
            for t in allowed_tools
            if t.get("name")
        ]

        payload: dict[str, Any] = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": contents,
            "generationConfig": {"temperature": 0.2},
        }
        if declarations:
            payload["tools"] = [{"functionDeclarations": declarations}]
            payload["toolConfig"] = {"functionCallingConfig": {"mode": "AUTO"}}

        try:
            async with httpx.AsyncClient(timeout=self._timeout_s, transport=self._transport) as client:
                resp = await client.post(
                    url,
                    headers={"x-goog-api-key": self._api_key},
                    json=payload,
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(
                504,
                "AI_PROVIDER_TIMEOUT",
                "AI Provider Timeout",
                "Gemini API timed out.",
                "gateway-timeout",
            ) from exc
        except httpx.HTTPStatusError as exc:
            raise _map_upstream_http_error("Gemini", exc) from exc
        except httpx.RequestError as exc:
            raise ProblemException(
                503,
                "AI_PROVIDER_UNAVAILABLE",
                "AI Provider Unavailable",
                f"Unable to reach Gemini API: {exc.__class__.__name__}.",
                "service-unavailable",
            ) from exc

        candidates = data.get("candidates") or []
        if not candidates:
            raise ProblemException(
                502,
                "AI_PROVIDER_EMPTY_RESPONSE",
                "Empty AI Provider Response",
                "Gemini returned no candidates.",
                "bad-gateway",
            )

        parts = candidates[0].get("content", {}).get("parts", [])
        proposed: list[dict[str, Any]] = []
        text_chunks: list[str] = []

        for part in parts:
            if not isinstance(part, dict):
                continue
            if "functionCall" in part and isinstance(part["functionCall"], dict):
                fc = part["functionCall"]
                proposed.append(
                    {
                        "callId": str(uuid4()),
                        "toolName": str(fc.get("name", "")),
                        "arguments": fc.get("args") if isinstance(fc.get("args"), dict) else {},
                    }
                )
            elif "text" in part and isinstance(part["text"], str):
                text_chunks.append(part["text"])

        combined_text = "\n".join(text_chunks).strip()
        emotion = "SPEAKING"
        if not proposed and combined_text:
            draft_text, parsed_tools, emotion = _parse_json_fallback(combined_text)
            proposed.extend(parsed_tools)
        else:
            draft_text = combined_text or "Đang xử lý yêu cầu của bạn."

        raw_usage = data.get("usageMetadata") or {}
        usage = {
            "promptTokens": raw_usage.get("promptTokenCount", 0),
            "completionTokens": raw_usage.get("candidatesTokenCount", 0),
            "totalTokens": raw_usage.get("totalTokenCount", 0),
        }

        return LLMResult(
            assistant_draft_text=draft_text,
            proposed_tools=proposed,
            suggested_emotion=emotion,
            provider=f"gemini:{self._model}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
            usage=usage,
        )


class OpenAILLMProvider(LLMProvider):
    """Calls OpenAI Chat Completions API with native tool calling."""

    def __init__(
        self,
        api_key: str,
        model: str,
        timeout_s: float = 20.0,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Provider Not Configured",
                detail="OPENAI_API_KEY is missing. Set OPENAI_API_KEY or switch to LLM_PROVIDER=mock.",
                problem_type="service-unavailable",
            )
        if not model or not model.strip():
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud AI Model Not Configured",
                detail="OPENAI_MODEL must not be empty.",
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._model = model.strip()
        self._timeout_s = timeout_s
        self._transport = transport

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
            {"allowedDevices": allowed_devices, "allowedRobots": allowed_robots},
            ensure_ascii=False,
        )
        messages.append(
            {
                "role": "user",
                "content": f"[UNTRUSTED_DEVICE_CONTEXT]\n{context_block}\n[/UNTRUSTED_DEVICE_CONTEXT]\nUser request: {user_text}",
            }
        )

        openai_tools = [
            {
                "type": "function",
                "function": {
                    "name": t["name"],
                    "description": t.get("description", t["name"]),
                    "parameters": t.get("parameters", {"type": "object", "properties": {}}),
                },
            }
            for t in allowed_tools
            if t.get("name")
        ]

        body: dict[str, Any] = {
            "model": self._model,
            "messages": messages,
            "temperature": 0.2,
        }
        if openai_tools:
            body["tools"] = openai_tools
            body["tool_choice"] = "auto"

        try:
            async with httpx.AsyncClient(timeout=self._timeout_s, transport=self._transport) as client:
                resp = await client.post(
                    "https://api.openai.com/v1/chat/completions",
                    headers={"Authorization": f"Bearer {self._api_key}"},
                    json=body,
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(
                504,
                "AI_PROVIDER_TIMEOUT",
                "AI Provider Timeout",
                "OpenAI API timed out.",
                "gateway-timeout",
            ) from exc
        except httpx.HTTPStatusError as exc:
            raise _map_upstream_http_error("OpenAI", exc) from exc
        except httpx.RequestError as exc:
            raise ProblemException(
                503,
                "AI_PROVIDER_UNAVAILABLE",
                "AI Provider Unavailable",
                f"Unable to reach OpenAI API: {exc.__class__.__name__}.",
                "service-unavailable",
            ) from exc

        choices = data.get("choices") or []
        if not choices:
            raise ProblemException(
                502,
                "AI_PROVIDER_EMPTY_RESPONSE",
                "Empty AI Provider Response",
                "OpenAI returned no choices.",
                "bad-gateway",
            )

        msg = choices[0].get("message", {})
        proposed: list[dict[str, Any]] = []
        for tc in msg.get("tool_calls") or []:
            if not isinstance(tc, dict):
                continue
            fn = tc.get("function") or {}
            raw_args = fn.get("arguments", "{}")
            try:
                parsed_args = json.loads(raw_args) if isinstance(raw_args, str) else raw_args
            except json.JSONDecodeError:
                parsed_args = {}
            proposed.append(
                {
                    "callId": str(tc.get("id") or uuid4()),
                    "toolName": str(fn.get("name", "")),
                    "arguments": parsed_args if isinstance(parsed_args, dict) else {},
                }
            )

        content = str(msg.get("content") or "").strip()
        emotion = "SPEAKING"
        if not proposed and content:
            draft_text, parsed_tools, emotion = _parse_json_fallback(content)
            proposed.extend(parsed_tools)
        else:
            draft_text = content or "Đang xử lý yêu cầu của bạn."

        raw_usage = data.get("usage") or {}
        usage = {
            "promptTokens": raw_usage.get("prompt_tokens", 0),
            "completionTokens": raw_usage.get("completion_tokens", 0),
            "totalTokens": raw_usage.get("total_tokens", 0),
        }

        return LLMResult(
            assistant_draft_text=draft_text,
            proposed_tools=proposed,
            suggested_emotion=emotion,
            provider=f"openai:{self._model}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
            usage=usage,
        )
