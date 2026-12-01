package com.nova.robot;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.common.TenantRealtimeEvent;
import com.nova.security.JwtService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Manages robot pairing, lifecycle, settings, and device credential verification. */
@Service
public class RobotService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RobotRepository robotRepository;
    private final DeviceCredentialRepository credentialRepository;
    private final DeviceSettingsRepository settingsRepository;
    private final DevicePairingSessionRepository pairingRepository;
    private final DeviceEventRepository eventRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Optional<RobotCommandPushGateway> pushGateway;
    private final String mqttBrokerHost;
    private final int mqttTlsPort;

    public RobotService(
            RobotRepository robotRepository,
            DeviceCredentialRepository credentialRepository,
            DeviceSettingsRepository settingsRepository,
            DevicePairingSessionRepository pairingRepository,
            DeviceEventRepository eventRepository,
            AuditService auditService,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Optional<RobotCommandPushGateway> pushGateway,
            @Value("${MQTT_BROKER_HOST:localhost}") String mqttBrokerHost,
            @Value("${MQTT_TLS_PORT:8883}") int mqttTlsPort) {
        this.robotRepository = robotRepository;
        this.credentialRepository = credentialRepository;
        this.settingsRepository = settingsRepository;
        this.pairingRepository = pairingRepository;
        this.eventRepository = eventRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.pushGateway = pushGateway;
        this.mqttBrokerHost = mqttBrokerHost;
        this.mqttTlsPort = mqttTlsPort;
    }

    @Transactional
    public PairingTokenResponse createPairingToken(UUID tenantId, UUID userId) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(600);
        String code = generatePairingCode();
        DevicePairingSession session =
                new DevicePairingSession(UUID.randomUUID(), tenantId, userId, code, expiresAt, now);
        pairingRepository.save(session);
        auditService.record(
                tenantId, userId, "USER", "ROBOT_PAIRING_CREATED", "PAIRING_SESSION", session.getId(), "SUCCESS", Map.of());
        return new PairingTokenResponse(code, expiresAt);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public RobotProvisionResponse provisionRobot(
            String hardwareUid, String pairingCode, String firmwareVersion, String name) {
        DevicePairingSession session =
                pairingRepository
                        .findByPairingCode(pairingCode.trim().toUpperCase())
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.UNAUTHORIZED,
                                                "PAIRING_INVALID",
                                                "Invalid Pairing Code",
                                                "unauthorized",
                                                "Pairing code was not found."));

        Instant now = Instant.now();
        if (session.getConsumedAt() != null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PAIRING_CONSUMED",
                    "Pairing Code Already Used",
                    "pairing-consumed",
                    "Pairing code has already been consumed.");
        }
        if (session.getAttempts() >= session.getMaxAttempts()) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "PAIRING_MAX_ATTEMPTS",
                    "Pairing Attempts Exceeded",
                    "unauthorized",
                    "Maximum pairing attempts exceeded.");
        }
        if (session.getExpiresAt().isBefore(now)) {
            session.incrementAttempts();
            pairingRepository.save(session);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PAIRING_EXPIRED",
                    "Pairing Code Expired",
                    "pairing-expired",
                    "Pairing code has expired.");
        }

        if (robotRepository.findByHardwareUid(hardwareUid.trim()).isPresent()) {
            session.incrementAttempts();
            pairingRepository.save(session);
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ROBOT_UID_EXISTS",
                    "Hardware UID Already Registered",
                    "conflict",
                    "A robot with this hardwareUid is already provisioned.");
        }

        session.markConsumed(now);
        pairingRepository.save(session);

        UUID robotId = UUID.randomUUID();
        String finalName = (name != null && !name.isBlank()) ? name.trim() : "NOVA Robot";
        Robot robot =
                robotRepository.save(
                        new Robot(
                                robotId,
                                session.getTenantId(),
                                hardwareUid.trim(),
                                finalName,
                                firmwareVersion.trim(),
                                now));
        settingsRepository.save(new DeviceSettings(robotId, 65, 80, now));

        String rawToken = JwtService.generateOpaqueToken(36);
        String tokenHash = JwtService.sha256Hex(rawToken);
        credentialRepository.save(
                new DeviceCredential(
                        UUID.randomUUID(), session.getTenantId(), "ROBOT", robotId, tokenHash, now));

        recordDeviceEvent(session.getTenantId(), robotId, "ROBOT_PROVISIONED", Map.of("firmwareVersion", firmwareVersion));
        auditService.record(
                session.getTenantId(),
                null,
                "ROBOT",
                "ROBOT_PROVISIONED",
                "ROBOT",
                robotId,
                "SUCCESS",
                Map.of("hardwareUid", hardwareUid));

        return new RobotProvisionResponse(
                robot.getId(), robot.getTenantId(), rawToken, mqttBrokerHost, mqttTlsPort);
    }

    @Transactional(readOnly = true)
    public List<RobotResponse> listRobots(UUID tenantId) {
        return robotRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public RobotResponse getRobot(UUID tenantId, UUID robotId) {
        Robot robot = findOwnedRobot(tenantId, robotId);
        return toResponse(robot);
    }

    @Transactional
    public RobotResponse updateSettings(
            UUID tenantId, UUID userId, UUID robotId, Integer volume, Integer brightness) {
        Robot robot = findOwnedRobot(tenantId, robotId);
        Instant now = Instant.now();
        DeviceSettings settings =
                settingsRepository
                        .findById(robotId)
                        .orElseGet(() -> new DeviceSettings(robotId, 65, 80, now));
        settings.update(volume, brightness, now);
        settingsRepository.save(settings);

        if (volume != null) {
            pushGateway.ifPresent(
                    gw -> gw.sendCommand(robotId, UUID.randomUUID(), "SET_VOLUME", Map.of("volume", volume)));
        }
        if (brightness != null) {
            pushGateway.ifPresent(
                    gw ->
                            gw.sendCommand(
                                    robotId,
                                    UUID.randomUUID(),
                                    "SET_BRIGHTNESS",
                                    Map.of("brightness", brightness)));
        }

        recordDeviceEvent(
                tenantId,
                robotId,
                "ROBOT_SETTINGS_UPDATED",
                Map.of("volume", settings.getVolume(), "brightness", settings.getBrightness()));
        auditService.record(
                tenantId, userId, "USER", "ROBOT_SETTINGS_UPDATED", "ROBOT", robotId, "SUCCESS", Map.of());
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "ROBOT_EMOTION_CHANGED",
                        Map.of(
                                "robotId", robotId.toString(),
                                "volume", settings.getVolume(),
                                "brightness", settings.getBrightness())));
        return toResponse(robot);
    }

    @Transactional(readOnly = true)
    public List<DeviceEventResponse> getEvents(UUID tenantId, UUID robotId) {
        findOwnedRobot(tenantId, robotId);
        return eventRepository.findTop50ByTenantIdAndDeviceIdOrderByCreatedAtDesc(tenantId, robotId).stream()
                .map(e -> new DeviceEventResponse(e.getId(), e.getEventType(), e.getPayload(), e.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Robot> authenticateDeviceToken(String rawToken) {
        String hash = JwtService.sha256Hex(rawToken);
        return credentialRepository
                .findByTokenHashAndRevokedAtIsNull(hash)
                .filter(c -> "ROBOT".equals(c.getDeviceKind()))
                .flatMap(c -> robotRepository.findById(c.getDeviceId()));
    }

    @Transactional
    public void markOnline(UUID robotId) {
        robotRepository
                .findById(robotId)
                .ifPresent(
                        r -> {
                            r.setStatus("ONLINE");
                            r.setEmotionState("IDLE");
                            r.setLastSeenAt(Instant.now());
                            robotRepository.save(r);
                            recordDeviceEvent(r.getTenantId(), robotId, "ROBOT_CONNECTED", Map.of());
                            eventPublisher.publishEvent(
                                    new TenantRealtimeEvent(
                                            r.getTenantId(),
                                            "ROBOT_EMOTION_CHANGED",
                                            Map.of("robotId", robotId.toString(), "status", "ONLINE", "state", "IDLE")));
                        });
    }

    @Transactional
    public void recordHeartbeat(UUID robotId, String state) {
        robotRepository
                .findById(robotId)
                .ifPresent(
                        r -> {
                            r.setStatus("ONLINE");
                            if (state != null && !state.isBlank()) {
                                r.setEmotionState(state);
                            }
                            r.setLastSeenAt(Instant.now());
                            robotRepository.save(r);
                        });
    }

    @Transactional
    public void markOffline(UUID robotId) {
        robotRepository
                .findById(robotId)
                .ifPresent(
                        r -> {
                            r.setStatus("OFFLINE");
                            r.setEmotionState("OFFLINE");
                            r.setLastSeenAt(Instant.now());
                            robotRepository.save(r);
                            recordDeviceEvent(r.getTenantId(), robotId, "ROBOT_DISCONNECTED", Map.of());
                            eventPublisher.publishEvent(
                                    new TenantRealtimeEvent(
                                            r.getTenantId(),
                                            "ROBOT_EMOTION_CHANGED",
                                            Map.of("robotId", robotId.toString(), "status", "OFFLINE")));
                        });
    }

    @Transactional
    public void recordAck(UUID robotId, String commandId, String status) {
        robotRepository
                .findById(robotId)
                .ifPresent(
                        r -> {
                            recordDeviceEvent(
                                    r.getTenantId(),
                                    robotId,
                                    "ROBOT_COMMAND_ACK",
                                    Map.of("commandId", commandId, "status", status));
                        });
    }

    private Robot findOwnedRobot(UUID tenantId, UUID robotId) {
        return robotRepository
                .findByIdAndTenantId(robotId, tenantId)
                .orElseThrow(
                        () ->
                                new ApiException(
                                        HttpStatus.NOT_FOUND,
                                        "ROBOT_NOT_FOUND",
                                        "Robot Not Found",
                                        "not-found",
                                        "Robot not found in your workspace."));
    }

    private RobotResponse toResponse(Robot r) {
        DeviceSettings s = settingsRepository.findById(r.getId()).orElse(null);
        int vol = s != null ? s.getVolume() : 65;
        int bri = s != null ? s.getBrightness() : 80;
        return new RobotResponse(
                r.getId(),
                r.getName(),
                r.getHardwareUid(),
                r.getFirmwareVersion(),
                r.getStatus(),
                r.getEmotionState(),
                vol,
                bri,
                r.getLastSeenAt());
    }

    private void recordDeviceEvent(
            UUID tenantId, UUID deviceId, String type, Map<String, Object> payloadMap) {
        String json = "{}";
        try {
            json = objectMapper.writeValueAsString(payloadMap);
        } catch (Exception ignored) {
        }
        eventRepository.save(
                new DeviceEvent(UUID.randomUUID(), tenantId, deviceId, type, json, Instant.now()));
    }

    private static String generatePairingCode() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    public record PairingTokenResponse(String pairingCode, Instant expiresAt) {}

    public record RobotProvisionResponse(
            UUID robotId,
            UUID tenantId,
            String deviceToken,
            String mqttBrokerHost,
            int mqttTlsPort) {}

    public record RobotResponse(
            UUID id,
            String name,
            String hardwareUid,
            String firmwareVersion,
            String status,
            String emotionState,
            int volume,
            int brightness,
            Instant lastSeenAt) {}

    public record DeviceEventResponse(UUID id, String eventType, String payload, Instant createdAt) {}
}
