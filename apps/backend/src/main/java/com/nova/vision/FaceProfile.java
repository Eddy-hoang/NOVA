package com.nova.vision;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "face_profiles", schema = "core")
public class FaceProfile {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "role_tag", length = 64)
    private String roleTag;

    @Column(name = "consent_granted", nullable = false)
    private boolean consentGranted;

    @Column(name = "image_path", nullable = false, length = 512)
    private String imagePath;

    @Column(name = "mime_type", nullable = false, length = 64)
    private String mimeType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FaceProfile() {}

    public FaceProfile(
            UUID id,
            UUID tenantId,
            UUID userId,
            String name,
            String roleTag,
            boolean consentGranted,
            String imagePath,
            String mimeType,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.name = name;
        this.roleTag = roleTag;
        this.consentGranted = consentGranted;
        this.imagePath = imagePath;
        this.mimeType = mimeType;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public String getRoleTag() { return roleTag; }
    public boolean isConsentGranted() { return consentGranted; }
    public String getImagePath() { return imagePath; }
    public String getMimeType() { return mimeType; }
    public Instant getCreatedAt() { return createdAt; }
}
