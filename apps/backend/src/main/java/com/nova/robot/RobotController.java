package com.nova.robot;

import com.nova.common.ApiException;
import com.nova.conversation.ConversationDtos.VoiceTurnRequest;
import com.nova.conversation.ConversationDtos.VoiceTurnResponse;
import com.nova.conversation.ConversationService;
import com.nova.robot.RobotService.DeviceEventDto;
import com.nova.robot.RobotService.PairingTokenResponse;
import com.nova.robot.RobotService.RobotAuthContext;
import com.nova.robot.RobotService.RobotDto;
import com.nova.robot.RobotService.RobotProvisionResponse;
import com.nova.security.CurrentUser;
import com.nova.vision.VisionDtos.FaceEventDto;
import com.nova.vision.VisionDtos.RobotFaceEventRequest;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeRequest;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeResponse;
import com.nova.vision.VisionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Robot management, pairing, and device-authenticated voice endpoints (/api/v1/robots/*). */
@RestController
@RequestMapping("/api/v1/robots")
public class RobotController {

    private final RobotService robotService;
    private final ConversationService conversationService;
    private final VisionService visionService;

    public RobotController(
            RobotService robotService,
            ConversationService conversationService,
            VisionService visionService) {
        this.robotService = robotService;
        this.conversationService = conversationService;
        this.visionService = visionService;
    }

    @GetMapping
    public Map<String, List<RobotDto>> list(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return Map.of("items", robotService.listRobots(user.tenantId()));
    }

    @GetMapping("/{robotId}")
    public RobotDto get(Authentication authentication, @PathVariable UUID robotId) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.getRobot(user.tenantId(), robotId);
    }

    @PatchMapping("/{robotId}")
    public RobotDto update(
            Authentication authentication,
            @PathVariable UUID robotId,
            @Valid @RequestBody UpdateRobotRequest req) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.updateRobot(user.tenantId(), user.userId(), robotId, req.name());
    }

    @DeleteMapping("/{robotId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable UUID robotId) {
        CurrentUser user = CurrentUser.from(authentication);
        robotService.deleteRobot(user.tenantId(), user.userId(), robotId);
    }

    @PostMapping("/pairing-tokens")
    @ResponseStatus(HttpStatus.CREATED)
    public PairingTokenResponse createPairingToken(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.createPairingToken(user.tenantId(), user.userId());
    }

    @PostMapping("/provision")
    public RobotProvisionResponse provision(@Valid @RequestBody ProvisionRequest req) {
        return robotService.provisionRobot(
                req.hardwareUid(), req.pairingCode(), req.firmwareVersion(), req.name());
    }

    @PostMapping("/voice-turn")
    public VoiceTurnResponse robotVoiceTurn(
            @RequestHeader(value = "X-Device-Token", required = false) String deviceToken,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody VoiceTurnRequest req) {
        RobotAuthContext authCtx =
                robotService
                        .authenticateDeviceToken(deviceToken)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.UNAUTHORIZED,
                                                "ROBOT_UNAUTHORIZED",
                                                "Unauthorized Robot",
                                                "unauthorized",
                                                "Valid X-Device-Token header is required."));
        return conversationService.processRobotVoiceTurn(
                authCtx.robotId(), authCtx.tenantId(), req, idempotencyKey);
    }

    @PostMapping("/vision-analyze")
    public RobotVisionAnalyzeResponse robotVisionAnalyze(
            @RequestHeader(value = "X-Device-Token", required = false) String deviceToken,
            @Valid @RequestBody RobotVisionAnalyzeRequest req) {
        RobotAuthContext authCtx =
                robotService
                        .authenticateDeviceToken(deviceToken)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.UNAUTHORIZED,
                                                "ROBOT_UNAUTHORIZED",
                                                "Unauthorized Robot",
                                                "unauthorized",
                                                "Valid X-Device-Token header is required."));
        return visionService.analyzeForRobot(authCtx.tenantId(), authCtx.robotId(), req);
    }

    @PostMapping("/face-event")
    @ResponseStatus(HttpStatus.CREATED)
    public FaceEventDto robotFaceEvent(
            @RequestHeader(value = "X-Device-Token", required = false) String deviceToken,
            @Valid @RequestBody RobotFaceEventRequest req) {
        RobotAuthContext authCtx =
                robotService
                        .authenticateDeviceToken(deviceToken)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.UNAUTHORIZED,
                                                "ROBOT_UNAUTHORIZED",
                                                "Unauthorized Robot",
                                                "unauthorized",
                                                "Valid X-Device-Token header is required."));
        return visionService.recordRobotFaceEvent(authCtx.tenantId(), authCtx.robotId(), req);
    }

    @PatchMapping("/{robotId}/settings")
    public RobotDto updateSettings(
            Authentication authentication,
            @PathVariable UUID robotId,
            @Valid @RequestBody UpdateSettingsRequest req) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.updateSettings(
                user.tenantId(), user.userId(), robotId, req.volume(), req.brightness());
    }

    @GetMapping("/{robotId}/events")
    public Map<String, List<DeviceEventDto>> events(
            Authentication authentication, @PathVariable UUID robotId) {
        CurrentUser user = CurrentUser.from(authentication);
        return Map.of("items", robotService.getEvents(user.tenantId(), robotId));
    }

    public record ProvisionRequest(
            @NotBlank String hardwareUid,
            @NotBlank String pairingCode,
            @NotBlank String firmwareVersion,
            String name) {}

    public record UpdateRobotRequest(@NotBlank @Size(min = 1, max = 100) String name) {}

    public record UpdateSettingsRequest(
            @Min(0) @Max(100) Integer volume, @Min(0) @Max(100) Integer brightness) {}
}
