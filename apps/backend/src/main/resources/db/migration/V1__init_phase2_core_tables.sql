-- NOVA AIoT — Phase 2 Core Schema Baseline (Owned exclusively by Java + Flyway)
-- Uses UUID primary keys, UTC timestamps, tenant isolation, and explicit indexes.

CREATE TABLE IF NOT EXISTS core.tenants (
    id          UUID PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS core.users (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL REFERENCES core.tenants(id),
    email          VARCHAR(255) NOT NULL UNIQUE,
    display_name   VARCHAR(80) NOT NULL,
    password_hash  VARCHAR(255) NOT NULL,
    status         VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_users_tenant ON core.users(tenant_id);

CREATE TABLE IF NOT EXISTS core.user_roles (
    user_id     UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    role_name   VARCHAR(40) NOT NULL,
    PRIMARY KEY (user_id, role_name)
);

CREATE TABLE IF NOT EXISTS core.refresh_tokens (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    token_hash   VARCHAR(128) NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ NOT NULL,
    revoked_at   TIMESTAMPTZ,
    replaced_by  UUID,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON core.refresh_tokens(user_id);

CREATE TABLE IF NOT EXISTS core.robots (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES core.tenants(id),
    hardware_uid      VARCHAR(128) NOT NULL UNIQUE,
    name              VARCHAR(100) NOT NULL,
    firmware_version  VARCHAR(40) NOT NULL,
    status            VARCHAR(32) NOT NULL DEFAULT 'OFFLINE',
    emotion_state     VARCHAR(32) NOT NULL DEFAULT 'IDLE',
    last_seen_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_robots_tenant ON core.robots(tenant_id);

CREATE TABLE IF NOT EXISTS core.device_credentials (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES core.tenants(id),
    device_kind   VARCHAR(20) NOT NULL CHECK (device_kind IN ('ROBOT', 'IOT')),
    device_id     UUID NOT NULL,
    token_hash    VARCHAR(128) NOT NULL UNIQUE,
    revoked_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_device_creds_device ON core.device_credentials(device_kind, device_id);

CREATE TABLE IF NOT EXISTS core.device_settings (
    robot_id     UUID PRIMARY KEY REFERENCES core.robots(id) ON DELETE CASCADE,
    volume       INTEGER NOT NULL DEFAULT 65 CHECK (volume BETWEEN 0 AND 100),
    brightness   INTEGER NOT NULL DEFAULT 80 CHECK (brightness BETWEEN 0 AND 100),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS core.device_pairing_sessions (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES core.tenants(id),
    created_by      UUID NOT NULL REFERENCES core.users(id),
    pairing_code    VARCHAR(32) NOT NULL UNIQUE,
    attempts        INTEGER NOT NULL DEFAULT 0,
    max_attempts    INTEGER NOT NULL DEFAULT 5,
    expires_at      TIMESTAMPTZ NOT NULL,
    consumed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_pairing_tenant ON core.device_pairing_sessions(tenant_id, expires_at);

CREATE TABLE IF NOT EXISTS core.device_events (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES core.tenants(id),
    device_id    UUID NOT NULL,
    event_type   VARCHAR(64) NOT NULL,
    payload      JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_device_events_lookup ON core.device_events(tenant_id, device_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.iot_devices (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES core.tenants(id),
    device_code          VARCHAR(64) NOT NULL,
    name                 VARCHAR(100) NOT NULL,
    device_type          VARCHAR(32) NOT NULL CHECK (device_type IN ('LIGHT', 'FAN', 'PLUG', 'SENSOR')),
    room_name            VARCHAR(64),
    connectivity_status  VARCHAR(24) NOT NULL DEFAULT 'OFFLINE',
    current_state        JSONB NOT NULL DEFAULT '{}'::jsonb,
    last_seen_at         TIMESTAMPTZ,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, device_code)
);
CREATE INDEX IF NOT EXISTS idx_iot_devices_tenant ON core.iot_devices(tenant_id);

CREATE TABLE IF NOT EXISTS core.device_commands (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES core.tenants(id),
    device_id        UUID NOT NULL REFERENCES core.iot_devices(id) ON DELETE CASCADE,
    idempotency_key  UUID NOT NULL UNIQUE,
    action           VARCHAR(40) NOT NULL,
    parameters       JSONB NOT NULL DEFAULT '{}'::jsonb,
    status           VARCHAR(24) NOT NULL DEFAULT 'PENDING_ACK',
    expires_at       TIMESTAMPTZ NOT NULL,
    acknowledged_at  TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_device_commands_lookup ON core.device_commands(tenant_id, device_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.telemetry (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES core.tenants(id),
    device_id    UUID NOT NULL REFERENCES core.iot_devices(id) ON DELETE CASCADE,
    rssi_dbm     INTEGER,
    metrics      JSONB NOT NULL,
    recorded_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_telemetry_lookup ON core.telemetry(tenant_id, device_id, recorded_at DESC);

CREATE TABLE IF NOT EXISTS core.audit_logs (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL REFERENCES core.tenants(id),
    actor_user_id  UUID,
    actor_type     VARCHAR(32) NOT NULL,
    action         VARCHAR(64) NOT NULL,
    resource_type  VARCHAR(40) NOT NULL,
    resource_id    UUID,
    outcome        VARCHAR(24) NOT NULL,
    request_id     VARCHAR(64),
    detail         JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_time ON core.audit_logs(tenant_id, created_at DESC);
