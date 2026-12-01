package com.nova.robot;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DevicePairingSessionRepository extends JpaRepository<DevicePairingSession, UUID> {
    Optional<DevicePairingSession> findByPairingCode(String pairingCode);
}
