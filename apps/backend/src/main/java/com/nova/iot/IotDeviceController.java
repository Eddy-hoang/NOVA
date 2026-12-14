package com.nova.iot;

import com.nova.iot.IotDeviceService.DeviceCommandHistoryItem;
import com.nova.iot.IotDeviceService.DeviceCommandResponse;
import com.nova.iot.IotDeviceService.IotDeviceDto;
import com.nova.iot.IotDeviceService.IotDevicePageResponse;
import com.nova.iot.IotDeviceService.TelemetryPoint;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IoT device registry and idempotent MQTT command REST API (/api/v1/devices). */
@RestController
@RequestMapping("/api/v1/devices")
public class IotDeviceController {

    private final IotDeviceService iotDeviceService;

    public IotDeviceController(IotDeviceService iotDeviceService) {
        this.iotDeviceService = iotDeviceService;
    }

    @GetMapping
    public IotDevicePageResponse listDevices(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        CurrentUser user = CurrentUser.from(authentication);
        int boundedSize = Math.min(Math.max(size, 1), 100);
        return iotDeviceService.listDevices(
                user.tenantId(),
                PageRequest.of(Math.max(page, 0), boundedSize, Sort.by("createdAt").descending()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IotDeviceDto registerDevice(
            Authentication authentication, @Valid @RequestBody CreateIotDeviceRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.registerDevice(
                user.tenantId(),
                user.userId(),
                request.deviceCode(),
                request.name(),
                request.deviceType(),
                request.roomName());
    }

    @GetMapping("/{deviceId}")
    public IotDeviceDto getDevice(Authentication authentication, @PathVariable UUID deviceId) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.getDevice(user.tenantId(), deviceId);
    }

    @PatchMapping("/{deviceId}")
    public IotDeviceDto updateDevice(
            Authentication authentication,
            @PathVariable UUID deviceId,
            @Valid @RequestBody UpdateIotDeviceRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.updateDevice(
                user.tenantId(), user.userId(), deviceId, request.name(), request.roomName());
    }

    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDevice(Authentication authentication, @PathVariable UUID deviceId) {
        CurrentUser user = CurrentUser.from(authentication);
        iotDeviceService.deleteDevice(user.tenantId(), user.userId(), deviceId);
    }

    @GetMapping("/{deviceId}/commands")
    public Map<String, List<DeviceCommandHistoryItem>> listCommands(
            Authentication authentication, @PathVariable UUID deviceId) {
        CurrentUser user = CurrentUser.from(authentication);
        return Map.of(
                "items",
                iotDeviceService.listDeviceCommands(user.tenantId(), user.userId(), deviceId));
    }

    @GetMapping("/{deviceId}/telemetry")
    public List<TelemetryPoint> getTelemetry(Authentication authentication, @PathVariable UUID deviceId) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.getTelemetry(user.tenantId(), user.userId(), deviceId);
    }

    @PostMapping("/{deviceId}/commands")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DeviceCommandResponse sendCommand(
            Authentication authentication,
            @PathVariable UUID deviceId,
            @RequestHeader("X-Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeviceCommandRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.sendCommand(
                user.tenantId(),
                user.userId(),
                deviceId,
                idempotencyKey,
                request.action(),
                request.parameters());
    }

    @GetMapping("/{deviceId}/commands/{commandId}")
    public DeviceCommandResponse getCommandStatus(
            Authentication authentication,
            @PathVariable UUID deviceId,
            @PathVariable UUID commandId) {
        CurrentUser user = CurrentUser.from(authentication);
        return iotDeviceService.getCommandStatus(user.tenantId(), deviceId, commandId);
    }

    public record CreateIotDeviceRequest(
            @NotBlank String deviceCode,
            @NotBlank String name,
            @NotBlank @Pattern(regexp = "LIGHT|FAN|PLUG|SENSOR") String deviceType,
            String roomName) {}

    public record UpdateIotDeviceRequest(
            @Size(max = 100) String name,
            @Size(max = 64) String roomName) {}

    public record DeviceCommandRequest(
            @NotBlank @Pattern(regexp = "TURN_ON|TURN_OFF|SET_BRIGHTNESS|SET_SPEED|SYNC_STATE")
                    String action,
            Map<String, Object> parameters) {}
}
