package com.nova.robot;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.common.TenantRealtimeEvent;
import com.nova.security.JwtService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Manages robot pairing, credentials, settings, online/offline lifecycle, and tenant isolation. */
@Service
public class RobotService {

    static final Duration HEARTBEAT_STALE_TIMEOUT = Duration.ofSeconds(90);

    private final RobotRepository robotRepository;
    private final DeviceCredentialRepository credentialRepository;
    private final DeviceSettingsRepository settingsRepository;
    private final DevicePairingSessionRepository pairingRepository;
    private final DeviceEventRepository eventRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectProvider<RobotCommandPushGateway> commandPushGateway;
    private final ObjectMapper objectMapper;
    private final String mqttBrokerHost;
    private final int mqttPort;

    public RobotService(
            RobotRepository robotRepository,
            DeviceCredentialRepository credentialRepository,
            DeviceSettingsRepository settingsRepository,
            DevicePairingSessionRepository pairingRepository,
            DeviceEventRepository eventRepository,
            AuditService auditService,
            ApplicationEventPublisher eventPublisher,
            ObjectProvider<RobotCommandPushGateway> commandPushGateway,
            ObjectMapper objectMapper,
            @Value("${MQTT_BROKER_HOST:localhost}") String mqttBrokerHost,
            @Value("${MQTT_BROKER_PORT:1883}") int mqttPort) {
        this.robotRepository = robotRepository;
        this.credentialRepository = credentialRepository;
        this.settingsRepository = settingsRepository;
        this.pairingRepository = pairingRepository;
        this.eventRepository = eventRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.commandPushGateway = commandPushGateway;
        this.objectMapper = objectMapper;
        this.mqttBrokerHost = mqttBrokerHost;
        this.mqttPort = mqttPort;
    }

    @Transactional
    public PairingTokenResponse createPairingToken(UUID tenantId, UUID userId) {
        String code = JwtService.generateOpaqueToken(6).toUpperCase().replace("-", "A").replace("_", "B");
        Instant now = Instant.now();
        Instant expiresAt = now.plus(Duration.ofMinutes(10));
        pairingRepository.save(
                new DevicePairingSession(
                        UUID.randomUUID(), tenantId, userId, code, expiresAt, now));
        auditService.record(
                tenantId, userId, "USER", "ROBOT_PAIRING_CREATED", "PAIRING_SESSION", null, "SUCCESS", Map.of());
        return new PairingTokenResponse(code, expiresAt);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public RobotProvisionResponse provisionRobot(
            String hardwareUid, String pairingCode, String firmwareVersion, String name) {
        DevicePairingSession session =
                pairingRepository
                        .findByPairingCode(pairingCode.trim())
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.UNAUTHORIZED,
                                                "ROBOT_INVALID_PAIRING_CODE",
                                                "Invalid Pairing Code",
                                                "unauthorized",
                                                "Pairing code is invalid."));

