package com.nova.robot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "robots", schema = "core")
public class Robot {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "hardware_uid", nullable = false, unique = true, length = 128)
    private String hardwareUid;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "firmware_version", nullable = false, length = 40)
    private String firmwareVersion;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "OFFLINE";

    @Column(name = "emotion_state", nullable = false, length = 32)
    private String emotionState = "IDLE";

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Robot() {}

    public Robot(
            UUID id,
            UUID tenantId,
            String hardwareUid,
            String name,
            String firmwareVersion,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.hardwareUid = hardwareUid;
        this.name = name;
        this.firmwareVersion = firmwareVersion;
        this.status = "OFFLINE";
        this.emotionState = "IDLE";
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getHardwareUid() { return hardwareUid; }
    public String getName() { return name; }
    public String getFirmwareVersion() { return firmwareVersion; }
    public String getStatus() { return status; }
    public String getEmotionState() { return emotionState; }
    public Instant getLastSeenAt() { return lastSeenAt; }

    public void setName(String name) { this.name = name; }
    public void setFirmwareVersion(String firmwareVersion) { this.firmwareVersion = firmwareVersion; }
    public void setStatus(String status) { this.status = status; }
    public void setEmotionState(String emotionState) { this.emotionState = emotionState; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}
