package com.nova.automation;

import com.nova.audit.AuditService;
import com.nova.automation.SmartHubDtos.AutomationRuleDto;
import com.nova.automation.SmartHubDtos.AutomationRuleListResponse;
import com.nova.automation.SmartHubDtos.AutomationRunDto;
import com.nova.automation.SmartHubDtos.AutomationRunListResponse;
import com.nova.automation.SmartHubDtos.CreateAutomationRuleRequest;
import com.nova.automation.SmartHubDtos.RoomDto;
import com.nova.automation.SmartHubDtos.RoomListResponse;
import com.nova.automation.SmartHubDtos.SceneActionItem;
import com.nova.automation.SmartHubDtos.SceneActionResult;
import com.nova.automation.SmartHubDtos.SceneDto;
import com.nova.automation.SmartHubDtos.SceneExecutionResponse;
import com.nova.automation.SmartHubDtos.SceneListResponse;
import com.nova.automation.SmartHubDtos.UpdateAutomationRuleRequest;
import com.nova.automation.SmartHubDtos.UpsertSceneRequest;
import com.nova.common.ApiException;
import com.nova.common.TenantRealtimeEvent;
import com.nova.iot.IotDeviceService;
import com.nova.iot.IotDeviceService.DeviceCommandResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Manages Smart Hub rooms, multi-device scenes (with partial-failure reporting),
 * and tenant-isolated automation rules with cooldown + max-depth/cycle anti-loop guards.
 */
@Service
public class SmartHubService {

    static final int MAX_AUTOMATION_DEPTH = 3;
    private static final int DEFAULT_COOLDOWN_SECONDS = 30;
    private static final Set<String> ALLOWED_IOT_ACTIONS =
            Set.of("TURN_ON", "TURN_OFF", "SET_BRIGHTNESS", "SET_SPEED", "SYNC_STATE");
    private static final Set<String> ALLOWED_AUTOMATION_ACTION_TYPES =
            Set.of("EXECUTE_SCENE", "IOT_COMMAND", "TRIGGER_AUTOMATION");

