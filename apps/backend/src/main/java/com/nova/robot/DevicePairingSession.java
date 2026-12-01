package com.nova.robot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "device_pairing_sessions", schema = "core")
public class DevicePairingSession {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "pairing_code", nullable = false, unique = true, length = 32)
    private String pairingCode;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 5;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DevicePairingSession() {}

    public DevicePairingSession(
            UUID id,
            UUID tenantId,
            UUID createdBy,
            String pairingCode,
            Instant expiresAt,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.createdBy = createdBy;
        this.pairingCode = pairingCode;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getPairingCode() { return pairingCode; }
    public int getAttempts() { return attempts; }
    public int getMaxAttempts() { return maxAttempts; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getConsumedAt() { return consumedAt; }

    public void incrementAttempts() { this.attempts++; }
    public void markConsumed(Instant when) { this.consumedAt = when; }
}
