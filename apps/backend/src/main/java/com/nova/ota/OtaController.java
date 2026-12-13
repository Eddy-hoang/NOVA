package com.nova.ota;

import com.nova.ota.OtaDtos.CreateFirmwareReleaseRequest;
import com.nova.ota.OtaDtos.FirmwareReleaseDto;
import com.nova.ota.OtaDtos.FirmwareReleaseListResponse;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Safe Firmware OTA Manifest Management API (/api/v1/ota). Never auto-flashes hardware. */
@RestController
@RequestMapping("/api/v1/ota")
public class OtaController {

    private final OtaService otaService;

    public OtaController(OtaService otaService) {
        this.otaService = otaService;
    }

    @GetMapping("/releases")
    public FirmwareReleaseListResponse listReleases(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return otaService.listReleases(user.tenantId());
    }

    @PostMapping("/releases")
    @ResponseStatus(HttpStatus.CREATED)
    public FirmwareReleaseDto createRelease(
            Authentication authentication, @Valid @RequestBody CreateFirmwareReleaseRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return otaService.createRelease(user.tenantId(), user.userId(), request);
    }

    @PostMapping("/releases/{releaseId}/rollback")
    public FirmwareReleaseDto rollbackRelease(
            Authentication authentication, @PathVariable UUID releaseId) {
        CurrentUser user = CurrentUser.from(authentication);
        return otaService.rollbackRelease(user.tenantId(), user.userId(), releaseId);
    }
}
