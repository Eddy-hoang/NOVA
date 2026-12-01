-- NOVA AIoT — Phase 3 Conversation Persistence (Owned exclusively by Java + Flyway)
-- Never modify V1 or V2; add new tenant-isolated tables for text & voice conversations.

CREATE TABLE IF NOT EXISTS core.conversations (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES core.tenants(id),
    user_id     UUID NOT NULL REFERENCES core.users(id),
    title       VARCHAR(160) NOT NULL DEFAULT 'Cuộc trò chuyện mới',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_conversations_owner ON core.conversations(tenant_id, user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS core.messages (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    conversation_id    UUID NOT NULL,
    role               VARCHAR(16) NOT NULL CHECK (role IN ('user', 'assistant')),
    content            TEXT NOT NULL,
    tool_calls         JSONB NOT NULL DEFAULT '[]'::jsonb,
    provider_metadata  JSONB NOT NULL DEFAULT '{}'::jsonb,
    request_id         VARCHAR(64),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tenant_id, conversation_id)
        REFERENCES core.conversations(tenant_id, id)
        ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_messages_conversation ON core.messages(tenant_id, conversation_id, created_at ASC);
