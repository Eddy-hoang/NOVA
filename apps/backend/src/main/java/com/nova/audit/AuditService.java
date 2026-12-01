package com.nova.audit;

import com.nova.common.RequestIdFilter;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Records security and IoT audit events without ever logging secrets. */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    /** Participates in caller transaction so newly created Tenant/Device FKs are visible. */
    @Transactional
    public void record(
            UUID tenantId,
            UUID actorUserId,
            String actorType,
            String action,
            String resourceType,
            UUID resourceId,
            String outcome,
            Map<String, Object> detailMap) {
        saveEntry(tenantId, actorUserId, actorType, action, resourceType, resourceId, outcome, detailMap);
    }

    /** Runs in an independent transaction so DENIED audit logs persist even if caller rolls back. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIsolated(
            UUID tenantId,
            UUID actorUserId,
            String actorType,
            String action,
            String resourceType,
            UUID resourceId,
            String outcome,
            Map<?, ?> detailMap) {
        saveEntry(tenantId, actorUserId, actorType, action, resourceType, resourceId, outcome, detailMap);
    }

    private void saveEntry(
            UUID tenantId,
            UUID actorUserId,
            String actorType,
            String action,
            String resourceType,
            UUID resourceId,
            String outcome,
            Map<?, ?> detailMap) {
        String detailJson = "{}";
        if (detailMap != null && !detailMap.isEmpty()) {
            try {
                detailJson = objectMapper.writeValueAsString(detailMap);
            } catch (Exception ignored) {
                detailJson = "{}";
            }
        }
        AuditLog entry =
                new AuditLog(
                        UUID.randomUUID(),
                        tenantId,
                        actorUserId,
                        actorType,
                        action,
                        resourceType,
                        resourceId,
                        outcome,
                        MDC.get(RequestIdFilter.MDC_KEY),
                        detailJson,
                        Instant.now());
        auditLogRepository.save(entry);
    }
}
