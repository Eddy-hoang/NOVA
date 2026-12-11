"""Phase 8: create tenant-isolated ai.document_chunks pgvector table in schema ai.

Revision ID: 0001_phase8_ai_rag_chunks
Revises:
Create Date: 2026-12-11
"""

from __future__ import annotations

from typing import Sequence, Union

from alembic import op

revision: str = "0001_phase8_ai_rag_chunks"
down_revision: Union[str, Sequence[str], None] = None
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    # Schema `ai` and `vector` extension are pre-provisioned by 01-init-schemas-and-roles.sh.
    # Run as `nova_ai_migrator` (owner of schema `ai`), NEVER touching schema `core`.
    op.execute(
        """
        CREATE TABLE IF NOT EXISTS ai.document_chunks (
            id            UUID PRIMARY KEY,
            tenant_id     UUID NOT NULL,
            document_id   UUID NOT NULL,
            title         TEXT NOT NULL,
            chunk_index   INT NOT NULL,
            content       TEXT NOT NULL,
            metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
            embedding     vector(64) NOT NULL,
            created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
        );
        """
    )
    op.execute(
        """
        CREATE INDEX IF NOT EXISTS idx_ai_document_chunks_tenant_doc
            ON ai.document_chunks (tenant_id, document_id);
        """
    )
    op.execute(
        """
        CREATE INDEX IF NOT EXISTS idx_ai_document_chunks_tenant_doc_chunk
            ON ai.document_chunks (tenant_id, document_id, chunk_index);
        """
    )


def downgrade() -> None:
    op.execute("DROP INDEX IF EXISTS ai.idx_ai_document_chunks_tenant_doc_chunk;")
    op.execute("DROP INDEX IF EXISTS ai.idx_ai_document_chunks_tenant_doc;")
    op.execute("DROP TABLE IF EXISTS ai.document_chunks;")