        Instant now = Instant.now();
        if (session.getConsumedAt() != null
                || session.getExpiresAt().isBefore(now)
                || session.getAttempts() >= session.getMaxAttempts()) {
            session.incrementAttempts();
            pairingRepository.save(session);
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "ROBOT_PAIRING_EXPIRED_OR_USED",
                    "Pairing Code Unavailable",
                    "unauthorized",
                    "Pairing code is expired, consumed, or exceeded max attempts.");
        }

        session.incrementAttempts();
        session.markConsumed(now);
        pairingRepository.save(session);

        UUID tenantId = session.getTenantId();
        Robot robot =
                robotRepository
                        .findByHardwareUid(hardwareUid.trim())
                        .map(
                                existing -> {
                                    if (!existing.getTenantId().equals(tenantId)) {
                                        throw new ApiException(
                                                HttpStatus.CONFLICT,
                                                "ROBOT_ALREADY_BOUND",
                                                "Robot Already Bound",
                                                "conflict",
                                                "Robot hardware UID belongs to another tenant.");
                                    }
                                    existing.setFirmwareVersion(firmwareVersion.trim());
                                    if (name != null && !name.isBlank()) {
                                        existing.setName(name.trim());
                                    }
                                    return existing;
                                })
                        .orElseGet(
                                () ->
                                        new Robot(
                                                UUID.randomUUID(),
                                                tenantId,
                                                hardwareUid.trim(),
                                                name != null && !name.isBlank()
                                                        ? name.trim()
                                                        : "NOVA Robot",
                                                firmwareVersion.trim(),
                                                now));
        robot = robotRepository.save(robot);

        UUID robotId = robot.getId();
        if (!settingsRepository.existsById(robotId)) {
            settingsRepository.save(new DeviceSettings(robotId, 65, 80, now));
        }

        String rawDeviceToken = "nvr_" + JwtService.generateOpaqueToken(32);
        credentialRepository.save(
                new DeviceCredential(
                        UUID.randomUUID(),
                        tenantId,
                        "ROBOT",
                        robotId,
                        JwtService.sha256Hex(rawDeviceToken),
                        now));

        recordDeviceEvent(tenantId, robotId, "ROBOT_PROVISIONED", Map.of("firmware", firmwareVersion));
        auditService.record(
                tenantId, null, "ROBOT", "ROBOT_PROVISION", "ROBOT", robotId, "SUCCESS", Map.of());

        return new RobotProvisionResponse(robotId, tenantId, rawDeviceToken, mqttBrokerHost, mqttPort);
    }

    @Transactional(readOnly = true)
    public List<RobotDto> listRobots(UUID tenantId) {
        return robotRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public RobotDto getRobot(UUID tenantId, UUID robotId) {
        Robot robot = requireOwnedRobot(tenantId, robotId);
        return toDto(robot);
    }

    @Transactional
    public RobotDto updateRobot(UUID tenantId, UUID userId, UUID robotId, String name) {
        Robot robot = requireOwnedRobot(tenantId, robotId);
        String trimmed = name.trim();
        robot.setName(trimmed);
        robotRepository.save(robot);

        recordDeviceEvent(tenantId, robotId, "ROBOT_UPDATED", Map.of("name", trimmed));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "ROBOT_UPDATED",
                "ROBOT",
                robotId,
                "SUCCESS",
                Map.of("name", trimmed));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "ROBOT_UPDATED",
                        Map.of("robotId", robotId.toString(), "name", trimmed)));
        return toDto(robot);
    }

    @Transactional
    public void deleteRobot(UUID tenantId, UUID userId, UUID robotId) {
        Robot robot = requireOwnedRobot(tenantId, robotId);
        RobotCommandPushGateway gateway = commandPushGateway.getIfAvailable();
        if (gateway != null) {
            gateway.closeSession(robotId, "robot_deleted");
        }

        credentialRepository.deleteByDeviceKindAndDeviceId("ROBOT", robotId);
        eventRepository.deleteByTenantIdAndDeviceId(tenantId, robotId);
        robotRepository.delete(robot);

        auditService.record(
                tenantId,
                userId,
                "USER",
                "ROBOT_DELETED",
                "ROBOT",
                robotId,
                "SUCCESS",
                Map.of("hardwareUid", robot.getHardwareUid(), "name", robot.getName()));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "ROBOT_DELETED",
                        Map.of(
                                "robotId", robotId.toString(),
                                "hardwareUid", robot.getHardwareUid())));
    }

    @Transactional
    public RobotDto updateSettings(
            UUID tenantId, UUID userId, UUID robotId, Integer volume, Integer brightness) {
        Robot robot = requireOwnedRobot(tenantId, robotId);
        Instant now = Instant.now();
        DeviceSettings settings =
                settingsRepository
                        .findById(robotId)
                        .orElseGet(() -> new DeviceSettings(robotId, 65, 80, now));
        settings.update(volume, brightness, now);
        settingsRepository.save(settings);

        RobotCommandPushGateway gateway = commandPushGateway.getIfAvailable();
        if (gateway != null) {
            if (volume != null) {
                gateway.sendCommand(robotId, UUID.randomUUID(), "SET_VOLUME", Map.of("volume", volume));
            }
            if (brightness != null) {
                gateway.sendCommand(
                        robotId, UUID.randomUUID(), "SET_BRIGHTNESS", Map.of("brightness", brightness));
            }
        }

        recordDeviceEvent(
                tenantId,
                robotId,
                "SETTINGS_UPDATED",
                Map.of("volume", settings.getVolume(), "brightness", settings.getBrightness()));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "ROBOT_SETTINGS_UPDATED",
                "ROBOT",
                robotId,
                "SUCCESS",
                Map.of("volume", settings.getVolume(), "brightness", settings.getBrightness()));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "ROBOT_SETTINGS_UPDATED",
                        Map.of(
                                "robotId", robotId.toString(),
                                "volume", settings.getVolume(),
                                "brightness", settings.getBrightness())));
        return toDto(robot, settings);
    }

    @Transactional(readOnly = true)
    public List<DeviceEventDto> getEvents(UUID tenantId, UUID robotId) {
        requireOwnedRobot(tenantId, robotId);
        return eventRepository
                .findTop50ByTenantIdAndDeviceIdOrderByCreatedAtDesc(tenantId, robotId)
                .stream()
                .map(
                        ev ->
                                new DeviceEventDto(
                                        ev.getId(), ev.getEventType(), ev.getPayload(), ev.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<RobotAuthContext> authenticateDeviceToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String hash = JwtService.sha256Hex(rawToken.trim());
        return credentialRepository
                .findByTokenHashAndRevokedAtIsNull(hash)
                .filter(c -> "ROBOT".equals(c.getDeviceKind()))
                .map(c -> new RobotAuthContext(c.getDeviceId(), c.getTenantId()));
    }

    @Transactional
    public void markOnline(UUID tenantId, UUID robotId) {
        robotRepository
                .findByIdAndTenantId(robotId, tenantId)
                .ifPresent(
                        robot -> {
                            Instant now = Instant.now();
                            robot.setStatus("ONLINE");
                            robot.setEmotionState("IDLE");
                            robot.setLastSeenAt(now);
                            robotRepository.save(robot);
                            recordDeviceEvent(tenantId, robotId, "ROBOT_CONNECTED", Map.of("status", "ONLINE"));
                            eventPublisher.publishEvent(
                                    new TenantRealtimeEvent(
                                            tenantId,
                                            "ROBOT_EMOTION_CHANGED",
                                            Map.of("robotId", robotId.toString(), "status", "ONLINE", "state", "IDLE")));
                        });
    }

    @Transactional
    public void recordHeartbeat(UUID tenantId, UUID robotId, String state) {
        robotRepository
                .findByIdAndTenantId(robotId, tenantId)
                .ifPresent(
                        robot -> {
                            robot.setStatus("ONLINE");
                            if (state != null && !state.isBlank() && !state.equals(robot.getEmotionState())) {
                                robot.setEmotionState(state);
                                eventPublisher.publishEvent(
                                        new TenantRealtimeEvent(
                                                tenantId,
                                                "ROBOT_EMOTION_CHANGED",
                                                Map.of("robotId", robotId.toString(), "status", "ONLINE", "state", state)));
                            }
                            robot.setLastSeenAt(Instant.now());
                            robotRepository.save(robot);
                        });
    }

    @Transactional
    public void markOffline(UUID tenantId, UUID robotId) {
        robotRepository
                .findByIdAndTenantId(robotId, tenantId)
                .ifPresent(
                        robot -> {
                            robot.setStatus("OFFLINE");
                            robot.setLastSeenAt(Instant.now());
                            robotRepository.save(robot);
                            recordDeviceEvent(tenantId, robotId, "ROBOT_DISCONNECTED", Map.of("status", "OFFLINE"));
                            eventPublisher.publishEvent(
                                    new TenantRealtimeEvent(
                                            tenantId,
                                            "ROBOT_EMOTION_CHANGED",
                                            Map.of("robotId", robotId.toString(), "status", "OFFLINE")));
                        });
    }

    @Transactional
    public void recordAck(UUID tenantId, UUID robotId, String commandId, String status) {
        recordDeviceEvent(
                tenantId,
                robotId,
                "ROBOT_COMMAND_ACK",
                Map.of("commandId", commandId, "status", status));
    }

    /** Reset any leftover ONLINE rows from a prior backend run where no live WS session exists. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void resetStaleOnlineRobotsOnStartup() {
        RobotCommandPushGateway gateway = commandPushGateway.getIfAvailable();
        for (Robot robot : robotRepository.findAllByStatus("ONLINE")) {
            if (gateway != null && gateway.hasActiveSession(robot.getId())) {
                continue;
            }
            robot.setStatus("OFFLINE");
            robotRepository.save(robot);
            recordDeviceEvent(
                    robot.getTenantId(),
                    robot.getId(),
                    "ROBOT_DISCONNECTED",
                    Map.of("status", "OFFLINE", "reason", "server_startup_cleanup"));
        }
    }

    /** Periodically mark robots OFFLINE if heartbeats stop arriving (e.g. Wi-Fi or power drop). */
    @Scheduled(fixedDelayString = "${nova.robot.stale-check-interval-ms:30000}")
    @Transactional
    public void evictStaleOnlineRobots() {
        Instant cutoff = Instant.now().minus(HEARTBEAT_STALE_TIMEOUT);
        RobotCommandPushGateway gateway = commandPushGateway.getIfAvailable();
        for (Robot robot : robotRepository.findAllByStatus("ONLINE")) {
            Instant seen = robot.getLastSeenAt();
            if (seen != null && !seen.isBefore(cutoff)) {
                continue;
            }
            robot.setStatus("OFFLINE");
            robotRepository.save(robot);
            if (gateway != null) {
                gateway.closeSession(robot.getId(), "Heartbeat timeout");
            }
            recordDeviceEvent(
                    robot.getTenantId(),
                    robot.getId(),
                    "ROBOT_DISCONNECTED",
                    Map.of("status", "OFFLINE", "reason", "heartbeat_timeout"));
            eventPublisher.publishEvent(
                    new TenantRealtimeEvent(
                            robot.getTenantId(),
                            "ROBOT_EMOTION_CHANGED",
                            Map.of("robotId", robot.getId().toString(), "status", "OFFLINE")));
        }
    }

    private Robot requireOwnedRobot(UUID tenantId, UUID robotId) {
        return robotRepository
                .findByIdAndTenantId(robotId, tenantId)
                .orElseThrow(
                        () ->
                                new ApiException(
                                        HttpStatus.NOT_FOUND,
                                        "ROBOT_NOT_FOUND",
                                        "Robot Not Found",
                                        "not-found",
                                        "Robot not found for the authenticated tenant."));
    }

    private void recordDeviceEvent(
            UUID tenantId, UUID deviceId, String eventType, Map<String, Object> payloadMap) {
        String json = "{}";
        try {
            json = objectMapper.writeValueAsString(payloadMap);
        } catch (Exception ignored) {
            json = "{}";
        }
        eventRepository.save(
                new DeviceEvent(UUID.randomUUID(), tenantId, deviceId, eventType, json, Instant.now()));
    }

    private RobotDto toDto(Robot robot) {
        DeviceSettings settings =
                settingsRepository
                        .findById(robot.getId())
                        .orElse(new DeviceSettings(robot.getId(), 65, 80, Instant.now()));
        return toDto(robot, settings);
    }

    private RobotDto toDto(Robot robot, DeviceSettings settings) {
        String effectiveStatus = robot.getStatus();
        if ("ONLINE".equals(effectiveStatus)) {
            Instant seen = robot.getLastSeenAt();
            if (seen == null || seen.isBefore(Instant.now().minus(HEARTBEAT_STALE_TIMEOUT))) {
                effectiveStatus = "OFFLINE";
            }
        }
        return new RobotDto(
                robot.getId(),
                robot.getName(),
                robot.getHardwareUid(),
                robot.getFirmwareVersion(),
                effectiveStatus,
                robot.getEmotionState(),
                settings.getVolume(),
                settings.getBrightness(),
                robot.getLastSeenAt());
    }

    public record RobotAuthContext(UUID robotId, UUID tenantId) {}

    public record PairingTokenResponse(String pairingCode, Instant expiresAt) {}

    public record RobotProvisionResponse(
            UUID robotId, UUID tenantId, String deviceToken, String mqttBrokerHost, int mqttTlsPort) {}

    public record RobotDto(
            UUID id,
            String name,
            String hardwareUid,
            String firmwareVersion,
            String status,
            String emotionState,
            int volume,
            int brightness,
            Instant lastSeenAt) {}

    public record DeviceEventDto(UUID id, String eventType, String payload, Instant createdAt) {}
}
