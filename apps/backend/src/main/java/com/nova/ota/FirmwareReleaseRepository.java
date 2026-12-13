package com.nova.ota;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FirmwareReleaseRepository extends JpaRepository<FirmwareRelease, UUID> {
    List<FirmwareRelease> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    Optional<FirmwareRelease> findByIdAndTenantId(UUID id, UUID tenantId);
    boolean existsByTenantIdAndVersion(UUID tenantId, String version);
}
