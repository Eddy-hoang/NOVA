"""Tenant-isolated vector stores for schema `ai`: InMemoryVectorStore & PostgreSQL pgvector store."""

from __future__ import annotations

import json
import logging
import re
import threading
import unicodedata
from dataclasses import dataclass, field
from typing import Any, Literal, Protocol
from uuid import NAMESPACE_URL, UUID, uuid5

from app.rag.embeddings import cosine_similarity

logger = logging.getLogger("nova_ai.rag.store")

_TOKEN_RE = re.compile(r"[a-z0-9]+", re.IGNORECASE)


def _normalize_tokens(text: str) -> set[str]:
    decomposed = unicodedata.normalize("NFKD", text.replace("đ", "d").replace("Đ", "D"))
    stripped = "".join(ch for ch in decomposed if not unicodedata.combining(ch))
    return {t for t in _TOKEN_RE.findall(stripped.lower()) if len(t) >= 2}


def _lexical_overlap(query: str, content: str) -> float:
    q_tokens = _normalize_tokens(query)
    if not q_tokens:
        return 0.0
    c_tokens = _normalize_tokens(content)
    if not c_tokens:
        return 0.0
    matched = sum(1 for t in q_tokens if t in c_tokens)
    return matched / len(q_tokens)


def _stable_uuid(value: str) -> str:
    """Accept canonical UUIDs as-is; deterministically map non-UUID IDs into UUIDv5 for Postgres UUID columns."""
    try:
        return str(UUID(value))
    except ValueError:
        return str(uuid5(NAMESPACE_URL, f"nova-ai:{value}"))


@dataclass(frozen=True)
class ChunkRecord:
    chunk_id: str
    tenant_id: str
    document_id: str
    title: str
    chunk_index: int
    content: str
    embedding: list[float]
    metadata: dict[str, Any] = field(default_factory=dict)


@dataclass(frozen=True)
class SearchHit:
    chunk_id: str
    document_id: str
    title: str
    chunk_index: int
    content: str
    score: float
    metadata: dict[str, Any] = field(default_factory=dict)


class VectorStore(Protocol):
    @property
    def storage_kind(self) -> Literal["pgvector", "memory"]: ...

    def upsert_document(self, tenant_id: str, document_id: str, chunks: list[ChunkRecord]) -> int: ...

    def delete_document(self, tenant_id: str, document_id: str) -> int: ...

    def search(
        self,
        tenant_id: str,
        query_embedding: list[float],
        query_text: str,
        top_k: int,
        document_ids: list[str] | None = None,
    ) -> list[SearchHit]: ...


