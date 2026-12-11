package com.nova.automation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "automation_rules", schema = "core")
public class AutomationRule {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "trigger_type", nullable = false, length = 40)
    private String triggerType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "trigger_config_json", nullable = false, columnDefinition = "jsonb")
    private String triggerConfigJson = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "condition_json", nullable = false, columnDefinition = "jsonb")
    private String conditionJson = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "action_json", nullable = false, columnDefinition = "jsonb")
    private String actionJson = "{}";

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "cooldown_seconds", nullable = false)
    private int cooldownSeconds = 30;

    @Column(name = "last_triggered_at")
    private Instant lastTriggeredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AutomationRule() {}

    public AutomationRule(
            UUID id,
            UUID tenantId,
            String name,
            String triggerType,
            String triggerConfigJson,
            String conditionJson,
            String actionJson,
            boolean enabled,
            int cooldownSeconds,
            Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.triggerType = triggerType;
        this.triggerConfigJson = triggerConfigJson != null ? triggerConfigJson : "{}";
        this.conditionJson = conditionJson != null ? conditionJson : "{}";
        this.actionJson = actionJson != null ? actionJson : "{}";
        this.enabled = enabled;
        this.cooldownSeconds = cooldownSeconds;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public String getTriggerType() {
        return triggerType;
    }

    public String getTriggerConfigJson() {
        return triggerConfigJson;
    }

    public String getConditionJson() {
        return conditionJson;
    }

    public String getActionJson() {
        return actionJson;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getCooldownSeconds() {
        return cooldownSeconds;
    }

    public Instant getLastTriggeredAt() {
        return lastTriggeredAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setTriggerType(String triggerType) {
        this.triggerType = triggerType;
    }

    public void setTriggerConfigJson(String triggerConfigJson) {
        this.triggerConfigJson = triggerConfigJson != null ? triggerConfigJson : "{}";
    }

    public void setConditionJson(String conditionJson) {
        this.conditionJson = conditionJson != null ? conditionJson : "{}";
    }

    public void setActionJson(String actionJson) {
        this.actionJson = actionJson != null ? actionJson : "{}";
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setCooldownSeconds(int cooldownSeconds) {
        this.cooldownSeconds = cooldownSeconds;
    }

    public void setLastTriggeredAt(Instant lastTriggeredAt) {
        this.lastTriggeredAt = lastTriggeredAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
