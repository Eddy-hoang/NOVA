"""Service-to-service HS256 JWT authentication for /internal/v1/* endpoints."""

from __future__ import annotations

import base64
from typing import Annotated

import jwt
from fastapi import Depends, Header

from .config import Settings, get_settings
from .exceptions import ProblemException


def _decode_secret(secret: str) -> bytes:
    try:
        decoded = base64.b64decode(secret, validate=True)
        if len(decoded) >= 16:
            return decoded
    except Exception:
        pass
    return secret.encode("utf-8")


def verify_internal_service_auth(
    x_internal_auth: Annotated[str | None, Header(alias="X-Internal-Auth")] = None,
    settings: Settings = Depends(get_settings),
) -> dict:
    if not x_internal_auth or not x_internal_auth.startswith("Bearer "):
        raise ProblemException(
            status_code=401,
            error_code="INTERNAL_AUTH_MISSING",
            title="Unauthorized Internal Call",
            detail="Missing or malformed X-Internal-Auth header.",
            problem_type="unauthorized",
        )

    token = x_internal_auth[7:].strip()
    key = _decode_secret(settings.internal_service_jwt_secret)
    try:
        claims = jwt.decode(
            token,
            key,
            algorithms=["HS256"],
            issuer=settings.internal_service_jwt_issuer,
            audience=settings.internal_service_jwt_audience,
            options={"require": ["exp", "iss", "sub", "aud"]},
        )
        return claims
    except jwt.PyJWTError as exc:
        raise ProblemException(
            status_code=401,
            error_code="INTERNAL_AUTH_INVALID",
            title="Unauthorized Internal Call",
            detail=f"Invalid internal service token: {exc}",
            problem_type="unauthorized",
        ) from exc
