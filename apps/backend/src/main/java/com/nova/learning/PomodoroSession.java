package com.nova.learning;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pomodoro_sessions", schema = "core")
public class PomodoroSession {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "topic", nullable = false, length = 160)
    private String topic = "Focus Session";

    @Column(name = "focus_minutes", nullable = false)
    private int focusMinutes;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes;

    @Column(name = "status", nullable = false, length = 24)
    private String status = "RUNNING";

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "paused_at")
    private Instant pausedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "completed_focus_seconds", nullable = false)
    private int completedFocusSeconds = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PomodoroSession() {}

    public PomodoroSession(
            UUID id,
            UUID tenantId,
            UUID userId,
            String topic,
            int focusMinutes,
            int breakMinutes,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.topic = topic;
        this.focusMinutes = focusMinutes;
        this.breakMinutes = breakMinutes;
        this.status = "RUNNING";
        this.startedAt = now;
        this.completedFocusSeconds = 0;
        this.createdAt = now;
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

    public int getFocusMinutes() {
        return focusMinutes;
    }

    public int getBreakMinutes() {
        return breakMinutes;
    }

    public String getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getPausedAt() {
        return pausedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public int getCompletedFocusSeconds() {
        return completedFocusSeconds;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void markPaused(int addedSeconds, Instant now) {
        this.completedFocusSeconds += Math.max(0, addedSeconds);
        this.pausedAt = now;
        this.status = "PAUSED";
    }

    public void markResumed(Instant now) {
        this.startedAt = now;
        this.pausedAt = null;
        this.status = "RUNNING";
    }

    public void markStopped(int addedSeconds, boolean completed, Instant now) {
        this.completedFocusSeconds += Math.max(0, addedSeconds);
        this.pausedAt = null;
        this.endedAt = now;
        this.status = completed ? "COMPLETED" : "CANCELLED";
    }
}
