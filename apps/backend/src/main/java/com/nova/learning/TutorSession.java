package com.nova.learning;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "tutor_sessions", schema = "core")
public class TutorSession {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "topic", nullable = false, length = 200)
    private String topic;

    @Column(name = "level", nullable = false, length = 24)
    private String level = "intermediate";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "messages_json", nullable = false, columnDefinition = "jsonb")
    private String messagesJson = "[]";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TutorSession() {}

    public TutorSession(
            UUID id,
            UUID tenantId,
            UUID userId,
            String topic,
            String level,
            String messagesJson,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.topic = topic;
        this.level = level;
        this.messagesJson = messagesJson != null ? messagesJson : "[]";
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

    public String getTopic() {
        return topic;
    }

    public String getLevel() {
        return level;
    }

    public String getMessagesJson() {
        return messagesJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void updateMessages(String messagesJson, Instant now) {
        this.messagesJson = messagesJson != null ? messagesJson : "[]";
        this.updatedAt = now;
    }
}
