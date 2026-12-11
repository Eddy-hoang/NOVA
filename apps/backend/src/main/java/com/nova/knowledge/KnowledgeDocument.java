package com.nova.knowledge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "knowledge_documents", schema = "core")
public class KnowledgeDocument {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "source_type", nullable = false, length = 32)
    private String sourceType = "TEXT";

    @Column(name = "content_text", nullable = false, columnDefinition = "text")
    private String contentText;

    @Column(name = "content_size_bytes", nullable = false)
    private int contentSizeBytes;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "status", nullable = false, length = 24)
    private String status = "PENDING";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected KnowledgeDocument() {}

    public KnowledgeDocument(
            UUID id,
            UUID tenantId,
            UUID userId,
            String title,
            String sourceType,
            String contentText,
            int contentSizeBytes,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.title = title;
        this.sourceType = sourceType;
        this.contentText = contentText;
        this.contentSizeBytes = contentSizeBytes;
        this.chunkCount = 0;
        this.status = "PENDING";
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

    public String getTitle() {
        return title;
    }

    public String getSourceType() {
        return sourceType;
    }

    public String getContentText() {
        return contentText;
    }

    public int getContentSizeBytes() {
        return contentSizeBytes;
    }

    public int getChunkCount() {
        return chunkCount;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void markIndexed(int chunkCount, Instant now) {
        this.chunkCount = Math.max(0, chunkCount);
        this.status = "INDEXED";
        this.updatedAt = now;
    }

    public void markFailed(Instant now) {
        this.status = "FAILED";
        this.updatedAt = now;
    }
}
