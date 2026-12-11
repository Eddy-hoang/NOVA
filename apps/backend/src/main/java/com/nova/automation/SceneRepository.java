package com.nova.automation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SceneRepository extends JpaRepository<Scene, UUID> {
    List<Scene> findByTenantIdOrderByUpdatedAtDesc(UUID tenantId);

    Optional<Scene> findByIdAndTenantId(UUID id, UUID tenantId);
}