class InMemoryVectorStore:
    """Thread-safe, strictly tenant-partitioned vector store for offline tests & local dev."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        # Partition strictly by tenant_id -> document_id -> list[ChunkRecord]
        self._data: dict[str, dict[str, list[ChunkRecord]]] = {}

    @property
    def storage_kind(self) -> Literal["pgvector", "memory"]:
        return "memory"

    def clear(self) -> None:
        with self._lock:
            self._data.clear()

    def upsert_document(self, tenant_id: str, document_id: str, chunks: list[ChunkRecord]) -> int:
        with self._lock:
            tenant_docs = self._data.setdefault(tenant_id, {})
            tenant_docs[document_id] = list(chunks)
            return len(chunks)

    def delete_document(self, tenant_id: str, document_id: str) -> int:
        with self._lock:
            tenant_docs = self._data.get(tenant_id)
            if not tenant_docs or document_id not in tenant_docs:
                return 0
            deleted = len(tenant_docs.pop(document_id))
            if not tenant_docs:
                self._data.pop(tenant_id, None)
            return deleted

    def search(
        self,
        tenant_id: str,
        query_embedding: list[float],
        query_text: str,
        top_k: int,
        document_ids: list[str] | None = None,
    ) -> list[SearchHit]:
        with self._lock:
            tenant_docs = self._data.get(tenant_id)
            if not tenant_docs:
                return []
            doc_filter = set(document_ids) if document_ids else None
            candidates: list[ChunkRecord] = []
            for doc_id, records in tenant_docs.items():
                if doc_filter is not None and doc_id not in doc_filter:
                    continue
                candidates.extend(records)

        scored: list[SearchHit] = []
        for rec in candidates:
            vec_sim = cosine_similarity(query_embedding, rec.embedding)
            lex_sim = _lexical_overlap(query_text, f"{rec.title} {rec.content}")
            combined = round(0.65 * vec_sim + 0.35 * lex_sim, 4)
            scored.append(
                SearchHit(
                    chunk_id=rec.chunk_id,
                    document_id=rec.document_id,
                    title=rec.title,
                    chunk_index=rec.chunk_index,
                    content=rec.content,
                    score=combined,
                    metadata=dict(rec.metadata),
                )
            )

        scored.sort(key=lambda h: (-h.score, h.document_id, h.chunk_index))
        return scored[:top_k]


def _vector_literal(vec: list[float]) -> str:
    return "[" + ",".join(f"{float(v):.6f}" for v in vec) + "]"


class PgVectorStore:
    """PostgreSQL pgvector store operating exclusively on schema `ai` (`ai.document_chunks`).

    Requires `psycopg` (v3) or `sqlalchemy` + driver and a non-superuser role (`nova_ai_app`).
    Never references schema `core`.
    """

    def __init__(self, database_url: str) -> None:
        self._database_url = database_url
        self._psycopg = self._import_psycopg()
        self._check_connection()

    @staticmethod
    def _import_psycopg():
        try:
            import psycopg  # type: ignore[import-not-found]
        except ImportError as exc:
            raise RuntimeError("psycopg is not installed; cannot use PgVectorStore") from exc
        return psycopg

    def _connect(self):
        return self._psycopg.connect(self._database_url, connect_timeout=3)

    def _check_connection(self) -> None:
        with self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT 1 FROM information_schema.tables WHERE table_schema = 'ai' AND table_name = 'document_chunks'")
                if cur.fetchone() is None:
                    raise RuntimeError("Table ai.document_chunks does not exist yet (run alembic upgrade head)")

    @property
    def storage_kind(self) -> Literal["pgvector", "memory"]:
        return "pgvector"

    def upsert_document(self, tenant_id: str, document_id: str, chunks: list[ChunkRecord]) -> int:
        t_uuid = _stable_uuid(tenant_id)
        d_uuid = _stable_uuid(document_id)
        with self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "DELETE FROM ai.document_chunks WHERE tenant_id = %s::uuid AND document_id = %s::uuid",
                    (t_uuid, d_uuid),
                )
                for rec in chunks:
                    meta = dict(rec.metadata)
                    meta["_rawDocumentId"] = document_id
                    meta["_rawTenantId"] = tenant_id
                    cur.execute(
                        """
                        INSERT INTO ai.document_chunks
                            (id, tenant_id, document_id, title, chunk_index, content, metadata_json, embedding)
                        VALUES
                            (%s::uuid, %s::uuid, %s::uuid, %s, %s, %s, %s::jsonb, %s::vector)
                        """,
                        (
                            _stable_uuid(rec.chunk_id),
                            t_uuid,
                            d_uuid,
                            rec.title,
                            rec.chunk_index,
                            rec.content,
                            json.dumps(meta, ensure_ascii=False),
                            _vector_literal(rec.embedding),
                        ),
                    )
            conn.commit()
        return len(chunks)

    def delete_document(self, tenant_id: str, document_id: str) -> int:
        t_uuid = _stable_uuid(tenant_id)
        d_uuid = _stable_uuid(document_id)
        with self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "DELETE FROM ai.document_chunks WHERE tenant_id = %s::uuid AND document_id = %s::uuid",
                    (t_uuid, d_uuid),
                )
                deleted = cur.rowcount or 0
            conn.commit()
        return int(deleted)

    def search(
        self,
        tenant_id: str,
        query_embedding: list[float],
        query_text: str,
        top_k: int,
        document_ids: list[str] | None = None,
    ) -> list[SearchHit]:
        t_uuid = _stable_uuid(tenant_id)
        vec_str = _vector_literal(query_embedding)
        params: list[Any] = [vec_str, t_uuid]
        doc_clause = ""
        if document_ids:
            doc_uuids = [_stable_uuid(d) for d in document_ids]
            doc_clause = "AND document_id = ANY(%s::uuid[])"
            params.append(doc_uuids)
        params.extend([vec_str, max(top_k * 3, 15)])

        sql = f"""
            SELECT id::text, document_id::text, title, chunk_index, content, metadata_json,
                   1.0 - (embedding <=> %s::vector) AS cosine_sim
            FROM ai.document_chunks
            WHERE tenant_id = %s::uuid
              {doc_clause}
            ORDER BY embedding <=> %s::vector ASC
            LIMIT %s
        """
        with self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute(sql, params)
                rows = cur.fetchall()

        hits: list[SearchHit] = []
        for row in rows:
            chunk_id, doc_id_db, title, chunk_idx, content, meta_raw, cos_sim = row
            meta = meta_raw if isinstance(meta_raw, dict) else {}
            raw_doc_id = str(meta.get("_rawDocumentId") or doc_id_db)
            vec_sim = max(0.0, min(1.0, float(cos_sim or 0.0)))
            lex_sim = _lexical_overlap(query_text, f"{title} {content}")
            combined = round(0.65 * vec_sim + 0.35 * lex_sim, 4)
            hits.append(
                SearchHit(
                    chunk_id=str(chunk_id),
                    document_id=raw_doc_id,
                    title=str(title),
                    chunk_index=int(chunk_idx),
                    content=str(content),
                    score=combined,
                    metadata={k: v for k, v in meta.items() if not k.startswith("_raw")},
                )
            )
        hits.sort(key=lambda h: (-h.score, h.document_id, h.chunk_index))
        return hits[:top_k]


def build_vector_store(database_url: str, allow_memory_fallback: bool = True) -> VectorStore:
    """Create PgVectorStore when AI_DATABASE_URL is configured and reachable; else InMemoryVectorStore."""
    url = database_url.strip()
    if url:
        try:
            store = PgVectorStore(url)
            logger.info("RAG vector store initialized with PostgreSQL pgvector (schema ai)")
            return store
        except Exception as exc:
            if not allow_memory_fallback:
                raise
            logger.warning(
                "AI_DATABASE_URL configured but pgvector store unavailable (%s); falling back to in-memory store.",
                exc,
            )
    return InMemoryVectorStore()
