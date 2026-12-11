package com.nova.vision;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos;
import com.nova.vision.VisionDtos.VisionAnalysisDto;
import com.nova.vision.VisionDtos.VisionAnalyzeRequest;
import com.nova.vision.VisionDtos.VisionHistoryResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vision & OCR proxy validating upload allowlist & size, forwarding to Python AI Engine, and
 * persisting only metadata & extracted results (never raw image bytes).
 */
@Service
public class VisionService {

    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024; // 5 MB decoded limit
    private static final int MAX_BASE64_LENGTH = 7_200_000;
    private static final Set<String> ALLOWED_MIME_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_MODES =
            Set.of("ocr", "explain", "solve", "describe", "summarize");

    private final VisionAnalysisRepository visionRepository;
    private final AiEngineClient aiEngineClient;
    private final AuditService auditService;

    public VisionService(
            VisionAnalysisRepository visionRepository,
            AiEngineClient aiEngineClient,
            AuditService auditService) {
        this.visionRepository = visionRepository;
        this.aiEngineClient = aiEngineClient;
        this.auditService = auditService;
    }

    @Transactional
    public VisionAnalysisDto analyze(
            UUID tenantId, UUID userId, VisionAnalyzeRequest request) {
        String mimeType = request.mimeType().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MIME_TYPES.contains(mimeType)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Unsupported Image MIME Type",
                    "validation-failed",
                    "mimeType must be one of image/jpeg, image/png, image/webp.");
        }

        String mode = request.mode().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MODES.contains(mode)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_VISION_MODE",
                    "Invalid Vision Mode",
                    "validation-failed",
                    "mode must be one of ocr, explain, solve, describe, summarize.");
        }

        String cleanBase64 = stripDataUrlPrefix(request.imageBase64().trim());
        if (cleanBase64.isEmpty() || cleanBase64.length() > MAX_BASE64_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "IMAGE_PAYLOAD_TOO_LARGE",
                    "Invalid Image Payload Size",
                    "validation-failed",
                    "Image payload must be non-empty and at most 5 MB.");
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(cleanBase64);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_IMAGE_BASE64",
                    "Invalid Base64 Image",
                    "validation-failed",
                    "imageBase64 must be a valid Base64-encoded image.");
        }
        if (decoded.length == 0 || decoded.length > MAX_IMAGE_BYTES) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "IMAGE_PAYLOAD_TOO_LARGE",
                    "Image Too Large",
                    "validation-failed",
                    "Decoded image size must be between 1 byte and 5 MB.");
        }

        String prompt =
                request.prompt() != null && !request.prompt().isBlank()
                        ? request.prompt().trim()
                        : null;

        AiEngineDtos.VisionAnalyzeResponse aiRes =
                aiEngineClient.analyzeImage(
                        new AiEngineDtos.VisionAnalyzeRequest(
                                tenantId, mode, prompt, cleanBase64, mimeType));

        VisionAnalysis saved =
                visionRepository.save(
                        new VisionAnalysis(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                aiRes.mode() != null ? aiRes.mode() : mode,
                                prompt,
                                mimeType,
                                aiRes.extractedText(),
                                aiRes.summary(),
                                aiRes.provider(),
                                Instant.now()));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "VISION_ANALYZED",
                "VISION_ANALYSIS",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "mode", saved.getMode(),
                        "mimeType", mimeType,
                        "imageBytes", decoded.length,
                        "provider", saved.getProvider() != null ? saved.getProvider() : "unknown"));

        return new VisionAnalysisDto(
                saved.getId(),
                saved.getMode(),
                saved.getPrompt(),
                saved.getMimeType(),
                saved.getExtractedText(),
                saved.getSummary(),
                saved.getProvider(),
                aiRes.model(),
                aiRes.simulated(),
                aiRes.latencyMs(),
                saved.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public VisionHistoryResponse listHistory(UUID tenantId, UUID userId) {
        List<VisionAnalysisDto> items =
                visionRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId)
                        .stream()
                        .map(
                                v ->
                                        new VisionAnalysisDto(
                                                v.getId(),
                                                v.getMode(),
                                                v.getPrompt(),
                                                v.getMimeType(),
                                                v.getExtractedText(),
                                                v.getSummary(),
                                                v.getProvider(),
                                                null,
                                                null,
                                                null,
                                                v.getCreatedAt()))
                        .toList();
        return new VisionHistoryResponse(items);
    }

    private static String stripDataUrlPrefix(String raw) {
        int commaIdx = raw.indexOf(',');
        if (raw.startsWith("data:") && commaIdx > 0) {
            return raw.substring(commaIdx + 1).trim();
        }
        return raw;
    }
}
