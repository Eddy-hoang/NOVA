package com.nova.automation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutomationRunRepository extends JpaRepository<AutomationRun, UUID> {
    List<AutomationRun> findTop50ByTenantIdAndRuleIdOrderByExecutedAtDesc(UUID tenantId, UUID ruleId);
}
