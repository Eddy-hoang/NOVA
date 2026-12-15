package com.nova.iot;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.common.TenantRealtimeEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Manages IoT devices, idempotent MQTT command dispatch (QoS 1, non-retained),
 * strict ownership enforcement, ACK correlation, telemetry ingestion, and LWT offline handling.
 */
@Service
public class IotDeviceService {

    private static final int DEFAULT_COMMAND_TTL_SECONDS = 15;
    static final Duration HEARTBEAT_STALE_TIMEOUT = Duration.ofSeconds(90);

    private final IotDeviceRepository deviceRepository;
    private final DeviceCommandRepository commandRepository;
    private final TelemetryRepository telemetryRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Optional<MqttCommandPublisher> mqttPublisher;
    private final TransactionTemplate transactionTemplate;

    public IotDeviceService(
            IotDeviceRepository deviceRepository,
            DeviceCommandRepository commandRepository,
            TelemetryRepository telemetryRepository,
            AuditService auditService,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Optional<MqttCommandPublisher> mqttPublisher,
            PlatformTransactionManager transactionManager) {
        this.deviceRepository = deviceRepository;
        this.commandRepository = commandRepository;
        this.telemetryRepository = telemetryRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.mqttPublisher = mqttPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public IotDevicePageResponse listDevices(UUID tenantId, Pageable pageable) {
        Page<IotDevice> page = deviceRepository.findAllByTenantId(tenantId, pageable);
        List<IotDeviceDto> items = page.getContent().stream().map(this::toDto).toList();
        return new IotDevicePageResponse(
                items, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional
    public IotDeviceDto registerDevice(
            UUID tenantId, UUID userId, String deviceCode, String name, String deviceType, String roomName) {
        String code = deviceCode.trim();
        if (deviceRepository.existsByTenantIdAndDeviceCode(tenantId, code)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "IOT_DEVICE_CODE_EXISTS",
                    "Device Code Already Exists",
                    "conflict",
                    "A device with this deviceCode already exists in your workspace.");
        }
        IotDevice device =
                deviceRepository.save(
                        new IotDevice(
                                UUID.randomUUID(),
                                tenantId,
                                code,
                                name.trim(),
                                deviceType,
                                roomName != null ? roomName.trim() : null,
                                Instant.now()));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "IOT_DEVICE_REGISTERED",
                "IOT_DEVICE",
                device.getId(),
                "SUCCESS",
                Map.of("deviceCode", code, "deviceType", deviceType));
        return toDto(device);
    }

    @Transactional(readOnly = true)
    public IotDeviceDto getDevice(UUID tenantId, UUID deviceId) {
        IotDevice device = requireOwnedDevice(tenantId, null, deviceId, "IOT_DEVICE_READ");
        return toDto(device);
    }

    @Transactional
    public IotDeviceDto updateDevice(
            UUID tenantId, UUID userId, UUID deviceId, String name, String roomName) {
        IotDevice device = requireOwnedDevice(tenantId, userId, deviceId, "IOT_DEVICE_UPDATE");
        if (name != null && !name.isBlank()) {
            device.setName(name.trim());
        }
        if (roomName != null) {
            device.setRoomName(roomName.isBlank() ? null : roomName.trim());
        }
        IotDevice saved = deviceRepository.save(device);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "IOT_DEVICE_UPDATED",
                "IOT_DEVICE",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "name", saved.getName(),
                        "roomName", saved.getRoomName() != null ? saved.getRoomName() : ""));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "DEVICE_STATE_UPDATED",
                        Map.of(
                                "deviceId", saved.getId().toString(),
                                "name", saved.getName())));
        return toDto(saved);
    }

    @Transactional
    public void deleteDevice(UUID tenantId, UUID userId, UUID deviceId) {
        IotDevice device = requireOwnedDevice(tenantId, userId, deviceId, "IOT_DEVICE_DELETE");
        String code = device.getDeviceCode();
        deviceRepository.delete(device);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "IOT_DEVICE_DELETED",
                "IOT_DEVICE",
                deviceId,
                "SUCCESS",
                Map.of("deviceCode", code));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "DEVICE_DELETED",
                        Map.of("deviceId", deviceId.toString(), "deviceCode", code)));
    }

    @Transactional(readOnly = true)
    public List<DeviceCommandHistoryItem> listDeviceCommands(
            UUID tenantId, UUID userId, UUID deviceId) {
        requireOwnedDevice(tenantId, userId, deviceId, "IOT_COMMAND_HISTORY");
        return commandRepository
                .findTop20ByTenantIdAndDeviceIdOrderByCreatedAtDesc(tenantId, deviceId)
                .stream()
                .map(
                        cmd -> {
                            Map<String, Object> params = Map.of();
                            try {
                                params =
                                        objectMapper.readValue(cmd.getParameters(), Map.class);
                            } catch (Exception ignored) {
                            }
                            return new DeviceCommandHistoryItem(
                                    cmd.getId(),
                                    cmd.getDeviceId(),
                                    cmd.getAction(),
                                    params,
                                    cmd.getStatus(),
                                    cmd.getCreatedAt(),
                                    cmd.getAcknowledgedAt());
                        })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TelemetryPoint> getTelemetry(UUID tenantId, UUID userId, UUID deviceId) {
        requireOwnedDevice(tenantId, userId, deviceId, "IOT_TELEMETRY_READ");
        return telemetryRepository.findTop20ByTenantIdAndDeviceIdOrderByRecordedAtDesc(tenantId, deviceId)
                .stream()
                .map(point -> new TelemetryPoint(point.getRecordedAt(), point.getRssiDbm(),
                        objectMapper.readTree(point.getMetrics())))
                .toList();
    }

    public record TelemetryPoint(Instant recordedAt, Integer rssiDbm, JsonNode metrics) {}

    public DeviceCommandResponse sendCommand(
            UUID tenantId,
            UUID userId,
            UUID deviceId,
            UUID idempotencyKey,
            String action,
            Map<String, Object> parameters) {
        MqttCommandPublisher publisher =
                mqttPublisher.orElseThrow(
                        () ->
                                new ApiException(
                                        HttpStatus.SERVICE_UNAVAILABLE,
                                        "MQTT_UNAVAILABLE",
                                        "MQTT Broker Unavailable",
                                        "service-unavailable",
                                        "MQTT integration is disabled or broker is unreachable."));

        record PendingDispatch(DeviceCommandResponse response, String mqttPayload, boolean shouldPublish) {}

        PendingDispatch dispatch =
                transactionTemplate.execute(
                        status -> {
                            IotDevice device =
                                    requireOwnedDevice(tenantId, userId, deviceId, "IOT_COMMAND_SEND");

                            Optional<DeviceCommand> existingOpt =
                                    commandRepository.findByIdempotencyKey(idempotencyKey);
                            if (existingOpt.isPresent()) {
                                DeviceCommand existing = existingOpt.get();
                                if (!existing.getTenantId().equals(tenantId)
                                        || !existing.getDeviceId().equals(deviceId)) {
                                    throw new ApiException(
                                            HttpStatus.CONFLICT,
                                            "IDEMPOTENCY_KEY_CONFLICT",
                                            "Idempotency Key Conflict",
                                            "conflict",
                                            "This X-Idempotency-Key belongs to a different device or tenant.");
                                }
                                return new PendingDispatch(toCommandResponse(existing), null, false);
                            }

                            Instant now = Instant.now();
                            Instant expiresAt = now.plusSeconds(DEFAULT_COMMAND_TTL_SECONDS);
                            UUID commandId = UUID.randomUUID();
                            Map<String, Object> safeParams =
                                    parameters != null ? parameters : Map.of();
                            String paramsJson = toJson(safeParams);

                            DeviceCommand cmd =
                                    commandRepository.save(
                                            new DeviceCommand(
                                                    commandId,
                                                    tenantId,
                                                    device.getId(),
                                                    idempotencyKey,
                                                    action,
                                                    paramsJson,
                                                    expiresAt,
                                                    now));

                            String mqttPayload =
                                    toJson(
                                            Map.of(
                                                    "version", "1.0",
                                                    "commandId", commandId.toString(),
                                                    "deviceId", device.getId().toString(),
                                                    "action", action,
                                                    "parameters", safeParams,
                                                    "issuedAt", now.toString(),
                                                    "ttlSeconds", DEFAULT_COMMAND_TTL_SECONDS));

                            auditService.record(
                                    tenantId,
                                    userId,
                                    "USER",
                                    "IOT_COMMAND_DISPATCHED",
                                    "IOT_DEVICE",
                                    device.getId(),
                                    "SUCCESS",
                                    Map.of("commandId", commandId.toString(), "action", action));

                            return new PendingDispatch(toCommandResponse(cmd), mqttPayload, true);
                        });

        // Publish AFTER PostgreSQL transaction commits so fast MQTT ACKs always see DeviceCommand
        if (dispatch != null && dispatch.shouldPublish()) {
            publisher.publishDeviceCommand(tenantId, deviceId, dispatch.mqttPayload());
        }
        return dispatch.response();
    }

    @Transactional
    public DeviceCommandResponse getCommandStatus(UUID tenantId, UUID deviceId, UUID commandId) {
        requireOwnedDevice(tenantId, null, deviceId, "IOT_COMMAND_READ");
        DeviceCommand cmd =
                commandRepository
                        .findByIdAndTenantIdAndDeviceId(commandId, tenantId, deviceId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "COMMAND_NOT_FOUND",
                                                "Command Not Found",
                                                "not-found",
                                                "Device command was not found."));
        if ("PENDING_ACK".equals(cmd.getStatus()) && Instant.now().isAfter(cmd.getExpiresAt())) {
            cmd.markTimeout();
            commandRepository.save(cmd);
        }
        return toCommandResponse(cmd);
    }

    @Transactional
    public boolean handleMqttAck(UUID topicTenantId, UUID topicDeviceId, String payloadJson) {
        try {
            JsonNode node = objectMapper.readTree(payloadJson);
            if (!node.hasNonNull("commandId")
                    || !node.hasNonNull("deviceId")
                    || !node.hasNonNull("status")) {
                return false;
            }
            UUID commandId = UUID.fromString(node.get("commandId").asText());
            UUID payloadDeviceId = UUID.fromString(node.get("deviceId").asText());
            if (!topicDeviceId.equals(payloadDeviceId)) {
                return false;
            }

            Optional<IotDevice> devOpt = deviceRepository.findByIdAndTenantId(topicDeviceId, topicTenantId);
            if (devOpt.isEmpty()) {
                return false;
            }
            Optional<DeviceCommand> cmdOpt =
                    commandRepository.findByIdAndTenantIdAndDeviceId(
                            commandId, topicTenantId, topicDeviceId);
            if (cmdOpt.isEmpty()) {
                return false;
            }

            DeviceCommand cmd = cmdOpt.get();
            if (!"PENDING_ACK".equals(cmd.getStatus())) {
                return false;
            }

            Instant now = Instant.now();
            if (now.isAfter(cmd.getExpiresAt())) {
                cmd.markTimeout();
                commandRepository.save(cmd);
                return false;
            }

            String ackStatus = node.get("status").asText();
            String nextCmdStatus = "SUCCESS".equals(ackStatus) ? "ACKNOWLEDGED" : "FAILED";
            cmd.markAcknowledged(nextCmdStatus, now);
            commandRepository.save(cmd);

            IotDevice device = devOpt.get();
            device.setConnectivityStatus("ONLINE");
            device.setLastSeenAt(now);
            if (node.has("resultingState") && node.get("resultingState").isObject()) {
                device.setCurrentState(objectMapper.writeValueAsString(node.get("resultingState")));
            }
            deviceRepository.save(device);

            auditService.record(
                    topicTenantId,
                    null,
                    "IOT_DEVICE",
                    "IOT_COMMAND_ACK",
                    "IOT_DEVICE",
                    topicDeviceId,
                    nextCmdStatus,
                    Map.of("commandId", commandId.toString(), "ackStatus", ackStatus));

            eventPublisher.publishEvent(
                    new TenantRealtimeEvent(
                            topicTenantId,
                            "DEVICE_STATE_UPDATED",
                            Map.of(
                                    "deviceId", topicDeviceId.toString(),
                                    "connectivityStatus", "ONLINE",
                                    "commandId", commandId.toString(),
                                    "commandStatus", nextCmdStatus)));
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    @Transactional
    public void handleMqttState(UUID topicTenantId, UUID topicDeviceId, String payloadJson) {
        deviceRepository
                .findByIdAndTenantId(topicDeviceId, topicTenantId)
                .ifPresent(
                        device -> {
                            device.setConnectivityStatus("ONLINE");
                            device.setLastSeenAt(Instant.now());
                            device.setCurrentState(payloadJson);
                            deviceRepository.save(device);
                        });
    }

    @Transactional
    public void handleMqttTelemetry(UUID topicTenantId, UUID topicDeviceId, String payloadJson) {
        deviceRepository
                .findByIdAndTenantId(topicDeviceId, topicTenantId)
                .ifPresent(
                        device -> {
                            try {
                                JsonNode node = objectMapper.readTree(payloadJson);
                                if (!node.has("metrics") || !node.get("metrics").isObject()) {
                                    return;
                                }
                                Integer rssi =
                                        node.hasNonNull("rssiDbm") ? node.get("rssiDbm").asInt() : null;
                                Instant recordedAt =
                                        node.hasNonNull("recordedAt")
                                                ? Instant.parse(node.get("recordedAt").asText())
                                                : Instant.now();
                                String metricsJson =
                                        objectMapper.writeValueAsString(node.get("metrics"));
                                telemetryRepository.save(
                                        new TelemetryRecord(
                                                UUID.randomUUID(),
                                                topicTenantId,
                                                topicDeviceId,
                                                rssi,
                                                metricsJson,
                                                recordedAt));
                                device.setConnectivityStatus("ONLINE");
                                device.setLastSeenAt(Instant.now());
                                deviceRepository.save(device);
                            } catch (Exception ignored) {
                            }
                        });
    }

    @Transactional
    public void handleMqttLwt(UUID topicTenantId, UUID topicDeviceId) {
        deviceRepository
                .findByIdAndTenantId(topicDeviceId, topicTenantId)
                .ifPresent(
                        device -> {
                            device.setConnectivityStatus("OFFLINE");
                            device.setLastSeenAt(Instant.now());
                            deviceRepository.save(device);
                            eventPublisher.publishEvent(
                                    new TenantRealtimeEvent(
                                            topicTenantId,
                                            "DEVICE_STATE_UPDATED",
                                            Map.of(
                                                    "deviceId", topicDeviceId.toString(),
                                                    "connectivityStatus", "OFFLINE")));
                        });
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void resetStaleOnlineDevicesOnStartup() {
        evictStaleOnlineDevices();
    }

    @Scheduled(fixedDelayString = "${nova.iot.stale-check-interval-ms:30000}")
    @Transactional
    public void evictStaleOnlineDevices() {
        Instant cutoff = Instant.now().minus(HEARTBEAT_STALE_TIMEOUT);
        for (IotDevice device : deviceRepository.findAllByConnectivityStatus("ONLINE")) {
            Instant seen = device.getLastSeenAt();
            if (seen == null || seen.isBefore(cutoff)) {
                device.setConnectivityStatus("OFFLINE");
                deviceRepository.save(device);
                eventPublisher.publishEvent(
                        new TenantRealtimeEvent(
                                device.getTenantId(),
                                "DEVICE_STATE_UPDATED",
                                Map.of(
                                        "deviceId", device.getId().toString(),
                                        "connectivityStatus", "OFFLINE")));
            }
        }
    }

    private IotDevice requireOwnedDevice(
            UUID tenantId, UUID actorUserId, UUID deviceId, String action) {
        Optional<IotDevice> owned = deviceRepository.findByIdAndTenantId(deviceId, tenantId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (deviceRepository.existsById(deviceId)) {
            auditService.recordIsolated(
                    tenantId,
                    actorUserId,
                    "USER",
                    action,
                    "IOT_DEVICE",
                    deviceId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "IOT_FORBIDDEN",
                    "Forbidden Device Access",
                    "device-ownership-denied",
                    "You do not have permission to access or control this device.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "IOT_DEVICE_NOT_FOUND",
                "Device Not Found",
                "not-found",
                "IoT device was not found.");
    }

    private IotDeviceDto toDto(IotDevice device) {
        Map<String, Object> stateMap = Map.of();
        try {
            stateMap = objectMapper.readValue(device.getCurrentState(), Map.class);
        } catch (Exception ignored) {
        }
        String effectiveStatus = device.getConnectivityStatus();
        if ("ONLINE".equals(effectiveStatus)) {
            Instant seen = device.getLastSeenAt();
            if (seen == null || seen.isBefore(Instant.now().minus(HEARTBEAT_STALE_TIMEOUT))) {
                effectiveStatus = "OFFLINE";
            }
        }
        return new IotDeviceDto(
                device.getId(),
                device.getDeviceCode(),
                device.getName(),
                device.getDeviceType(),
                device.getRoomName(),
                effectiveStatus,
                stateMap,
                device.getLastSeenAt());
    }

    private static DeviceCommandResponse toCommandResponse(DeviceCommand cmd) {
        return new DeviceCommandResponse(
                cmd.getId(), cmd.getDeviceId(), cmd.getStatus(), cmd.getCreatedAt());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    public record IotDeviceDto(
            UUID id,
            String deviceCode,
            String name,
            String deviceType,
            String roomName,
            String connectivityStatus,
            Map<String, Object> currentState,
            Instant lastSeenAt) {}

    public record IotDevicePageResponse(
            List<IotDeviceDto> items, int page, int size, long totalElements, int totalPages) {}

    public record DeviceCommandResponse(
            UUID commandId, UUID deviceId, String status, Instant dispatchedAt) {}

    public record DeviceCommandHistoryItem(
            UUID commandId,
            UUID deviceId,
            String action,
            Map<String, Object> parameters,
            String status,
            Instant dispatchedAt,
            Instant acknowledgedAt) {}
}
