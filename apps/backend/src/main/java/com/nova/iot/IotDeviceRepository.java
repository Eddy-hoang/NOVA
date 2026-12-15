package com.nova.iot;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IotDeviceRepository extends JpaRepository<IotDevice, UUID> {
    Page<IotDevice> findAllByTenantId(UUID tenantId, Pageable pageable);
    Optional<IotDevice> findByIdAndTenantId(UUID id, UUID tenantId);
    boolean existsByTenantIdAndDeviceCode(UUID tenantId, String deviceCode);
    List<IotDevice> findAllByConnectivityStatus(String connectivityStatus);
}
