package com.nova.learning;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PomodoroSessionRepository extends JpaRepository<PomodoroSession, UUID> {
    List<PomodoroSession> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId);

    Optional<PomodoroSession> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);

    Optional<PomodoroSession> findFirstByTenantIdAndUserIdAndStatusInOrderByCreatedAtDesc(
            UUID tenantId, UUID userId, Collection<String> statuses);

    long countByTenantIdAndUserId(UUID tenantId, UUID userId);

    long countByTenantIdAndUserIdAndStatus(UUID tenantId, UUID userId, String status);

    long countByTenantIdAndUserIdAndStatusIn(
            UUID tenantId, UUID userId, Collection<String> statuses);

    @Query(
            "SELECT COALESCE(SUM(p.completedFocusSeconds), 0) FROM PomodoroSession p "
                    + "WHERE p.tenantId = :tenantId AND p.userId = :userId")
    long sumCompletedFocusSeconds(
            @Param("tenantId") UUID tenantId, @Param("userId") UUID userId);
}
