-- Phase 9: Safe Firmware OTA Release Manifest Metadata (schema core only).
-- Tracks verified SHA-256 firmware manifests & rollback state without auto-flashing hardware.

CREATE TABLE core.firmware_releases (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID NOT NULL REFERENCES core.tenants(id) ON DELETE CASCADE,
    version           VARCHAR(64) NOT NULL,
    channel           VARCHAR(32) NOT NULL DEFAULT 'STABLE',
    sha256            VARCHAR(64) NOT NULL,
    binary_size_bytes BIGINT NOT NULL CHECK (binary_size_bytes BETWEEN 1 AND 4194304),
    download_url      TEXT NOT NULL,
    release_notes     TEXT NOT NULL DEFAULT '',
    rollback_allowed  BOOLEAN NOT NULL DEFAULT TRUE,
    status            VARCHAR(24) NOT NULL DEFAULT 'STAGED',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_firmware_releases_tenant_version UNIQUE (tenant_id, version)
);

CREATE INDEX idx_firmware_releases_tenant_created
    ON core.firmware_releases (tenant_id, created_at DESC);

