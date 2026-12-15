package com.nova.vision;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisionAnalysisRepository extends JpaRepository<VisionAnalysis, UUID> {

    List<VisionAnalysis> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId);

    Optional<VisionAnalysis> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);
}