    private final RoomRepository roomRepository;
    private final SceneRepository sceneRepository;
    private final AutomationRuleRepository ruleRepository;
    private final AutomationRunRepository runRepository;
    private final IotDeviceService iotDeviceService;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public SmartHubService(
            RoomRepository roomRepository,
            SceneRepository sceneRepository,
            AutomationRuleRepository ruleRepository,
            AutomationRunRepository runRepository,
            IotDeviceService iotDeviceService,
            AuditService auditService,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper) {
        this.roomRepository = roomRepository;
        this.sceneRepository = sceneRepository;
        this.ruleRepository = ruleRepository;
        this.runRepository = runRepository;
        this.iotDeviceService = iotDeviceService;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    // ==================== ROOMS ====================

    @Transactional(readOnly = true)
    public RoomListResponse listRooms(UUID tenantId) {
        List<RoomDto> items =
                roomRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(r -> new RoomDto(r.getId(), r.getName(), r.getCreatedAt()))
                        .toList();
        return new RoomListResponse(items);
    }

    @Transactional
    public RoomDto createRoom(UUID tenantId, UUID userId, String rawName) {
        String name = rawName.trim();
        if (roomRepository.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ROOM_ALREADY_EXISTS",
                    "Room Already Exists",
                    "conflict",
                    "A room with this name already exists in your workspace.");
        }
        Room saved = roomRepository.save(new Room(UUID.randomUUID(), tenantId, name, Instant.now()));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "ROOM_CREATED",
                "ROOM",
                saved.getId(),
                "SUCCESS",
                Map.of("name", name));
        return new RoomDto(saved.getId(), saved.getName(), saved.getCreatedAt());
    }

    @Transactional
    public void deleteRoom(UUID tenantId, UUID userId, UUID roomId) {
        Room room = requireOwnedRoom(tenantId, userId, roomId, "ROOM_DELETE");
        roomRepository.delete(room);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "ROOM_DELETED",
                "ROOM",
                roomId,
                "SUCCESS",
                Map.of("name", room.getName()));
    }

    // ==================== SCENES ====================

    @Transactional(readOnly = true)
    public SceneListResponse listScenes(UUID tenantId) {
        List<SceneDto> items =
                sceneRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId).stream()
                        .map(this::toSceneDto)
                        .toList();
        return new SceneListResponse(items);
    }

    @Transactional(readOnly = true)
    public SceneDto getScene(UUID tenantId, UUID userId, UUID sceneId) {
        return toSceneDto(requireOwnedScene(tenantId, userId, sceneId, "SCENE_READ"));
    }

    @Transactional
    public SceneDto createScene(UUID tenantId, UUID userId, UpsertSceneRequest request) {
        validateSceneActions(request.actions());
        Instant now = Instant.now();
        String name = request.name().trim();
        String description =
                request.description() != null ? request.description().trim() : null;
        Scene saved =
                sceneRepository.save(
                        new Scene(
                                UUID.randomUUID(),
                                tenantId,
                                name,
                                description,
                                toJson(request.actions(), "[]"),
                                now));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "SCENE_CREATED",
                "SCENE",
                saved.getId(),
                "SUCCESS",
                Map.of("name", name, "actionCount", request.actions().size()));
        return toSceneDto(saved);
    }

    @Transactional
    public SceneDto updateScene(
            UUID tenantId, UUID userId, UUID sceneId, UpsertSceneRequest request) {
        validateSceneActions(request.actions());
        Scene scene = requireOwnedScene(tenantId, userId, sceneId, "SCENE_UPDATE");
        String name = request.name().trim();
        String description =
                request.description() != null ? request.description().trim() : null;
        scene.update(name, description, toJson(request.actions(), "[]"), Instant.now());
        Scene saved = sceneRepository.save(scene);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "SCENE_UPDATED",
                "SCENE",
                saved.getId(),
                "SUCCESS",
                Map.of("name", name, "actionCount", request.actions().size()));
        return toSceneDto(saved);
    }

    @Transactional
    public void deleteScene(UUID tenantId, UUID userId, UUID sceneId) {
        Scene scene = requireOwnedScene(tenantId, userId, sceneId, "SCENE_DELETE");
        sceneRepository.delete(scene);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "SCENE_DELETED",
                "SCENE",
                sceneId,
                "SUCCESS",
                Map.of("name", scene.getName()));
    }

    public SceneExecutionResponse executeScene(
            UUID tenantId, UUID userId, UUID sceneId, String idempotencyKey) {
        Scene scene = requireOwnedScene(tenantId, userId, sceneId, "SCENE_EXECUTE");
        List<SceneActionItem> actions = parseSceneActions(scene.getActionsJson());
        List<SceneActionResult> results = new ArrayList<>(actions.size());
        int succeeded = 0;
        int failed = 0;

        for (int i = 0; i < actions.size(); i++) {
            SceneActionItem item = actions.get(i);
            UUID actionIdemKey = deriveActionIdempotencyKey(idempotencyKey, sceneId, i);
            try {
                Map<String, Object> params =
                        item.parameters() != null ? item.parameters() : Map.of();
                DeviceCommandResponse dispatched =
                        iotDeviceService.sendCommand(
                                tenantId,
                                userId,
                                item.deviceId(),
                                actionIdemKey,
                                item.action(),
                                params);
                succeeded++;
                results.add(
                        new SceneActionResult(
                                item.deviceId(),
                                item.action(),
                                "DISPATCHED",
                                dispatched.commandId(),
                                null,
                                "Command dispatched (" + dispatched.status() + ")."));
            } catch (ApiException ex) {
                failed++;
                results.add(
                        new SceneActionResult(
                                item.deviceId(),
                                item.action(),
                                "FAILED",
                                null,
                                ex.getErrorCode(),
                                ex.getMessage()));
            } catch (Exception ex) {
                failed++;
                results.add(
                        new SceneActionResult(
                                item.deviceId(),
                                item.action(),
                                "FAILED",
                                null,
                                "SCENE_ACTION_ERROR",
                                "Failed to dispatch device command."));
            }
        }

        String overallStatus;
        if (failed == 0 && succeeded > 0) {
            overallStatus = "SUCCESS";
        } else if (succeeded > 0) {
            overallStatus = "PARTIAL_FAILURE";
        } else {
            overallStatus = "FAILED";
        }

        String summary =
                String.format(
                        "Executed scene '%s': %d/%d actions dispatched, %d failed.",
                        scene.getName(), succeeded, actions.size(), failed);
        Instant executedAt = Instant.now();

        auditService.recordIsolated(
                tenantId,
                userId,
                "USER",
                "SCENE_EXECUTED",
                "SCENE",
                sceneId,
                overallStatus,
                Map.of(
                        "sceneName", scene.getName(),
                        "totalActions", actions.size(),
                        "succeededCount", succeeded,
                        "failedCount", failed));

        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "SCENE_EXECUTED",
                        Map.of(
                                "sceneId", sceneId.toString(),
                                "sceneName", scene.getName(),
                                "status", overallStatus,
                                "succeededCount", succeeded,
                                "failedCount", failed)));

        return new SceneExecutionResponse(
                sceneId,
                scene.getName(),
                overallStatus,
                actions.size(),
                succeeded,
                failed,
                summary,
                results,
                executedAt);
    }

    // ==================== AUTOMATION RULES ====================

    @Transactional(readOnly = true)
    public AutomationRuleListResponse listAutomations(UUID tenantId) {
        List<AutomationRuleDto> items =
                ruleRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId).stream()
                        .map(this::toRuleDto)
                        .toList();
        return new AutomationRuleListResponse(items);
    }

    @Transactional(readOnly = true)
    public AutomationRuleDto getAutomation(UUID tenantId, UUID userId, UUID ruleId) {
        return toRuleDto(requireOwnedRule(tenantId, userId, ruleId, "AUTOMATION_READ"));
    }

    @Transactional
    public AutomationRuleDto createAutomation(
            UUID tenantId, UUID userId, CreateAutomationRuleRequest request) {
        UUID newRuleId = UUID.randomUUID();
        validateAutomationAction(request.action(), newRuleId);
        Instant now = Instant.now();
        boolean enabled = request.enabled() == null || request.enabled();
        int cooldown =
                request.cooldownSeconds() != null
                        ? request.cooldownSeconds()
                        : DEFAULT_COOLDOWN_SECONDS;

        AutomationRule saved =
                ruleRepository.save(
                        new AutomationRule(
                                newRuleId,
                                tenantId,
                                request.name().trim(),
                                request.triggerType(),
                                toJson(request.triggerConfig(), "{}"),
                                toJson(request.condition(), "{}"),
                                toJson(request.action(), "{}"),
                                enabled,
                                cooldown,
                                now));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "AUTOMATION_CREATED",
                "AUTOMATION_RULE",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "name", saved.getName(),
                        "triggerType", saved.getTriggerType(),
                        "cooldownSeconds", cooldown));
        return toRuleDto(saved);
    }

    @Transactional
    public AutomationRuleDto updateAutomation(
            UUID tenantId, UUID userId, UUID ruleId, UpdateAutomationRuleRequest request) {
        AutomationRule rule = requireOwnedRule(tenantId, userId, ruleId, "AUTOMATION_UPDATE");
        if (request.name() != null && !request.name().isBlank()) {
            rule.setName(request.name().trim());
        }
        if (request.triggerType() != null && !request.triggerType().isBlank()) {
            rule.setTriggerType(request.triggerType());
        }
        if (request.triggerConfig() != null) {
            rule.setTriggerConfigJson(toJson(request.triggerConfig(), "{}"));
        }
        if (request.condition() != null) {
            rule.setConditionJson(toJson(request.condition(), "{}"));
        }
        if (request.action() != null) {
            validateAutomationAction(request.action(), ruleId);
            rule.setActionJson(toJson(request.action(), "{}"));
        }
        if (request.enabled() != null) {
            rule.setEnabled(request.enabled());
        }
        if (request.cooldownSeconds() != null) {
            if (request.cooldownSeconds() < 0 || request.cooldownSeconds() > 86400) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_COOLDOWN",
                        "Invalid Cooldown Seconds",
                        "validation-failed",
                        "cooldownSeconds must be between 0 and 86400.");
            }
            rule.setCooldownSeconds(request.cooldownSeconds());
        }
        rule.setUpdatedAt(Instant.now());
        AutomationRule saved = ruleRepository.save(rule);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "AUTOMATION_UPDATED",
                "AUTOMATION_RULE",
                saved.getId(),
                "SUCCESS",
                Map.of("enabled", saved.isEnabled(), "cooldownSeconds", saved.getCooldownSeconds()));
        return toRuleDto(saved);
    }

    @Transactional
    public void deleteAutomation(UUID tenantId, UUID userId, UUID ruleId) {
        AutomationRule rule = requireOwnedRule(tenantId, userId, ruleId, "AUTOMATION_DELETE");
        ruleRepository.delete(rule);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "AUTOMATION_DELETED",
                "AUTOMATION_RULE",
                ruleId,
                "SUCCESS",
                Map.of("name", rule.getName()));
    }

    public AutomationRunDto runAutomation(
            UUID tenantId, UUID userId, UUID ruleId, String idempotencyKey) {
        return runAutomationInternal(
                tenantId, userId, ruleId, idempotencyKey, new HashSet<>(), 0);
    }

    @Transactional(readOnly = true)
    public AutomationRunListResponse listAutomationRuns(UUID tenantId, UUID userId, UUID ruleId) {
        requireOwnedRule(tenantId, userId, ruleId, "AUTOMATION_RUNS_READ");
        List<AutomationRunDto> items =
                runRepository
                        .findTop50ByTenantIdAndRuleIdOrderByExecutedAtDesc(tenantId, ruleId)
                        .stream()
                        .map(SmartHubService::toRunDto)
                        .toList();
        return new AutomationRunListResponse(items);
    }

    private AutomationRunDto runAutomationInternal(
            UUID tenantId,
            UUID userId,
            UUID ruleId,
            String idempotencyKey,
            Set<UUID> visitedRuleIds,
            int depth) {
        AutomationRule rule = requireOwnedRule(tenantId, userId, ruleId, "AUTOMATION_RUN");
        Instant now = Instant.now();

        // Anti-loop guard 1: cycle & max execution depth
        if (visitedRuleIds.contains(ruleId) || depth >= MAX_AUTOMATION_DEPTH) {
            String reason =
                    visitedRuleIds.contains(ruleId)
                            ? "Blocked circular automation loop on rule " + ruleId + "."
                            : "Blocked automation chain exceeding max depth ("
                                    + MAX_AUTOMATION_DEPTH
                                    + ").";
            return recordAutomationRun(tenantId, userId, ruleId, "BLOCKED_LOOP", reason, now);
        }

        // Guard 2: disabled rule check
        if (!rule.isEnabled()) {
            return recordAutomationRun(
                    tenantId,
                    userId,
                    ruleId,
                    "SKIPPED_DISABLED",
                    "Automation rule '" + rule.getName() + "' is disabled.",
                    now);
        }

        // Anti-loop guard 3: per-rule cooldown window
        if (rule.getCooldownSeconds() > 0 && rule.getLastTriggeredAt() != null) {
            Instant cooldownUntil = rule.getLastTriggeredAt().plusSeconds(rule.getCooldownSeconds());
            if (now.isBefore(cooldownUntil)) {
                long remaining = Math.max(1L, Duration.between(now, cooldownUntil).toSeconds());
                return recordAutomationRun(
                        tenantId,
                        userId,
                        ruleId,
                        "SKIPPED_COOLDOWN",
                        "Rule is in cooldown (" + remaining + "s remaining).",
                        now);
            }
        }

        visitedRuleIds.add(ruleId);
        rule.setLastTriggeredAt(now);
        rule.setUpdatedAt(now);
        ruleRepository.save(rule);

        Map<String, Object> action = parseMap(rule.getActionJson());
        String actionType = String.valueOf(action.getOrDefault("type", "")).trim();

        String status;
        String summary;
        try {
            switch (actionType) {
                case "EXECUTE_SCENE" -> {
                    UUID sceneId = UUID.fromString(String.valueOf(action.get("sceneId")).trim());
                    SceneExecutionResponse sceneRes =
                            executeScene(tenantId, userId, sceneId, idempotencyKey);
                    status = sceneRes.status();
                    summary = sceneRes.summary();
                }
                case "IOT_COMMAND" -> {
                    UUID deviceId = UUID.fromString(String.valueOf(action.get("deviceId")).trim());
                    String iotAction = String.valueOf(action.get("action")).trim();
                    @SuppressWarnings("unchecked")
                    Map<String, Object> params =
                            action.get("parameters") instanceof Map<?, ?> m
                                    ? (Map<String, Object>) m
                                    : Map.of();
                    UUID cmdIdemKey = deriveActionIdempotencyKey(idempotencyKey, ruleId, depth);
                    DeviceCommandResponse cmd =
                            iotDeviceService.sendCommand(
                                    tenantId, userId, deviceId, cmdIdemKey, iotAction, params);
                    status = "SUCCESS";
                    summary =
                            "Dispatched "
                                    + iotAction
                                    + " to device "
                                    + deviceId
                                    + " (commandId="
                                    + cmd.commandId()
                                    + ").";
                }
                case "TRIGGER_AUTOMATION" -> {
                    UUID targetRuleId =
                            UUID.fromString(String.valueOf(action.get("ruleId")).trim());
                    AutomationRunDto nested =
                            runAutomationInternal(
                                    tenantId,
                                    userId,
                                    targetRuleId,
                                    idempotencyKey,
                                    visitedRuleIds,
                                    depth + 1);
                    status = nested.status();
                    summary = "Chained rule " + targetRuleId + " -> " + nested.status() + ": " + nested.summary();
                }
                default -> {
                    status = "FAILED";
                    summary = "Unsupported automation action type: " + actionType;
                }
            }
        } catch (ApiException ex) {
            status = "FAILED";
            summary = ex.getErrorCode() + ": " + ex.getMessage();
        } catch (Exception ex) {
            status = "FAILED";
            summary = "Automation execution error: " + ex.getMessage();
        }

        return recordAutomationRun(tenantId, userId, ruleId, status, summary, Instant.now());
    }

    private AutomationRunDto recordAutomationRun(
            UUID tenantId,
            UUID userId,
            UUID ruleId,
            String status,
            String summary,
            Instant executedAt) {
        AutomationRun saved =
                runRepository.save(
                        new AutomationRun(
                                UUID.randomUUID(), tenantId, ruleId, status, summary, executedAt));
        auditService.recordIsolated(
                tenantId,
                userId,
                "USER",
                "AUTOMATION_RUN",
                "AUTOMATION_RULE",
                ruleId,
                status,
                Map.of("runId", saved.getId().toString(), "summary", summary));
        return toRunDto(saved);
    }

    // ==================== VALIDATION & OWNERSHIP HELPERS ====================

    private void validateSceneActions(List<SceneActionItem> actions) {
        if (actions == null || actions.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SCENE_ACTIONS",
                    "Invalid Scene Actions",
                    "validation-failed",
                    "Scene must contain at least one device action.");
        }
        for (SceneActionItem item : actions) {
            if (item.deviceId() == null
                    || item.action() == null
                    || !ALLOWED_IOT_ACTIONS.contains(item.action())) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_SCENE_ACTION",
                        "Invalid Scene Action",
                        "validation-failed",
                        "Each scene action requires a valid deviceId and allowlisted IoT action.");
            }
        }
    }

    private void validateAutomationAction(Map<String, Object> action, UUID selfRuleId) {
        if (action == null || action.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUTOMATION_ACTION",
                    "Invalid Automation Action",
                    "validation-failed",
                    "Automation action configuration is required.");
        }
        String type = String.valueOf(action.getOrDefault("type", "")).trim();
        if (!ALLOWED_AUTOMATION_ACTION_TYPES.contains(type)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUTOMATION_ACTION",
                    "Invalid Automation Action Type",
                    "validation-failed",
                    "action.type must be one of: EXECUTE_SCENE, IOT_COMMAND, TRIGGER_AUTOMATION.");
        }
        switch (type) {
            case "EXECUTE_SCENE" -> requireValidUuidField(action, "sceneId");
            case "IOT_COMMAND" -> {
                requireValidUuidField(action, "deviceId");
                String iotAction = String.valueOf(action.getOrDefault("action", "")).trim();
                if (!ALLOWED_IOT_ACTIONS.contains(iotAction)) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "INVALID_AUTOMATION_ACTION",
                            "Invalid IoT Command Action",
                            "validation-failed",
                            "IOT_COMMAND requires an allowlisted action (TURN_ON, TURN_OFF, SET_BRIGHTNESS, SET_SPEED, SYNC_STATE).");
                }
            }
            case "TRIGGER_AUTOMATION" -> {
                UUID targetRuleId = requireValidUuidField(action, "ruleId");
                if (targetRuleId.equals(selfRuleId)) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "AUTOMATION_SELF_LOOP",
                            "Automation Self-Loop Not Allowed",
                            "validation-failed",
                            "An automation rule cannot trigger itself directly.");
                }
            }
            default -> {}
        }
    }

    private static UUID requireValidUuidField(Map<String, Object> map, String field) {
        Object val = map.get(field);
        if (val == null || val.toString().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUTOMATION_ACTION",
                    "Missing Action Field",
                    "validation-failed",
                    "Automation action requires valid UUID field: " + field);
        }
        try {
            return UUID.fromString(val.toString().trim());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUTOMATION_ACTION",
                    "Invalid UUID Field",
                    "validation-failed",
                    "Automation action field " + field + " must be a valid UUID.");
        }
    }

    private Room requireOwnedRoom(UUID tenantId, UUID userId, UUID roomId, String action) {
        Optional<Room> owned = roomRepository.findByIdAndTenantId(roomId, tenantId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (roomRepository.existsById(roomId)) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    "ROOM",
                    roomId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ROOM_FORBIDDEN",
                    "Forbidden Room Access",
                    "forbidden",
                    "You do not have permission to access this room.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "ROOM_NOT_FOUND",
                "Room Not Found",
                "not-found",
                "Room was not found.");
    }

    private Scene requireOwnedScene(UUID tenantId, UUID userId, UUID sceneId, String action) {
        Optional<Scene> owned = sceneRepository.findByIdAndTenantId(sceneId, tenantId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (sceneRepository.existsById(sceneId)) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    "SCENE",
                    sceneId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "SCENE_FORBIDDEN",
                    "Forbidden Scene Access",
                    "forbidden",
                    "You do not have permission to access or execute this scene.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "SCENE_NOT_FOUND",
                "Scene Not Found",
                "not-found",
                "Scene was not found.");
    }

    private AutomationRule requireOwnedRule(
            UUID tenantId, UUID userId, UUID ruleId, String action) {
        Optional<AutomationRule> owned = ruleRepository.findByIdAndTenantId(ruleId, tenantId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (ruleRepository.existsById(ruleId)) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    "AUTOMATION_RULE",
                    ruleId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTOMATION_FORBIDDEN",
                    "Forbidden Automation Access",
                    "forbidden",
                    "You do not have permission to access or run this automation rule.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "AUTOMATION_NOT_FOUND",
                "Automation Rule Not Found",
                "not-found",
                "Automation rule was not found.");
    }

    private static UUID deriveActionIdempotencyKey(String idempotencyKey, UUID parentId, int index) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return UUID.randomUUID();
        }
        String seed = idempotencyKey.trim() + ":" + parentId + ":" + index;
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private SceneDto toSceneDto(Scene scene) {
        return new SceneDto(
                scene.getId(),
                scene.getName(),
                scene.getDescription(),
                parseSceneActions(scene.getActionsJson()),
                scene.getCreatedAt(),
                scene.getUpdatedAt());
    }

    private AutomationRuleDto toRuleDto(AutomationRule rule) {
        return new AutomationRuleDto(
                rule.getId(),
                rule.getName(),
                rule.getTriggerType(),
                parseMap(rule.getTriggerConfigJson()),
                parseMap(rule.getConditionJson()),
                parseMap(rule.getActionJson()),
                rule.isEnabled(),
                rule.getCooldownSeconds(),
                rule.getLastTriggeredAt(),
                rule.getCreatedAt(),
                rule.getUpdatedAt());
    }

    private static AutomationRunDto toRunDto(AutomationRun run) {
        return new AutomationRunDto(
                run.getId(), run.getRuleId(), run.getStatus(), run.getSummary(), run.getExecutedAt());
    }

    private List<SceneActionItem> parseSceneActions(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<SceneActionItem>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseMap(String json) {
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String toJson(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return fallback;
        }
    }
}
