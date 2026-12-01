package com.nova.conversation;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.integration.ai.AiEngineDtos.ExecutedToolResultItem;
import com.nova.integration.ai.AiEngineDtos.ProposedToolCall;
import com.nova.integration.ai.AiEngineProperties;
import com.nova.iot.IotDeviceService;
import com.nova.iot.IotDeviceService.DeviceCommandResponse;
import com.nova.iot.IotDeviceService.IotDeviceDto;
import com.nova.iot.IotDeviceService.IotDevicePageResponse;
import com.nova.robot.RobotService;
import com.nova.robot.RobotService.RobotDto;
import com.nova.security.CurrentUser;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Mandatory security & business guardrail for AI-proposed tool calls.
 * Python AI Engine may only propose calls; Java validates identity, ownership,
 * allowlist, arguments, rate limits, dispatches MQTT/service calls, and audits.
 */
@Service
public class AiToolExecutionGateway {

    private static final Set<String> ALLOWED_TOOLS =
            Set.of(
                    "iot.list_devices",
                    "iot.get_device_status",
                    "iot.set_power",
                    "robot.get_status",
                    "robot.set_volume",
                    "robot.set_brightness");

    private static final int RATE_LIMIT_WINDOW_SECONDS = 60;
    private static final int RATE_LIMIT_MAX_CALLS_PER_USER = 60;
    private static final int MAX_RATE_LIMIT_TRACKED_USERS = 4096;
    private static final long ACK_POLL_INTERVAL_MS = 75L;

    private final IotDeviceService iotDeviceService;
    private final RobotService robotService;
    private final AuditService auditService;
    private final AiEngineProperties props;
    private final ConcurrentHashMap<UUID, Deque<Instant>> rateLimitWindows =
            new ConcurrentHashMap<>();

    public AiToolExecutionGateway(
            IotDeviceService iotDeviceService,
            RobotService robotService,
            AuditService auditService,
            AiEngineProperties props) {
        this.iotDeviceService = iotDeviceService;
        this.robotService = robotService;
        this.auditService = auditService;
        this.props = props;
    }

    public record ToolExecutionBatch(
            List<ExecutedToolResultItem> internalResults,
            List<ConversationDtos.ExecutedToolOutcome> publicOutcomes) {}

    public ToolExecutionBatch executeProposedTools(
            CurrentUser user, List<ProposedToolCall> proposedTools) {
        if (proposedTools == null || proposedTools.isEmpty()) {
            return new ToolExecutionBatch(List.of(), List.of());
        }

        List<ExecutedToolResultItem> internalResults = new ArrayList<>();
        List<ConversationDtos.ExecutedToolOutcome> publicOutcomes = new ArrayList<>();

        int maxCalls = Math.max(1, props.getMaxToolCallsPerTurn());
        for (int i = 0; i < proposedTools.size(); i++) {
            ProposedToolCall call = proposedTools.get(i);
            String callId = call.callId() != null ? call.callId() : UUID.randomUUID().toString();
            String toolName = call.toolName() != null ? call.toolName().trim() : "";

            ExecutedToolResultItem result;
            if (i >= maxCalls) {
                result =
                        new ExecutedToolResultItem(
                                callId,
                                toolName,
                                "DENIED",
                                "Tool call exceeded maxToolCallsPerTurn limit.",
                                null);
                auditToolOutcome(user, "AI_TOOL", null, result);
            } else {
                result = executeSingleTool(user, callId, toolName, call.arguments());
            }

            internalResults.add(result);
            publicOutcomes.add(
                    new ConversationDtos.ExecutedToolOutcome(
                            result.toolName(),
                            toPublicOutcome(result.outcome()),
                            result.detail()));
        }

        return new ToolExecutionBatch(internalResults, publicOutcomes);
    }

