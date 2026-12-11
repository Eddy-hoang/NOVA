"""NOVA AI Engine FastAPI application entrypoint (/internal/v1)."""

from __future__ import annotations

import asyncio
import logging
from contextlib import asynccontextmanager
from uuid import uuid4

from fastapi import FastAPI, Request

from app.api.v1 import health, learning, orchestrator, rag, speech, vision
from app.core.config import get_settings
from app.core.exceptions import problem_response, register_exception_handlers
from app.core.logging import configure_logging, request_id_ctx

logger = logging.getLogger("nova_ai")


class _MaxBodySizeMiddleware:
    """Pure ASGI middleware enforcing max HTTP body size for both Content-Length and chunked streams."""

    def __init__(self, app, max_body_bytes: int) -> None:
        self.app = app
        self.max_body_bytes = max_body_bytes

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        path = scope.get("path", "")
        effective_limit = (
            max(self.max_body_bytes, 8_388_608)
            if path.startswith("/internal/v1/vision/")
            else self.max_body_bytes
        )

        headers = dict(scope.get("headers") or [])
        raw_cl = headers.get(b"content-length")
        if raw_cl is not None:
            try:
                if int(raw_cl.decode("ascii")) > effective_limit:
                    resp = problem_response(
                        status_code=413,
                        problem_type="payload-too-large",
                        title="Request Body Too Large",
                        detail=f"Request body exceeds limit of {effective_limit} bytes.",
                        instance=path,
                        error_code="AUDIO_BODY_TOO_LARGE",
                    )
                    await resp(scope, receive, send)
                    return
            except ValueError:
                pass
            await self.app(scope, receive, send)
            return

        # Chunked / missing Content-Length: read bounded chunks up to effective_limit before invoking FastAPI
        chunks: list[dict] = []
        bytes_seen = 0
        while True:
            message = await receive()
            msg_type = message.get("type")
            if msg_type == "http.disconnect":
                chunks.append(message)
                break
            if msg_type == "http.request":
                body_part = message.get("body", b"")
                bytes_seen += len(body_part)
                if bytes_seen > effective_limit:
                    resp = problem_response(
                        status_code=413,
                        problem_type="payload-too-large",
                        title="Request Body Too Large",
                        detail=f"Streaming request body exceeds limit of {effective_limit} bytes.",
                        instance=path,
                        error_code="AUDIO_BODY_TOO_LARGE",
                    )
                    await resp(scope, receive, send)
                    return
                chunks.append(message)
                if not message.get("more_body", False):
                    break
            else:
                chunks.append(message)
                break

        idx = 0

        async def replay_receive():
            nonlocal idx
            if idx < len(chunks):
                item = chunks[idx]
                idx += 1
                return item
            return {"type": "http.request", "body": b"", "more_body": False}

        await self.app(scope, replay_receive, send)


@asynccontextmanager
async def lifespan(app: FastAPI):
    configure_logging()
    settings = get_settings()
    app.state.concurrency_semaphore = asyncio.Semaphore(settings.ai_max_concurrent_requests)
    logger.info(
        "AI Engine started (mode=%s, llm=%s, stt=%s, tts=%s)",
        settings.ai_provider_mode,
        settings.effective_llm_provider(),
        settings.effective_stt_provider(),
        settings.effective_tts_provider(),
    )
    yield
    logger.info("AI Engine shutting down cleanly")


def create_app() -> FastAPI:
    settings = get_settings()
    app = FastAPI(
        title="NOVA AIoT Internal AI Engine",
        version="0.1.0",
        docs_url=None,
        redoc_url=None,
        lifespan=lifespan,
    )
    register_exception_handlers(app)

    @app.middleware("http")
    async def request_context_and_limits(request: Request, call_next):
        req_id = request.headers.get("X-Request-Id") or str(uuid4())
        token = request_id_ctx.set(req_id)

        sem: asyncio.Semaphore = getattr(
            request.app.state, "concurrency_semaphore", asyncio.Semaphore(8)
        )
        try:
            try:
                await asyncio.wait_for(sem.acquire(), timeout=1.0)
            except asyncio.TimeoutError:
                return problem_response(
                    status_code=503,
                    problem_type="service-overloaded",
                    title="AI Engine Busy",
                    detail="AI Engine concurrency limit reached.",
                    instance=str(request.url.path),
                    error_code="AI_CONCURRENCY_LIMIT",
                )
            try:
                response = await call_next(request)
            finally:
                sem.release()
            response.headers["X-Request-Id"] = req_id
            return response
        finally:
            request_id_ctx.reset(token)

    app.add_middleware(_MaxBodySizeMiddleware, max_body_bytes=settings.ai_max_http_body_bytes)
    app.include_router(health.router, prefix="/internal/v1")
    app.include_router(speech.router, prefix="/internal/v1")
    app.include_router(orchestrator.router, prefix="/internal/v1")
    app.include_router(rag.router, prefix="/internal/v1")
    app.include_router(vision.router, prefix="/internal/v1")
    app.include_router(learning.router, prefix="/internal/v1")
    return app


app = create_app()
