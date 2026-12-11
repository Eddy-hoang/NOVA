package com.nova.learning;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizRepository extends JpaRepository<Quiz, UUID> {

    List<Quiz> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId);

    Optional<Quiz> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);

    long countByTenantIdAndUserId(UUID tenantId, UUID userId);
}