    private ExecutedToolResultItem executeSingleTool(
            CurrentUser user, String callId, String toolName, Map<String, Object> arguments) {
        if (!ALLOWED_TOOLS.contains(toolName)) {
            ExecutedToolResultItem denied =
                    new ExecutedToolResultItem(
                            callId,
                            toolName,
                            "DENIED",
                            "Tool is not in Java backend allowlist.",
                            null);
            auditToolOutcome(user, "AI_TOOL", null, denied);
            return denied;
        }

        if (!checkAndRecordRateLimit(user.userId())) {
            ExecutedToolResultItem rateLimited =
                    new ExecutedToolResultItem(
                            callId,
                            toolName,
                            "DENIED",
                            "AI tool execution rate limit exceeded.",
                            null);
            auditToolOutcome(user, "AI_TOOL", null, rateLimited);
            return rateLimited;
        }

        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        UUID resourceId = null;
        String resourceType = toolName.startsWith("robot.") ? "ROBOT" : "IOT_DEVICE";

        try {
            ExecutedToolResultItem result =
                    switch (toolName) {
                        case "iot.list_devices" -> executeListDevices(user, callId);
                        case "iot.get_device_status" -> {
                            UUID deviceId = requireUuid(safeArgs, "deviceId");
                            resourceId = deviceId;
                            yield executeGetDeviceStatus(user, callId, deviceId);
                        }
                        case "iot.set_power" -> {
                            UUID deviceId = requireUuid(safeArgs, "deviceId");
                            resourceId = deviceId;
                            boolean power = requireBoolean(safeArgs, "power");
                            yield executeSetPower(user, callId, deviceId, power);
                        }
                        case "robot.get_status" -> {
                            UUID robotId = requireUuid(safeArgs, "robotId");
                            resourceId = robotId;
                            yield executeGetRobotStatus(user, callId, robotId);
                        }
                        case "robot.set_volume" -> {
                            UUID robotId = requireUuid(safeArgs, "robotId");
                            resourceId = robotId;
                            int volume = requireIntInRange(safeArgs, "volume", 0, 100);
                            yield executeSetRobotVolume(user, callId, robotId, volume);
                        }
                        case "robot.set_brightness" -> {
                            UUID robotId = requireUuid(safeArgs, "robotId");
                            resourceId = robotId;
                            int brightness = requireIntInRange(safeArgs, "brightness", 0, 100);
                            yield executeSetRobotBrightness(user, callId, robotId, brightness);
                        }
                        default -> new ExecutedToolResultItem(
                                callId, toolName, "DENIED", "Unsupported tool.", null);
                    };
            auditToolOutcome(user, resourceType, resourceId, result);
            return result;
        } catch (IllegalArgumentException ex) {
            ExecutedToolResultItem invalid =
                    new ExecutedToolResultItem(
                            callId, toolName, "DENIED", ex.getMessage(), null);
            auditToolOutcome(user, resourceType, resourceId, invalid);
            return invalid;
        } catch (ApiException ex) {
            String outcome =
                    (ex.getStatus() == HttpStatus.FORBIDDEN
                                    || ex.getStatus() == HttpStatus.NOT_FOUND)
                            ? "DENIED"
                            : "FAILED";
            ExecutedToolResultItem errResult =
                    new ExecutedToolResultItem(callId, toolName, outcome, ex.getMessage(), null);
            auditToolOutcome(user, resourceType, resourceId, errResult);
            return errResult;
        } catch (Exception ex) {
            ExecutedToolResultItem errResult =
                    new ExecutedToolResultItem(
                            callId, toolName, "FAILED", "Internal execution error.", null);
            auditToolOutcome(user, resourceType, resourceId, errResult);
            return errResult;
        }
    }

    private ExecutedToolResultItem executeListDevices(CurrentUser user, String callId) {
        IotDevicePageResponse page =
                iotDeviceService.listDevices(user.tenantId(), PageRequest.of(0, 50));
        List<String> names = page.items().stream().map(IotDeviceDto::name).toList();
        return new ExecutedToolResultItem(
                callId,
                "iot.list_devices",
                "ACKNOWLEDGED",
                "Listed owned IoT devices.",
                Map.of("count", page.items().size(), "names", names));
    }

    private ExecutedToolResultItem executeGetDeviceStatus(
            CurrentUser user, String callId, UUID deviceId) {
        IotDeviceDto device = iotDeviceService.getDevice(user.tenantId(), deviceId);
        return new ExecutedToolResultItem(
                callId,
                "iot.get_device_status",
                "ACKNOWLEDGED",
                "Fetched device status.",
                Map.of(
                        "deviceId", device.id().toString(),
                        "deviceName", device.name(),
                        "connectivityStatus", device.connectivityStatus()));
    }

