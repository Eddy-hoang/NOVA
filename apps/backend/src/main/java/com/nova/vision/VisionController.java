package com.nova.vision;

import com.nova.security.CurrentUser;
import com.nova.vision.VisionDtos.VisionAnalysisDto;
import com.nova.vision.VisionDtos.VisionAnalyzeRequest;
import com.nova.vision.VisionDtos.VisionHistoryResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Vision & OCR REST API (/api/v1/vision). */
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
}
