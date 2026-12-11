package com.nova.automation;

import com.nova.automation.SmartHubDtos.AutomationRuleDto;
import com.nova.automation.SmartHubDtos.AutomationRuleListResponse;
import com.nova.automation.SmartHubDtos.AutomationRunDto;
import com.nova.automation.SmartHubDtos.AutomationRunListResponse;
import com.nova.automation.SmartHubDtos.CreateAutomationRuleRequest;
import com.nova.automation.SmartHubDtos.CreateRoomRequest;
import com.nova.automation.SmartHubDtos.RoomDto;
import com.nova.automation.SmartHubDtos.RoomListResponse;
import com.nova.automation.SmartHubDtos.SceneDto;
import com.nova.automation.SmartHubDtos.SceneExecutionResponse;
import com.nova.automation.SmartHubDtos.SceneListResponse;
import com.nova.automation.SmartHubDtos.UpdateAutomationRuleRequest;
import com.nova.automation.SmartHubDtos.UpsertSceneRequest;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Smart Hub REST API for Rooms, Scenes, and Automations (/api/v1/{rooms,scenes,automations}). */
@RestController
@RequestMapping("/api/v1")
public class SmartHubController {

    private final SmartHubService smartHubService;

    public SmartHubController(SmartHubService smartHubService) {
        this.smartHubService = smartHubService;
    }

    // --- Rooms ---

    @GetMapping("/rooms")
    public RoomListResponse listRooms(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.listRooms(user.tenantId());
    }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public RoomDto createRoom(
            Authentication authentication, @Valid @RequestBody CreateRoomRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.createRoom(user.tenantId(), user.userId(), request.name());
    }

    @DeleteMapping("/rooms/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRoom(Authentication authentication, @PathVariable UUID roomId) {
        CurrentUser user = CurrentUser.from(authentication);
        smartHubService.deleteRoom(user.tenantId(), user.userId(), roomId);
    }

    // --- Scenes ---

    @GetMapping("/scenes")
    public SceneListResponse listScenes(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.listScenes(user.tenantId());
    }

    @GetMapping("/scenes/{sceneId}")
    public SceneDto getScene(Authentication authentication, @PathVariable UUID sceneId) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.getScene(user.tenantId(), user.userId(), sceneId);
    }

    @PostMapping("/scenes")
    @ResponseStatus(HttpStatus.CREATED)
    public SceneDto createScene(
            Authentication authentication, @Valid @RequestBody UpsertSceneRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.createScene(user.tenantId(), user.userId(), request);
    }

    @PutMapping("/scenes/{sceneId}")
    public SceneDto updateScene(
            Authentication authentication,
            @PathVariable UUID sceneId,
            @Valid @RequestBody UpsertSceneRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.updateScene(user.tenantId(), user.userId(), sceneId, request);
    }

    @DeleteMapping("/scenes/{sceneId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteScene(Authentication authentication, @PathVariable UUID sceneId) {
        CurrentUser user = CurrentUser.from(authentication);
        smartHubService.deleteScene(user.tenantId(), user.userId(), sceneId);
    }

    @PostMapping("/scenes/{sceneId}/execute")
    public SceneExecutionResponse executeScene(
            Authentication authentication,
            @PathVariable UUID sceneId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.executeScene(user.tenantId(), user.userId(), sceneId, idempotencyKey);
    }

    // --- Automations ---

    @GetMapping("/automations")
    public AutomationRuleListResponse listAutomations(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.listAutomations(user.tenantId());
    }

    @GetMapping("/automations/{ruleId}")
    public AutomationRuleDto getAutomation(
            Authentication authentication, @PathVariable UUID ruleId) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.getAutomation(user.tenantId(), user.userId(), ruleId);
    }

    @PostMapping("/automations")
    @ResponseStatus(HttpStatus.CREATED)
    public AutomationRuleDto createAutomation(
            Authentication authentication,
            @Valid @RequestBody CreateAutomationRuleRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.createAutomation(user.tenantId(), user.userId(), request);
    }

    @PatchMapping("/automations/{ruleId}")
    public AutomationRuleDto updateAutomation(
            Authentication authentication,
            @PathVariable UUID ruleId,
            @Valid @RequestBody UpdateAutomationRuleRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.updateAutomation(user.tenantId(), user.userId(), ruleId, request);
    }

    @DeleteMapping("/automations/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAutomation(Authentication authentication, @PathVariable UUID ruleId) {
        CurrentUser user = CurrentUser.from(authentication);
        smartHubService.deleteAutomation(user.tenantId(), user.userId(), ruleId);
    }

    @PostMapping("/automations/{ruleId}/run")
    public AutomationRunDto runAutomation(
            Authentication authentication,
            @PathVariable UUID ruleId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.runAutomation(
                user.tenantId(), user.userId(), ruleId, idempotencyKey);
    }

    @GetMapping("/automations/{ruleId}/runs")
    public AutomationRunListResponse listAutomationRuns(
            Authentication authentication, @PathVariable UUID ruleId) {
        CurrentUser user = CurrentUser.from(authentication);
        return smartHubService.listAutomationRuns(user.tenantId(), user.userId(), ruleId);
    }
}
