package com.nova.vision;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "face_events", schema = "core")
public class FaceEvent {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "robot_id")
    private UUID robotId;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "face_count", nullable = false)
    private int faceCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recognized_names", nullable = false, columnDefinition = "jsonb")
    private String recognizedNames = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detections_json", nullable = false, columnDefinition = "jsonb")
    private String detectionsJson = "[]";

    @Column(name = "summary", columnDefinition = "text")
    private String summary;

    @Column(name = "image_path", length = 512)
    private String imagePath;

    @Column(name = "mime_type", length = 64)
    private String mimeType;

    @Column(name = "provider", length = 64)
    private String provider;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FaceEvent() {}

    public FaceEvent(
            UUID id,
            UUID tenantId,
            UUID userId,
            UUID robotId,
            String source,
            int faceCount,
            String recognizedNames,
            String detectionsJson,
            String summary,
            String imagePath,
            String mimeType,
            String provider,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.robotId = robotId;
        this.source = source;
        this.faceCount = faceCount;
        this.recognizedNames = recognizedNames != null ? recognizedNames : "[]";
        this.detectionsJson = detectionsJson != null ? detectionsJson : "[]";
        this.summary = summary;
        this.imagePath = imagePath;
        this.mimeType = mimeType;
        this.provider = provider;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    public UUID getRobotId() { return robotId; }
    public String getSource() { return source; }
    public int getFaceCount() { return faceCount; }
    public String getRecognizedNames() { return recognizedNames; }
    public String getDetectionsJson() { return detectionsJson; }
    public String getSummary() { return summary; }
    public String getImagePath() { return imagePath; }
    public String getMimeType() { return mimeType; }
    public String getProvider() { return provider; }
    public Instant getCreatedAt() { return createdAt; }
}
