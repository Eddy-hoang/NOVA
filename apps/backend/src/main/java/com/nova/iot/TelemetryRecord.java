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
@Table(name = "telemetry", schema = "core")
public class TelemetryRecord {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "rssi_dbm")
    private Integer rssiDbm;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metrics", nullable = false, columnDefinition = "jsonb")
    private String metrics;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected TelemetryRecord() {}

    public TelemetryRecord(
            UUID id,
            UUID tenantId,
            UUID deviceId,
            Integer rssiDbm,
            String metrics,
            Instant recordedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.deviceId = deviceId;
        this.rssiDbm = rssiDbm;
        this.metrics = metrics;
        this.recordedAt = recordedAt;
    }

    public UUID getId() { return id; }
    public UUID getDeviceId() { return deviceId; }
    public Integer getRssiDbm() { return rssiDbm; }
    public String getMetrics() { return metrics; }
    public Instant getRecordedAt() { return recordedAt; }
}
