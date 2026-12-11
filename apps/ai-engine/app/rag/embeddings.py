"""Embedding provider abstraction with deterministic offline 64-dim hash/n-gram provider and optional Gemini adapter."""

from __future__ import annotations

import hashlib
import math
import re
import unicodedata
from abc import ABC, abstractmethod
from typing import Any

import httpx

from app.core.exceptions import ProblemException

EMBEDDING_DIM = 64
_TOKEN_RE = re.compile(r"[a-z0-9]+", re.IGNORECASE)


def _normalize_text(text: str) -> str:
    """Fold Unicode accents (Vietnamese-friendly) and lowercase for stable lexical/n-gram hashing."""
    decomposed = unicodedata.normalize("NFKD", text.replace("đ", "d").replace("Đ", "D"))
    stripped = "".join(ch for ch in decomposed if not unicodedata.combining(ch))
    return stripped.lower()


def _l2_normalize(vec: list[float]) -> list[float]:
    norm = math.sqrt(sum(v * v for v in vec))
    if norm <= 1e-12:
        return [0.0] * len(vec)
    return [round(v / norm, 6) for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    if len(a) != len(b) or not a:
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na <= 1e-12 or nb <= 1e-12:
        return 0.0
    return max(0.0, min(1.0, dot / (na * nb)))


class EmbeddingProvider(ABC):
    @property
    @abstractmethod
    def model_name(self) -> str: ...

    @property
    def dim(self) -> int:
        return EMBEDDING_DIM

    @abstractmethod
    async def embed(self, texts: list[str]) -> list[list[float]]:
        """Return L2-normalized embedding vectors of length ``self.dim``."""


class HashEmbeddingProvider(EmbeddingProvider):
    """Deterministic offline 64-dim signed word + character 3-gram feature hashing."""

    def __init__(self, dim: int = EMBEDDING_DIM) -> None:
        self._dim = dim

    @property
    def model_name(self) -> str:
        return "nova-hash-ngram-64"

    @property
    def dim(self) -> int:
        return self._dim

    def embed_one_sync(self, text: str) -> list[float]:
        vec = [0.0] * self._dim
        norm = _normalize_text(text)
        tokens = _TOKEN_RE.findall(norm)
        if not tokens:
            return vec

        features: list[tuple[str, float]] = []
        for tok in tokens:
            if len(tok) >= 2:
                features.append((f"w:{tok}", 2.0))
            padded = f"^{tok}$"
            if len(padded) >= 3:
                for i in range(len(padded) - 2):
                    features.append((f"g:{padded[i : i + 3]}", 0.5))
        for i in range(len(tokens) - 1):
            features.append((f"b:{tokens[i]}_{tokens[i + 1]}", 1.5))

        for feat, weight in features:
            digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
            bucket = int.from_bytes(digest[:4], "little") % self._dim
            sign = 1.0 if (digest[4] & 1) == 0 else -1.0
            vec[bucket] += sign * weight

        return _l2_normalize(vec)

    async def embed(self, texts: list[str]) -> list[list[float]]:
        return [self.embed_one_sync(t) for t in texts]


class GeminiEmbeddingProvider(EmbeddingProvider):
    """Optional Gemini embedding adapter (used only when EMBEDDING_PROVIDER=gemini + API key)."""

    def __init__(
        self,
        api_key: str,
        model: str = "gemini-embedding-001",
        dim: int = EMBEDDING_DIM,
        timeout_s: float = 20.0,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Embedding Provider Not Configured",
                detail="GEMINI_API_KEY is missing for GeminiEmbeddingProvider.",
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._model = model.strip()
        self._dim = dim
        self._timeout_s = timeout_s
        self._transport = transport

    @property
    def model_name(self) -> str:
        return f"gemini:{self._model}"

    @property
    def dim(self) -> int:
        return self._dim

    async def embed(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{self._model}:batchEmbedContents"
        requests_body: list[dict[str, Any]] = [
            {
                "model": f"models/{self._model}",
                "content": {"parts": [{"text": text}]},
                "outputDimensionality": self._dim,
            }
            for text in texts
        ]
        try:
            async with httpx.AsyncClient(timeout=self._timeout_s, transport=self._transport) as client:
                resp = await client.post(
                    url,
                    headers={"x-goog-api-key": self._api_key},
                    json={"requests": requests_body},
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(
                504,
                "AI_PROVIDER_TIMEOUT",
                "Embedding Provider Timeout",
                "Gemini embedding API timed out.",
                "gateway-timeout",
            ) from exc
        except httpx.HTTPError as exc:
            raise ProblemException(
                502,
                "AI_PROVIDER_ERROR",
                "Embedding Provider Error",
                f"Gemini embedding request failed: {exc.__class__.__name__}.",
                "bad-gateway",
            ) from exc

        embeddings = data.get("embeddings") or []
        if len(embeddings) != len(texts):
            raise ProblemException(
                502,
                "AI_PROVIDER_EMPTY_RESPONSE",
                "Invalid Embedding Response",
                "Gemini embedding response count did not match request count.",
                "bad-gateway",
            )
        results: list[list[float]] = []
        for item in embeddings:
            vals = [float(v) for v in (item.get("values") or [])[: self._dim]]
            if len(vals) < self._dim:
                vals.extend([0.0] * (self._dim - len(vals)))
            results.append(_l2_normalize(vals))
        return results
