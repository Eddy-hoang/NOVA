package com.nova.automation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "automation_runs", schema = "core")
public class AutomationRun {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "rule_id", nullable = false)
    private UUID ruleId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "summary", nullable = false, columnDefinition = "text")
    private String summary;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    protected AutomationRun() {}

    public AutomationRun(
            UUID id,
            UUID tenantId,
            UUID ruleId,
            String status,
            String summary,
            Instant executedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.ruleId = ruleId;
        this.status = status;
        this.summary = summary != null ? summary : "";
        this.executedAt = executedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getRuleId() {
        return ruleId;
    }

    public String getStatus() {
        return status;
    }

    public String getSummary() {
        return summary;
    }

    public Instant getExecutedAt() {
        return executedAt;
    }
}
