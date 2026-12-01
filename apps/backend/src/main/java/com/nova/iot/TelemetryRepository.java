package com.nova.iot;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TelemetryRepository extends JpaRepository<TelemetryRecord, UUID> {
    List<TelemetryRecord> findTop20ByTenantIdAndDeviceIdOrderByRecordedAtDesc(UUID tenantId, UUID deviceId);
}
