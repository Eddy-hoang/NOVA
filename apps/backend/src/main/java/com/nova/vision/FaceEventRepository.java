package com.nova.vision;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaceEventRepository extends JpaRepository<FaceEvent, UUID> {

    List<FaceEvent> findTop50ByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<FaceEvent> findByIdAndTenantId(UUID id, UUID tenantId);
}
