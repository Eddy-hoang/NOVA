package com.nova.common;

import com.nova.audit.AuditService;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Builds consistent 403/404 failures for tenant/user-owned resources and records an isolated
 * DENIED audit entry when a resource exists but belongs to another tenant or user.
 */
@Component
public class AccessGuard {

    private final AuditService auditService;

    public AccessGuard(AuditService auditService) {
        this.auditService = auditService;
    }

    /**
     * @param existsElsewhere true when the resource id exists but is not owned by the caller
     * @param codePrefix e.g. {@code QUIZ} producing {@code QUIZ_FORBIDDEN} / {@code QUIZ_NOT_FOUND}
     * @param humanName e.g. {@code Quiz}
     */
    public ApiException denyOrNotFound(
            boolean existsElsewhere,
            UUID tenantId,
            UUID userId,
            String action,
            String resourceType,
            UUID resourceId,
            String codePrefix,
            String humanName) {
        if (existsElsewhere) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    resourceType,
                    resourceId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_or_user_access"));
            return new ApiException(
                    HttpStatus.FORBIDDEN,
                    codePrefix + "_FORBIDDEN",
                    "Forbidden " + humanName + " Access",
                    "forbidden",
                    "You do not have permission to access this " + humanName.toLowerCase() + ".");
        }
        return new ApiException(
                HttpStatus.NOT_FOUND,
                codePrefix + "_NOT_FOUND",
                humanName + " Not Found",
                "not-found",
                humanName + " was not found.");
    }
}
