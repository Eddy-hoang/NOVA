-- NOVA AIoT — Phase 7 Smart Hub (Rooms, Scenes, Automations) & Learning Core (Reminders, Pomodoro)
-- Owned exclusively by Java + Flyway in schema `core`. Never modify V1, V2, or V3.

CREATE TABLE IF NOT EXISTS core.rooms (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES core.tenants(id),
    name        VARCHAR(80) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, name)
);
CREATE INDEX IF NOT EXISTS idx_rooms_tenant ON core.rooms(tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS core.scenes (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES core.tenants(id),
    name          VARCHAR(120) NOT NULL,
    description   VARCHAR(500),
    actions_json  JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_scenes_tenant ON core.scenes(tenant_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS core.automation_rules (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES core.tenants(id),
    name                 VARCHAR(120) NOT NULL,
    trigger_type         VARCHAR(40) NOT NULL CHECK (trigger_type IN ('MANUAL', 'SCHEDULE', 'TELEMETRY_THRESHOLD', 'DEVICE_STATE')),
    trigger_config_json  JSONB NOT NULL DEFAULT '{}'::jsonb,
    condition_json       JSONB NOT NULL DEFAULT '{}'::jsonb,
    action_json          JSONB NOT NULL DEFAULT '{}'::jsonb,
    enabled              BOOLEAN NOT NULL DEFAULT TRUE,
    cooldown_seconds     INTEGER NOT NULL DEFAULT 30 CHECK (cooldown_seconds >= 0 AND cooldown_seconds <= 86400),
    last_triggered_at    TIMESTAMPTZ,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_automation_rules_tenant ON core.automation_rules(tenant_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS core.automation_runs (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES core.tenants(id),
    rule_id      UUID NOT NULL,
    status       VARCHAR(32) NOT NULL CHECK (status IN ('SUCCESS', 'PARTIAL_FAILURE', 'FAILED', 'SKIPPED_COOLDOWN', 'SKIPPED_DISABLED', 'BLOCKED_LOOP')),
    summary      TEXT NOT NULL DEFAULT '',
    executed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tenant_id, rule_id)
        REFERENCES core.automation_rules(tenant_id, id)
        ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_automation_runs_lookup ON core.automation_runs(tenant_id, rule_id, executed_at DESC);

CREATE TABLE IF NOT EXISTS core.reminders (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES core.tenants(id),
    user_id          UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    title            VARCHAR(200) NOT NULL,
    due_at           TIMESTAMPTZ NOT NULL,
    timezone         VARCHAR(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
    recurrence_rule  VARCHAR(120),
    status           VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'COMPLETED', 'CANCELLED')),
    completed_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_reminders_owner ON core.reminders(tenant_id, user_id, due_at ASC);

CREATE TABLE IF NOT EXISTS core.pomodoro_sessions (
    id                       UUID PRIMARY KEY,
    tenant_id                UUID NOT NULL REFERENCES core.tenants(id),
    user_id                  UUID NOT NULL REFERENCES core.users(id) ON DELETE CASCADE,
    topic                    VARCHAR(160) NOT NULL DEFAULT 'Focus Session',
    focus_minutes            INTEGER NOT NULL CHECK (focus_minutes BETWEEN 1 AND 180),
    break_minutes            INTEGER NOT NULL DEFAULT 5 CHECK (break_minutes BETWEEN 1 AND 60),
    status                   VARCHAR(24) NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'PAUSED', 'COMPLETED', 'CANCELLED')),
    started_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    paused_at                TIMESTAMPTZ,
    ended_at                 TIMESTAMPTZ,
    completed_focus_seconds  INTEGER NOT NULL DEFAULT 0 CHECK (completed_focus_seconds >= 0),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_pomodoro_sessions_owner ON core.pomodoro_sessions(tenant_id, user_id, created_at DESC);
