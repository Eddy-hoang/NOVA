"""RFC 9457 Problem Details exceptions and FastAPI handlers."""

from __future__ import annotations

from datetime import datetime, timezone
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from .logging import request_id_ctx


class ProblemException(Exception):
    def __init__(
        self,
        status_code: int,
        error_code: str,
        title: str,
        detail: str,
        problem_type: str = "internal-ai-error",
    ) -> None:
        super().__init__(detail)
        self.status_code = status_code
        self.error_code = error_code
        self.title = title
        self.detail = detail
        self.problem_type = problem_type


def problem_response(
    *,
    status_code: int,
    problem_type: str,
    title: str,
    detail: str,
    instance: str,
    error_code: str,
    extra: dict[str, Any] | None = None,
) -> JSONResponse:
    body: dict[str, Any] = {
        "type": f"https://nova.aiot.local/problems/{problem_type}",
        "title": title,
        "status": status_code,
        "detail": detail,
        "instance": instance,
        "requestId": request_id_ctx.get("-"),
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "errorCode": error_code,
    }
    if extra:
        body.update(extra)
    return JSONResponse(status_code=status_code, content=body, media_type="application/problem+json")


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(ProblemException)
    async def handle_problem(request: Request, exc: ProblemException) -> JSONResponse:
        return problem_response(
            status_code=exc.status_code,
            problem_type=exc.problem_type,
            title=exc.title,
            detail=exc.detail,
            instance=str(request.url.path),
            error_code=exc.error_code,
        )

    @app.exception_handler(RequestValidationError)
    async def handle_validation(request: Request, exc: RequestValidationError) -> JSONResponse:
        return problem_response(
            status_code=400,
            problem_type="validation-failed",
            title="Validation Failed",
            detail="Internal AI request payload validation failed.",
            instance=str(request.url.path),
            error_code="AI_VALIDATION_FAILED",
            extra={"errors": [{"field": ".".join(map(str, e["loc"])), "message": e["msg"]} for e in exc.errors()]},
        )

    @app.exception_handler(Exception)
    async def handle_unexpected(request: Request, _exc: Exception) -> JSONResponse:
        return problem_response(
            status_code=500,
            problem_type="internal-error",
            title="Internal AI Engine Error",
            detail="An unexpected error occurred in the AI Engine.",
            instance=str(request.url.path),
            error_code="AI_INTERNAL_ERROR",
        )
