"""Contract alignment tests verifying FastAPI routes match internal-ai-api.v1.yaml."""

from __future__ import annotations

from pathlib import Path

import yaml

from app.main import create_app


def test_fastapi_routes_match_internal_openapi_contract() -> None:
    repo_root = Path(__file__).resolve().parents[4]
    spec = yaml.safe_load((repo_root / "packages/api-contracts/internal-ai-api.v1.yaml").read_text(encoding="utf-8"))
    expected_paths = {
        "/internal/v1/health",
        "/internal/v1/speech/stt",
        "/internal/v1/speech/tts",
        "/internal/v1/orchestrator/turn",
        "/internal/v1/orchestrator/respond",
        "/internal/v1/rag/index",
        "/internal/v1/rag/documents/{documentId}",
        "/internal/v1/rag/query",
        "/internal/v1/vision/analyze",
        "/internal/v1/learning/tutor",
        "/internal/v1/learning/quiz/generate",
        "/internal/v1/learning/flashcards/generate",
    }
    spec_paths = {f"/internal/v1{p}" for p in spec["paths"].keys()}
    assert expected_paths.issubset(spec_paths)

    app = create_app()
    app_paths = {route.path for route in app.routes}
    assert expected_paths.issubset(app_paths)
