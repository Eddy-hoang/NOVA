package com.nova.vision;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaceProfileRepository extends JpaRepository<FaceProfile, UUID> {

    List<FaceProfile> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<FaceProfile> findByIdAndTenantId(UUID id, UUID tenantId);
}
