package com.nova.iot;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceCommandRepository extends JpaRepository<DeviceCommand, UUID> {
    Optional<DeviceCommand> findByIdempotencyKey(UUID idempotencyKey);
    Optional<DeviceCommand> findByIdempotencyKeyAndTenantId(UUID idempotencyKey, UUID tenantId);
    Optional<DeviceCommand> findByIdAndTenantIdAndDeviceId(UUID id, UUID tenantId, UUID deviceId);
    List<DeviceCommand> findTop20ByTenantIdAndDeviceIdOrderByCreatedAtDesc(UUID tenantId, UUID deviceId);
}
