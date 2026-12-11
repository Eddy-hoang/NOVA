package com.nova.vision;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "vision_analyses", schema = "core")
public class VisionAnalysis {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "mode", nullable = false, length = 24)
    private String mode;

    @Column(name = "prompt", length = 1000)
    private String prompt;

    @Column(name = "mime_type", nullable = false, length = 64)
    private String mimeType;

    @Column(name = "extracted_text", columnDefinition = "text")
    private String extractedText;

    @Column(name = "summary", columnDefinition = "text")
    private String summary;

    @Column(name = "provider", length = 64)
    private String provider;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected VisionAnalysis() {}

    public VisionAnalysis(
            UUID id,
            UUID tenantId,
            UUID userId,
            String mode,
            String prompt,
            String mimeType,
            String extractedText,
            String summary,
            String provider,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.mode = mode;
        this.prompt = prompt;
        this.mimeType = mimeType;
        this.extractedText = extractedText;
        this.summary = summary;
        this.provider = provider;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getMode() {
        return mode;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getMimeType() {
        return mimeType;
    }

    public String getExtractedText() {
        return extractedText;
    }

    public String getSummary() {
        return summary;
    }

    public String getProvider() {
        return provider;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
