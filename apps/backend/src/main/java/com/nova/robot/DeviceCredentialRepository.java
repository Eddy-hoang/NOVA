package com.nova.robot;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceCredentialRepository extends JpaRepository<DeviceCredential, UUID> {
    Optional<DeviceCredential> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    void deleteByDeviceKindAndDeviceId(String deviceKind, UUID deviceId);
}
