package com.nova.robot;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceEventRepository extends JpaRepository<DeviceEvent, UUID> {
    List<DeviceEvent> findTop50ByTenantIdAndDeviceIdOrderByCreatedAtDesc(UUID tenantId, UUID deviceId);

    void deleteByTenantIdAndDeviceId(UUID tenantId, UUID deviceId);
}
