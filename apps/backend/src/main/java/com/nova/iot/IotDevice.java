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
@Table(name = "iot_devices", schema = "core")
public class IotDevice {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "device_code", nullable = false, length = 64)
    private String deviceCode;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "device_type", nullable = false, length = 32)
    private String deviceType;

    @Column(name = "room_name", length = 64)
    private String roomName;

    @Column(name = "connectivity_status", nullable = false, length = 24)
    private String connectivityStatus = "OFFLINE";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "current_state", nullable = false, columnDefinition = "jsonb")
    private String currentState = "{}";

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IotDevice() {}

    public IotDevice(
            UUID id,
            UUID tenantId,
            String deviceCode,
            String name,
            String deviceType,
            String roomName,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.deviceCode = deviceCode;
        this.name = name;
        this.deviceType = deviceType;
        this.roomName = roomName;
        this.connectivityStatus = "OFFLINE";
        this.currentState = "{}";
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getDeviceCode() { return deviceCode; }
    public String getName() { return name; }
    public String getDeviceType() { return deviceType; }
    public String getRoomName() { return roomName; }
    public String getConnectivityStatus() { return connectivityStatus; }
    public String getCurrentState() { return currentState; }
    public Instant getLastSeenAt() { return lastSeenAt; }

    public void setName(String name) { this.name = name; }
    public void setRoomName(String roomName) { this.roomName = roomName; }
    public void setConnectivityStatus(String connectivityStatus) { this.connectivityStatus = connectivityStatus; }
    public void setCurrentState(String currentState) { this.currentState = currentState != null ? currentState : "{}"; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}
