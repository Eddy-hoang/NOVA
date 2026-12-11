-- NOVA AIoT — Phase 8 Knowledge Base, Consented Memory, Vision/OCR history, AI Tutor, Quizzes & Flashcards
-- Owned exclusively by Java + Flyway in schema `core`. Never modify V1, V2, V3 or V4.
-- Vector embeddings/chunks live in the Python-owned `ai` schema; Java stores only business metadata here.

CREATE TABLE IF NOT EXISTS core.knowledge_documents (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL REFERENCES core.tenants(id),
    user_id             UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    title               VARCHAR(200) NOT NULL,
    source_type         VARCHAR(32) NOT NULL DEFAULT 'TEXT' CHECK (source_type IN ('TEXT', 'NOTE', 'MARKDOWN', 'OCR')),
    content_text        TEXT NOT NULL,
    content_size_bytes  INTEGER NOT NULL CHECK (content_size_bytes >= 0),
    chunk_count         INTEGER NOT NULL DEFAULT 0 CHECK (chunk_count >= 0),
    status              VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'INDEXED', 'FAILED')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_knowledge_documents_tenant ON core.knowledge_documents(tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.memory_items (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES core.tenants(id),
    user_id          UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    category         VARCHAR(40) NOT NULL,
    content          VARCHAR(2000) NOT NULL,
    consent_granted  BOOLEAN NOT NULL CHECK (consent_granted = TRUE),
    consented_at     TIMESTAMPTZ NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_memory_items_owner ON core.memory_items(tenant_id, user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.quizzes (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES core.tenants(id),
    user_id         UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    topic           VARCHAR(200) NOT NULL,
    difficulty      VARCHAR(24) NOT NULL DEFAULT 'medium',
    questions_json  JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_quizzes_owner ON core.quizzes(tenant_id, user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.quiz_attempts (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES core.tenants(id),
    user_id          UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    quiz_id          UUID NOT NULL,
    answers_json     JSONB NOT NULL DEFAULT '[]'::jsonb,
    score            INTEGER NOT NULL CHECK (score >= 0),
    total_questions  INTEGER NOT NULL CHECK (total_questions >= 0),
    submitted_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tenant_id, quiz_id) REFERENCES core.quizzes(tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_quiz_attempts_owner ON core.quiz_attempts(tenant_id, user_id, submitted_at DESC);

CREATE TABLE IF NOT EXISTS core.flashcard_decks (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES core.tenants(id),
    user_id     UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    title       VARCHAR(200) NOT NULL,
    topic       VARCHAR(200) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_flashcard_decks_owner ON core.flashcard_decks(tenant_id, user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.flashcards (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES core.tenants(id),
    deck_id          UUID NOT NULL,
    front            VARCHAR(1000) NOT NULL,
    back             VARCHAR(2000) NOT NULL,
    hint             VARCHAR(500),
    review_count     INTEGER NOT NULL DEFAULT 0 CHECK (review_count >= 0),
    ease_factor      DOUBLE PRECISION NOT NULL DEFAULT 2.5 CHECK (ease_factor >= 1.3),
    interval_days    INTEGER NOT NULL DEFAULT 0 CHECK (interval_days >= 0),
    next_review_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_reviewed_at TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tenant_id, deck_id) REFERENCES core.flashcard_decks(tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_flashcards_deck ON core.flashcards(tenant_id, deck_id, created_at ASC);

CREATE TABLE IF NOT EXISTS core.tutor_sessions (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL REFERENCES core.tenants(id),
    user_id        UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    topic          VARCHAR(200) NOT NULL,
    level          VARCHAR(24) NOT NULL DEFAULT 'intermediate',
    messages_json  JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_tutor_sessions_owner ON core.tutor_sessions(tenant_id, user_id, updated_at DESC);

-- Vision/OCR metadata + extracted text only. Raw image bytes are NEVER persisted.
CREATE TABLE IF NOT EXISTS core.vision_analyses (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES core.tenants(id),
    user_id         UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    mode            VARCHAR(24) NOT NULL,
    prompt          VARCHAR(1000),
    mime_type       VARCHAR(64) NOT NULL,
    extracted_text  TEXT,
    summary         TEXT,
    provider        VARCHAR(64),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_vision_analyses_owner ON core.vision_analyses(tenant_id, user_id, created_at DESC);
