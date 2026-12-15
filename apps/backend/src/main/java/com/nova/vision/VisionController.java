package com.nova.vision;

import com.nova.security.CurrentUser;
import com.nova.vision.VisionDtos.EnrollFaceRequest;
import com.nova.vision.VisionDtos.FaceEventDto;
import com.nova.vision.VisionDtos.FaceEventListResponse;
import com.nova.vision.VisionDtos.FaceProfileDto;
import com.nova.vision.VisionDtos.FaceProfileListResponse;
import com.nova.vision.VisionDtos.FaceScanRequest;
import com.nova.vision.VisionDtos.StoredImagePayload;
import com.nova.vision.VisionDtos.VisionAnalysisDto;
import com.nova.vision.VisionDtos.VisionAnalyzeRequest;
import com.nova.vision.VisionDtos.VisionHistoryResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Vision Gallery, OCR, and Face Detection/Recognition REST API (/api/v1/vision). */
@RestController
@RequestMapping("/api/v1/vision")
public class VisionController {

    private final VisionService visionService;

    public VisionController(VisionService visionService) {
        this.visionService = visionService;
    }

    @PostMapping("/analyze")
    public VisionAnalysisDto analyze(
            Authentication authentication, @Valid @RequestBody VisionAnalyzeRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.analyze(user.tenantId(), user.userId(), request);
    }

    @GetMapping("/history")
    public VisionHistoryResponse history(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.listHistory(user.tenantId(), user.userId());
    }

    @GetMapping("/{analysisId}/image")
    public ResponseEntity<byte[]> getAnalysisImage(
            Authentication authentication, @PathVariable UUID analysisId) {
        CurrentUser user = CurrentUser.from(authentication);
        StoredImagePayload payload =
                visionService.loadAnalysisImage(user.tenantId(), user.userId(), analysisId);
        return imageResponse(payload);
    }

    @DeleteMapping("/{analysisId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAnalysis(Authentication authentication, @PathVariable UUID analysisId) {
        CurrentUser user = CurrentUser.from(authentication);
        visionService.deleteAnalysis(user.tenantId(), user.userId(), analysisId);
    }

    @GetMapping("/faces")
    public FaceProfileListResponse listFaces(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.listFaceProfiles(user.tenantId());
    }

    @PostMapping("/faces")
    @ResponseStatus(HttpStatus.CREATED)
    public FaceProfileDto enrollFace(
            Authentication authentication, @Valid @RequestBody EnrollFaceRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.enrollFace(user.tenantId(), user.userId(), request);
    }

    @GetMapping("/faces/{profileId}/image")
    public ResponseEntity<byte[]> getFaceImage(
            Authentication authentication, @PathVariable UUID profileId) {
        CurrentUser user = CurrentUser.from(authentication);
        return imageResponse(visionService.loadFaceProfileImage(user.tenantId(), profileId));
    }

    @DeleteMapping("/faces/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFace(Authentication authentication, @PathVariable UUID profileId) {
        CurrentUser user = CurrentUser.from(authentication);
        visionService.deleteFaceProfile(user.tenantId(), user.userId(), profileId);
    }

    @PostMapping("/face-monitor/scan")
    public FaceEventDto scanFaces(
            Authentication authentication, @Valid @RequestBody FaceScanRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.scanFaces(user.tenantId(), user.userId(), request);
    }

    @GetMapping("/face-monitor/events")
    public FaceEventListResponse listFaceEvents(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return visionService.listFaceEvents(user.tenantId());
    }

    @GetMapping("/face-monitor/events/{eventId}/image")
    public ResponseEntity<byte[]> getFaceEventImage(
            Authentication authentication, @PathVariable UUID eventId) {
        CurrentUser user = CurrentUser.from(authentication);
        return imageResponse(visionService.loadFaceEventImage(user.tenantId(), eventId));
    }

    @DeleteMapping("/face-monitor/events/{eventId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFaceEvent(Authentication authentication, @PathVariable UUID eventId) {
        CurrentUser user = CurrentUser.from(authentication);
        visionService.deleteFaceEvent(user.tenantId(), user.userId(), eventId);
    }

    private static ResponseEntity<byte[]> imageResponse(StoredImagePayload payload) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .body(payload.bytes());
    }
}
