package com.nova.learning;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReminderRepository extends JpaRepository<Reminder, UUID> {
    List<Reminder> findByTenantIdAndUserIdOrderByDueAtAsc(UUID tenantId, UUID userId);

    List<Reminder> findByTenantIdAndUserIdAndStatusOrderByDueAtAsc(
            UUID tenantId, UUID userId, String status);

    Optional<Reminder> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);

    List<Reminder> findByStatusAndDueAtBetween(String status, Instant from, Instant to);
}
