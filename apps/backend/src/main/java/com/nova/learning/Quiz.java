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
@Table(name = "quizzes", schema = "core")
public class Quiz {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "topic", nullable = false, length = 200)
    private String topic;

    @Column(name = "difficulty", nullable = false, length = 24)
    private String difficulty = "medium";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "questions_json", nullable = false, columnDefinition = "jsonb")
    private String questionsJson = "[]";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Quiz() {}

    public Quiz(
            UUID id,
            UUID tenantId,
            UUID userId,
            String title,
            String topic,
            String difficulty,
            String questionsJson,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.title = title;
        this.topic = topic;
        this.difficulty = difficulty;
        this.questionsJson = questionsJson != null ? questionsJson : "[]";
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

    public String getTitle() {
        return title;
    }

    public String getTopic() {
        return topic;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public String getQuestionsJson() {
        return questionsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
