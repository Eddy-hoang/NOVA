package com.nova.vision;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos;
import com.nova.user.User;
import com.nova.user.UserRepository;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeRequest;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeResponse;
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
    private final UserRepository userRepository;

    public VisionService(
            VisionAnalysisRepository visionRepository,
            AiEngineClient aiEngineClient,
            AuditService auditService,
            UserRepository userRepository) {
        this.visionRepository = visionRepository;
        this.aiEngineClient = aiEngineClient;
        this.auditService = auditService;
        this.userRepository = userRepository;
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

        String aiMode = mapModeForAiEngine(mode);
        AiEngineDtos.VisionAnalyzeResponse aiRes =
                aiEngineClient.analyzeImage(
                        new AiEngineDtos.VisionAnalyzeRequest(
                                tenantId, aiMode, prompt, cleanBase64, mimeType));

        VisionAnalysis saved =
                visionRepository.save(
                        new VisionAnalysis(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                mode,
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

    @Transactional
    public RobotVisionAnalyzeResponse analyzeForRobot(
            UUID tenantId, UUID robotId, RobotVisionAnalyzeRequest request) {
        User owner =
                userRepository
                        .findFirstByTenantIdOrderByCreatedAtAsc(tenantId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.FORBIDDEN,
                                                "ROBOT_OWNER_NOT_FOUND",
                                                "Robot Owner Not Found",
                                                "forbidden",
                                                "No owning user exists for this robot tenant."));

        String effectiveMode =
                request.mode() != null && !request.mode().isBlank()
                        ? request.mode().trim()
                        : "describe";
        String effectivePrompt =
                request.prompt() != null && !request.prompt().isBlank()
                        ? request.prompt().trim()
                        : "Mô tả ngắn gọn những gì bạn thấy trước mặt bằng tiếng Việt.";

        VisionAnalysisDto analyzed =
                analyze(
                        tenantId,
                        owner.getId(),
                        new VisionAnalyzeRequest(
                                effectiveMode,
                                effectivePrompt,
                                request.imageBase64(),
                                request.mimeType()));

        auditService.record(
                tenantId,
                owner.getId(),
                "ROBOT",
                "ROBOT_VISION_ANALYZED",
                "ROBOT",
                robotId,
                "SUCCESS",
                Map.of("analysisId", analyzed.id().toString(), "mode", analyzed.mode()));

        boolean wantSpeech = request.speakReply() == null || request.speakReply();
        String audioBase64 = null;
        String audioFormat = null;
        Integer sampleRateHz = null;

        if (wantSpeech) {
            String speechSource =
                    analyzed.summary() != null && !analyzed.summary().isBlank()
                            ? analyzed.summary()
                            : analyzed.extractedText();
            String speechText = sanitizeForSpeech(speechSource);
            if (!speechText.isBlank()) {
                try {
                    AiEngineDtos.TtsResponse tts =
                            aiEngineClient.synthesizeSpeech(
                                    new AiEngineDtos.TtsRequest(
                                            speechText, "vi", 16000, "IDLE"));
                    audioBase64 = tts.audioBase64();
                    audioFormat = tts.format();
                    sampleRateHz = tts.sampleRateHz();
                } catch (RuntimeException ignored) {
                    // Degrade gracefully so vision result still returns if TTS is temporarily unavailable
                }
            }
        }

        return new RobotVisionAnalyzeResponse(
                analyzed.id(),
                analyzed.mode(),
                analyzed.extractedText(),
                analyzed.summary(),
                analyzed.provider(),
                analyzed.model(),
                audioBase64,
                audioFormat,
                sampleRateHz,
                analyzed.latencyMs());
    }

    private static String mapModeForAiEngine(String mode) {
        return switch (mode) {
            case "ocr" -> "OCR";
            case "explain", "solve", "summarize" -> "STUDY_ASSIST";
            default -> "DESCRIBE";
        };
    }

    private static String sanitizeForSpeech(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String cleaned =
                raw.replaceAll("[*`#_~>|\\[\\]]", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
        if (cleaned.length() > 380) {
            cleaned = cleaned.substring(0, 377).trim() + "...";
        }
        return cleaned;
    }

    private static String stripDataUrlPrefix(String raw) {
        int commaIdx = raw.indexOf(',');
        if (raw.startsWith("data:") && commaIdx > 0) {
            return raw.substring(commaIdx + 1).trim();
        }
        return raw;
    }
}
