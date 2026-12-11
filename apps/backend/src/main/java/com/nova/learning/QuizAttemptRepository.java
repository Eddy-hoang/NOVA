package com.nova.learning;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, UUID> {

    List<QuizAttempt> findByTenantIdAndUserIdOrderBySubmittedAtDesc(UUID tenantId, UUID userId);

    long countByTenantIdAndUserId(UUID tenantId, UUID userId);
}
