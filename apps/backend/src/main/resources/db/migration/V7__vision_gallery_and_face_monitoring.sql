-- NOVA AIoT — Vision Image Gallery & Face Detection/Recognition Monitoring

ALTER TABLE core.vision_analyses
    ADD COLUMN IF NOT EXISTS source VARCHAR(32) NOT NULL DEFAULT 'WEB_UPLOAD',
    ADD COLUMN IF NOT EXISTS robot_id UUID,
    ADD COLUMN IF NOT EXISTS image_path VARCHAR(512);

CREATE TABLE IF NOT EXISTS core.face_profiles (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES core.tenants(id),
    user_id         UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    name            VARCHAR(100) NOT NULL,
    role_tag        VARCHAR(64),
    consent_granted BOOLEAN NOT NULL CHECK (consent_granted = TRUE),
    image_path      VARCHAR(512) NOT NULL,
    mime_type       VARCHAR(64) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_face_profiles_tenant
    ON core.face_profiles(tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.face_events (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES core.tenants(id),
    user_id           UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    robot_id          UUID,
    source            VARCHAR(32) NOT NULL,
    face_count        INTEGER NOT NULL DEFAULT 0 CHECK (face_count >= 0),
    recognized_names  JSONB NOT NULL DEFAULT '[]'::jsonb,
    detections_json   JSONB NOT NULL DEFAULT '[]'::jsonb,
    summary           TEXT,
    image_path        VARCHAR(512),
    mime_type         VARCHAR(64),
    provider          VARCHAR(64),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_face_events_tenant
    ON core.face_events(tenant_id, created_at DESC);
