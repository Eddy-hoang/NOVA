package com.nova.learning;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "flashcards", schema = "core")
public class Flashcard {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "deck_id", nullable = false)
    private UUID deckId;

    @Column(name = "front", nullable = false, length = 1000)
    private String front;

    @Column(name = "back", nullable = false, length = 2000)
    private String back;

    @Column(name = "hint", length = 500)
    private String hint;

    @Column(name = "review_count", nullable = false)
    private int reviewCount;

    @Column(name = "ease_factor", nullable = false)
    private double easeFactor = 2.5;

    @Column(name = "interval_days", nullable = false)
    private int intervalDays;

    @Column(name = "next_review_at", nullable = false)
    private Instant nextReviewAt;

    @Column(name = "last_reviewed_at")
    private Instant lastReviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Flashcard() {}

    public Flashcard(
            UUID id,
            UUID tenantId,
            UUID deckId,
            String front,
            String back,
            String hint,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.deckId = deckId;
        this.front = front;
        this.back = back;
        this.hint = hint;
        this.reviewCount = 0;
        this.easeFactor = 2.5;
        this.intervalDays = 0;
        this.nextReviewAt = now;
        this.createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getDeckId() {
        return deckId;
    }

    public String getFront() {
        return front;
    }

    public String getBack() {
        return back;
    }

    public String getHint() {
        return hint;
    }

    public int getReviewCount() {
        return reviewCount;
    }

    public double getEaseFactor() {
        return easeFactor;
    }

    public int getIntervalDays() {
        return intervalDays;
    }

    public Instant getNextReviewAt() {
        return nextReviewAt;
    }

    public Instant getLastReviewedAt() {
        return lastReviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void applyReview(
            int reviewCount,
            double easeFactor,
            int intervalDays,
            Instant nextReviewAt,
            Instant reviewedAt) {
        this.reviewCount = reviewCount;
        this.easeFactor = easeFactor;
        this.intervalDays = intervalDays;
        this.nextReviewAt = nextReviewAt;
        this.lastReviewedAt = reviewedAt;
    }
}
