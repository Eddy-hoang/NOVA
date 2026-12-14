package com.nova.robot;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RobotRepository extends JpaRepository<Robot, UUID> {
    Optional<Robot> findByHardwareUid(String hardwareUid);
    List<Robot> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<Robot> findAllByStatus(String status);
    Optional<Robot> findByIdAndTenantId(UUID id, UUID tenantId);
}
