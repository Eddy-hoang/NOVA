package com.nova.automation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request and response DTOs for Smart Hub (Rooms, Scenes, Automations). */
public final class SmartHubDtos {

    private SmartHubDtos() {}

    // --- Rooms ---

    public record CreateRoomRequest(@NotBlank @Size(min = 1, max = 80) String name) {}

    public record RoomDto(UUID id, String name, Instant createdAt) {}

    public record RoomListResponse(List<RoomDto> items) {}

    // --- Scenes ---

    public record SceneActionItem(
            @NotNull UUID deviceId,
            @NotBlank @Pattern(regexp = "TURN_ON|TURN_OFF|SET_BRIGHTNESS|SET_SPEED|SYNC_STATE")
                    String action,
            Map<String, Object> parameters) {}

    public record UpsertSceneRequest(
            @NotBlank @Size(min = 1, max = 120) String name,
            @Size(max = 500) String description,
            @NotEmpty @Size(max = 20) @Valid List<SceneActionItem> actions) {}

    public record SceneDto(
            UUID id,
            String name,
            String description,
            List<SceneActionItem> actions,
            Instant createdAt,
            Instant updatedAt) {}

    public record SceneListResponse(List<SceneDto> items) {}

    public record SceneActionResult(
            UUID deviceId,
            String action,
            String status,
            UUID commandId,
            String errorCode,
            String detail) {}

    public record SceneExecutionResponse(
            UUID sceneId,
            String sceneName,
            String status,
            int totalActions,
            int succeededCount,
            int failedCount,
            String summary,
            List<SceneActionResult> results,
            Instant executedAt) {}

    // --- Automations ---

    public record CreateAutomationRuleRequest(
            @NotBlank @Size(min = 1, max = 120) String name,
            @NotBlank @Pattern(regexp = "MANUAL|SCHEDULE|TELEMETRY_THRESHOLD|DEVICE_STATE")
                    String triggerType,
            Map<String, Object> triggerConfig,
            Map<String, Object> condition,
            @NotNull Map<String, Object> action,
            Boolean enabled,
            @Min(0) @Max(86400) Integer cooldownSeconds) {}

    public record UpdateAutomationRuleRequest(
            @Size(min = 1, max = 120) String name,
            @Pattern(regexp = "MANUAL|SCHEDULE|TELEMETRY_THRESHOLD|DEVICE_STATE")
                    String triggerType,
            Map<String, Object> triggerConfig,
            Map<String, Object> condition,
            Map<String, Object> action,
            Boolean enabled,
            @Min(0) @Max(86400) Integer cooldownSeconds) {}

    public record AutomationRuleDto(
            UUID id,
            String name,
            String triggerType,
            Map<String, Object> triggerConfig,
            Map<String, Object> condition,
            Map<String, Object> action,
            boolean enabled,
            int cooldownSeconds,
            Instant lastTriggeredAt,
            Instant createdAt,
            Instant updatedAt) {}

    public record AutomationRuleListResponse(List<AutomationRuleDto> items) {}

    public record AutomationRunDto(
            UUID id, UUID ruleId, String status, String summary, Instant executedAt) {}

    public record AutomationRunListResponse(List<AutomationRunDto> items) {}
}
