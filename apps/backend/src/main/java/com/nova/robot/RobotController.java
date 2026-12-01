package com.nova.robot;

import com.nova.robot.RobotService.DeviceEventResponse;
import com.nova.robot.RobotService.PairingTokenResponse;
import com.nova.robot.RobotService.RobotProvisionResponse;
import com.nova.robot.RobotService.RobotResponse;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Robot registry, pairing, settings, and events REST API (/api/v1/robots). */
@RestController
@RequestMapping("/api/v1/robots")
public class RobotController {

    private final RobotService robotService;

    public RobotController(RobotService robotService) {
        this.robotService = robotService;
    }

    @GetMapping
    public Map<String, List<RobotResponse>> listRobots(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return Map.of("items", robotService.listRobots(user.tenantId()));
    }

    @PostMapping("/pairing-tokens")
    @ResponseStatus(HttpStatus.CREATED)
    public PairingTokenResponse createPairingToken(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.createPairingToken(user.tenantId(), user.userId());
    }

    @PostMapping("/provision")
    public RobotProvisionResponse provision(@Valid @RequestBody ProvisionRequest request) {
        return robotService.provisionRobot(
                request.hardwareUid(),
                request.pairingCode(),
                request.firmwareVersion(),
                request.name());
    }

    @GetMapping("/{robotId}")
    public RobotResponse getRobot(Authentication authentication, @PathVariable UUID robotId) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.getRobot(user.tenantId(), robotId);
    }

    @PatchMapping("/{robotId}/settings")
    public RobotResponse updateSettings(
            Authentication authentication,
            @PathVariable UUID robotId,
            @Valid @RequestBody UpdateSettingsRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return robotService.updateSettings(
                user.tenantId(), user.userId(), robotId, request.volume(), request.brightness());
    }

    @GetMapping("/{robotId}/events")
    public Map<String, List<DeviceEventResponse>> getEvents(
            Authentication authentication, @PathVariable UUID robotId) {
        CurrentUser user = CurrentUser.from(authentication);
        return Map.of("items", robotService.getEvents(user.tenantId(), robotId));
    }

    public record ProvisionRequest(
            @NotBlank String hardwareUid,
            @NotBlank String pairingCode,
            @NotBlank String firmwareVersion,
            String name) {}

    public record UpdateSettingsRequest(
            @Min(0) @Max(100) Integer volume, @Min(0) @Max(100) Integer brightness) {}
}
