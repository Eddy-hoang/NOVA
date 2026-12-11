package com.nova.memory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "memory_items", schema = "core")
public class MemoryItem {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "category", nullable = false, length = 40)
    private String category;

    @Column(name = "content", nullable = false, length = 2000)
    private String content;

    @Column(name = "consent_granted", nullable = false)
    private boolean consentGranted;

    @Column(name = "consented_at", nullable = false)
    private Instant consentedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MemoryItem() {}

    public MemoryItem(
            UUID id,
            UUID tenantId,
            UUID userId,
            String category,
            String content,
            boolean consentGranted,
            Instant consentedAt,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.category = category;
        this.content = content;
        this.consentGranted = consentGranted;
        this.consentedAt = consentedAt;
        this.createdAt = now;
        this.updatedAt = now;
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

    public String getCategory() {
        return category;
    }

    public String getContent() {
        return content;
    }

    public boolean isConsentGranted() {
        return consentGranted;
    }

    public Instant getConsentedAt() {
        return consentedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
