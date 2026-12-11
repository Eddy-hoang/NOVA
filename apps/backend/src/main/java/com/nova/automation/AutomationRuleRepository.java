package com.nova.automation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutomationRuleRepository extends JpaRepository<AutomationRule, UUID> {
    List<AutomationRule> findByTenantIdOrderByUpdatedAtDesc(UUID tenantId);

    Optional<AutomationRule> findByIdAndTenantId(UUID id, UUID tenantId);
}
