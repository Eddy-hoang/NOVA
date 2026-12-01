package com.nova.robot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "device_credentials", schema = "core")
public class DeviceCredential {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "device_kind", nullable = false, length = 20)
    private String deviceKind;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 128)
    private String tokenHash;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DeviceCredential() {}

    public DeviceCredential(
            UUID id,
            UUID tenantId,
            String deviceKind,
            UUID deviceId,
            String tokenHash,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.deviceKind = deviceKind;
        this.deviceId = deviceId;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getDeviceKind() { return deviceKind; }
    public UUID getDeviceId() { return deviceId; }
    public Instant getRevokedAt() { return revokedAt; }
    public void revoke(Instant when) { this.revokedAt = when; }
}