    private ExecutedToolResultItem executeSetPower(
            CurrentUser user, String callId, UUID deviceId, boolean power) {
        IotDeviceDto device = iotDeviceService.getDevice(user.tenantId(), deviceId);
        String action = power ? "TURN_ON" : "TURN_OFF";
        DeviceCommandResponse dispatched =
                iotDeviceService.sendCommand(
                        user.tenantId(),
                        user.userId(),
                        deviceId,
                        UUID.randomUUID(),
                        action,
                        Map.of("source", "ai_tool"));

        DeviceCommandResponse current = dispatched;
        long deadlineNanos = System.nanoTime() + props.getAckWaitMs() * 1_000_000L;
        while ("PENDING_ACK".equals(current.status()) && System.nanoTime() < deadlineNanos) {
            try {
                Thread.sleep(ACK_POLL_INTERVAL_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
            current =
                    iotDeviceService.getCommandStatus(
                            user.tenantId(), deviceId, dispatched.commandId());
        }

        String outcome =
                switch (current.status()) {
                    case "ACKNOWLEDGED" -> "ACKNOWLEDGED";
                    case "FAILED" -> "FAILED";
                    case "TIMEOUT" -> "TIMEOUT";
                    default -> "PENDING_ACK";
                };

        return new ExecutedToolResultItem(
                callId,
                "iot.set_power",
                outcome,
                "Command status: " + current.status(),
                Map.of(
                        "deviceId", deviceId.toString(),
                        "deviceName", device.name(),
                        "power", power ? "ON" : "OFF",
                        "commandId", dispatched.commandId().toString(),
                        "commandStatus", current.status()));
    }

    private ExecutedToolResultItem executeGetRobotStatus(
            CurrentUser user, String callId, UUID robotId) {
        RobotDto robot = robotService.getRobot(user.tenantId(), robotId);
        return new ExecutedToolResultItem(
                callId,
                "robot.get_status",
                "ACKNOWLEDGED",
                "Fetched robot status.",
                Map.of("robotId", robot.id().toString(), "status", robot.status()));
    }

    private ExecutedToolResultItem executeSetRobotVolume(
            CurrentUser user, String callId, UUID robotId, int volume) {
        RobotDto updated =
                robotService.updateSettings(user.tenantId(), user.userId(), robotId, volume, null);
        return new ExecutedToolResultItem(
                callId,
                "robot.set_volume",
                "ACKNOWLEDGED",
                "Updated robot volume.",
                Map.of("robotId", updated.id().toString(), "volume", updated.volume()));
    }

    private ExecutedToolResultItem executeSetRobotBrightness(
            CurrentUser user, String callId, UUID robotId, int brightness) {
        RobotDto updated =
                robotService.updateSettings(
                        user.tenantId(), user.userId(), robotId, null, brightness);
        return new ExecutedToolResultItem(
                callId,
                "robot.set_brightness",
                "ACKNOWLEDGED",
                "Updated robot brightness.",
                Map.of("robotId", updated.id().toString(), "brightness", updated.brightness()));
    }

    private void auditToolOutcome(
            CurrentUser user,
            String resourceType,
            UUID resourceId,
            ExecutedToolResultItem result) {
        auditService.recordIsolated(
                user.tenantId(),
                user.userId(),
                "USER",
                "AI_TOOL_EXECUTION",
                resourceType,
                resourceId,
                result.outcome(),
                Map.of(
                        "toolName", result.toolName(),
                        "callId", result.callId(),
                        "detail", result.detail() != null ? result.detail() : ""));
    }

    private boolean checkAndRecordRateLimit(UUID userId) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(RATE_LIMIT_WINDOW_SECONDS);
        if (rateLimitWindows.size() >= MAX_RATE_LIMIT_TRACKED_USERS) {
            pruneIdleRateLimitWindows(cutoff);
        }
        Deque<Instant> timestamps =
                rateLimitWindows.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.removeFirst();
            }
            if (timestamps.size() >= RATE_LIMIT_MAX_CALLS_PER_USER) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    private void pruneIdleRateLimitWindows(Instant cutoff) {
        rateLimitWindows
                .entrySet()
                .removeIf(
                        entry -> {
                            Deque<Instant> q = entry.getValue();
                            synchronized (q) {
                                while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                                    q.removeFirst();
                                }
                                return q.isEmpty();
                            }
                        });
        if (rateLimitWindows.size() >= MAX_RATE_LIMIT_TRACKED_USERS) {
            int toDrop = rateLimitWindows.size() - (MAX_RATE_LIMIT_TRACKED_USERS / 2);
            for (UUID key : rateLimitWindows.keySet()) {
                if (toDrop-- <= 0) {
                    break;
                }
                rateLimitWindows.remove(key);
            }
        }
    }

    private static String toPublicOutcome(String internalOutcome) {
        return switch (internalOutcome) {
            case "ACKNOWLEDGED" -> "SUCCESS";
            case "DENIED" -> "DENIED";
            case "FAILED" -> "FAILED";
            default -> "TIMEOUT";
        };
    }

    private static UUID requireUuid(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val == null) {
            throw new IllegalArgumentException("Missing required UUID argument: " + key);
        }
        try {
            return UUID.fromString(val.toString().trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid UUID format for argument: " + key);
        }
    }

    private static boolean requireBoolean(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val instanceof Boolean boolVal) {
            return boolVal;
        }
        throw new IllegalArgumentException("Invalid or missing boolean argument: " + key);
    }

    private static int requireIntInRange(Map<String, Object> args, String key, int min, int max) {
        Object val = args.get(key);
        if (!(val instanceof Number numVal)) {
            throw new IllegalArgumentException("Invalid or missing integer argument: " + key);
        }
        int parsed = numVal.intValue();
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(
                    "Argument " + key + " out of range [" + min + ", " + max + "]");
        }
        return parsed;
    }
}
