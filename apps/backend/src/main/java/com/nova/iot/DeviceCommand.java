package com.nova.iot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "device_commands", schema = "core")
public class DeviceCommand {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "idempotency_key", nullable = false, unique = true)
    private UUID idempotencyKey;

    @Column(name = "action", nullable = false, length = 40)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters", nullable = false, columnDefinition = "jsonb")
    private String parameters = "{}";

    @Column(name = "status", nullable = false, length = 24)
    private String status = "PENDING_ACK";

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DeviceCommand() {}

    public DeviceCommand(
            UUID id,
            UUID tenantId,
            UUID deviceId,
            UUID idempotencyKey,
            String action,
            String parameters,
            Instant expiresAt,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.deviceId = deviceId;
        this.idempotencyKey = idempotencyKey;
        this.action = action;
        this.parameters = parameters != null ? parameters : "{}";
        this.status = "PENDING_ACK";
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getDeviceId() { return deviceId; }
    public UUID getIdempotencyKey() { return idempotencyKey; }
    public String getAction() { return action; }
    public String getParameters() { return parameters; }
    public String getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
    public Instant getCreatedAt() { return createdAt; }

    public void markAcknowledged(String status, Instant when) {
        this.status = status;
        this.acknowledgedAt = when;
    }

    public void markTimeout() {
        this.status = "TIMEOUT";
    }
}
