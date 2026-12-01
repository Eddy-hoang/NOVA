"""NOVA AI Engine FastAPI application entrypoint (/internal/v1)."""

from __future__ import annotations

import asyncio
import logging
from contextlib import asynccontextmanager
from uuid import uuid4

from fastapi import FastAPI, Request

from app.api.v1 import health, orchestrator, speech
from app.core.config import get_settings
from app.core.exceptions import problem_response, register_exception_handlers
from app.core.logging import configure_logging, request_id_ctx

logger = logging.getLogger("nova_ai")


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
        settings = get_settings()

        content_length_raw = request.headers.get("content-length")
        if content_length_raw:
            try:
                if int(content_length_raw) > settings.ai_max_http_body_bytes:
                    request_id_ctx.reset(token)
                    return problem_response(
                        status_code=413,
                        problem_type="payload-too-large",
                        title="Request Body Too Large",
                        detail=f"Request body exceeds limit of {settings.ai_max_http_body_bytes} bytes.",
                        instance=str(request.url.path),
                        error_code="AUDIO_BODY_TOO_LARGE",
                    )
            except ValueError:
                pass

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

    app.include_router(health.router, prefix="/internal/v1")
    app.include_router(speech.router, prefix="/internal/v1")
    app.include_router(orchestrator.router, prefix="/internal/v1")
    return app


app = create_app()
