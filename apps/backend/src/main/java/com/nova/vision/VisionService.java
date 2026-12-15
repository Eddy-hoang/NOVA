package com.nova.vision;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.common.TenantRealtimeEvent;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos;
import com.nova.user.User;
import com.nova.user.UserRepository;
import com.nova.vision.VisionDtos.DetectedFaceDto;
import com.nova.vision.VisionDtos.EnrollFaceRequest;
import com.nova.vision.VisionDtos.FaceEventDto;
import com.nova.vision.VisionDtos.FaceEventListResponse;
import com.nova.vision.VisionDtos.FaceProfileDto;
import com.nova.vision.VisionDtos.FaceProfileListResponse;
import com.nova.vision.VisionDtos.FaceScanRequest;
import com.nova.vision.VisionDtos.RobotFaceEventRequest;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeRequest;
import com.nova.vision.VisionDtos.RobotVisionAnalyzeResponse;
import com.nova.vision.VisionDtos.StoredImagePayload;
import com.nova.vision.VisionDtos.VisionAnalysisDto;
import com.nova.vision.VisionDtos.VisionAnalyzeRequest;
import com.nova.vision.VisionDtos.VisionHistoryResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Vision Gallery, OCR, and Face Detection/Recognition service. Validates uploads, stores image
 * bytes in tenant-scoped local storage, delegates inference to Python AI Engine, and enforces
 * tenant isolation and face enrollment consent.
 */
@Service
public class VisionService {

    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_BASE64_LENGTH = 7_200_000;
    private static final int MAX_ENROLLED_FACES_FOR_MATCH = 5;
    private static final Set<String> ALLOWED_MIME_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_MODES =
            Set.of("ocr", "explain", "solve", "describe", "summarize", "study_assist");

    private final VisionAnalysisRepository visionRepository;
    private final FaceProfileRepository faceProfileRepository;
    private final FaceEventRepository faceEventRepository;
    private final VisionImageStorage imageStorage;
    private final AiEngineClient aiEngineClient;
    private final AuditService auditService;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public VisionService(
            VisionAnalysisRepository visionRepository,
            FaceProfileRepository faceProfileRepository,
            FaceEventRepository faceEventRepository,
            VisionImageStorage imageStorage,
            AiEngineClient aiEngineClient,
            AuditService auditService,
            UserRepository userRepository,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper) {
        this.visionRepository = visionRepository;
        this.faceProfileRepository = faceProfileRepository;
        this.faceEventRepository = faceEventRepository;
        this.imageStorage = imageStorage;
        this.aiEngineClient = aiEngineClient;
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public VisionAnalysisDto analyze(
            UUID tenantId, UUID userId, VisionAnalyzeRequest request) {
        String source = normalizeSource(request.source(), "WEB_UPLOAD");
        return analyzeInternal(tenantId, userId, request, source, null);
    }

    @Transactional(readOnly = true)
    public VisionHistoryResponse listHistory(UUID tenantId, UUID userId) {
        List<VisionAnalysisDto> items =
                visionRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId)
                        .stream()
                        .map(v -> toAnalysisDto(v, null, null, null))
                        .toList();
        return new VisionHistoryResponse(items);
    }

    @Transactional(readOnly = true)
    public StoredImagePayload loadAnalysisImage(UUID tenantId, UUID userId, UUID analysisId) {
        VisionAnalysis analysis =
                visionRepository
                        .findByIdAndTenantIdAndUserId(analysisId, tenantId, userId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "VISION_ANALYSIS_NOT_FOUND",
                                                "Vision Analysis Not Found",
                                                "not-found",
                                                "Vision analysis not found for this user."));
        byte[] bytes =
                imageStorage
                        .loadImage(analysis.getImagePath())
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "VISION_IMAGE_NOT_FOUND",
                                                "Vision Image Not Found",
                                                "not-found",
                                                "No stored image exists for this analysis."));
        return new StoredImagePayload(analysis.getMimeType(), bytes);
    }

    @Transactional
    public void deleteAnalysis(UUID tenantId, UUID userId, UUID analysisId) {
        VisionAnalysis analysis =
                visionRepository
                        .findByIdAndTenantIdAndUserId(analysisId, tenantId, userId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "VISION_ANALYSIS_NOT_FOUND",
                                                "Vision Analysis Not Found",
                                                "not-found",
                                                "Vision analysis not found for this user."));
        imageStorage.deleteImage(analysis.getImagePath());
        visionRepository.delete(analysis);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "VISION_ANALYSIS_DELETED",
                "VISION_ANALYSIS",
                analysisId,
                "SUCCESS",
                Map.of());
    }

    @Transactional
    public RobotVisionAnalyzeResponse analyzeForRobot(
            UUID tenantId, UUID robotId, RobotVisionAnalyzeRequest request) {
        User owner = resolveRobotOwner(tenantId);
        String effectiveMode =
                request.mode() != null && !request.mode().isBlank()
                        ? request.mode().trim()
                        : "describe";
        String effectivePrompt =
                request.prompt() != null && !request.prompt().isBlank()
                        ? request.prompt().trim()
                        : "Mô tả ngắn gọn những gì bạn thấy trước mặt bằng tiếng Việt.";

        VisionAnalysisDto analyzed =
                analyzeInternal(
                        tenantId,
                        owner.getId(),
                        new VisionAnalyzeRequest(
                                effectiveMode,
                                effectivePrompt,
                                request.imageBase64(),
                                request.mimeType(),
                                "ROBOT_CAMERA"),
                        "ROBOT_CAMERA",
                        robotId);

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

    @Transactional(readOnly = true)
    public FaceProfileListResponse listFaceProfiles(UUID tenantId) {
        List<FaceProfileDto> items =
                faceProfileRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(this::toFaceProfileDto)
                        .toList();
        return new FaceProfileListResponse(items);
    }

    @Transactional
    public FaceProfileDto enrollFace(UUID tenantId, UUID userId, EnrollFaceRequest request) {
        if (!Boolean.TRUE.equals(request.consentGranted())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "FACE_CONSENT_REQUIRED",
                    "Biometric Consent Required",
                    "validation-failed",
                    "Explicit user consent (consentGranted=true) is required to enroll a face profile.");
        }
        String mimeType = validateMimeType(request.mimeType());
        DecodedImage decoded = decodeAndValidateImage(request.imageBase64());
        UUID id = UUID.randomUUID();
        String imagePath = imageStorage.saveImage(tenantId, "faces", id, mimeType, decoded.bytes());
        String roleTag =
                request.roleTag() != null && !request.roleTag().isBlank()
                        ? request.roleTag().trim()
                        : null;
        FaceProfile saved =
                faceProfileRepository.save(
                        new FaceProfile(
                                id,
                                tenantId,
                                userId,
                                request.name().trim(),
                                roleTag,
                                true,
                                imagePath,
                                mimeType,
                                Instant.now()));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "FACE_PROFILE_ENROLLED",
                "FACE_PROFILE",
                id,
                "SUCCESS",
                Map.of("name", saved.getName()));
        return toFaceProfileDto(saved);
    }

    @Transactional(readOnly = true)
    public StoredImagePayload loadFaceProfileImage(UUID tenantId, UUID profileId) {
        FaceProfile profile =
                faceProfileRepository
                        .findByIdAndTenantId(profileId, tenantId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_PROFILE_NOT_FOUND",
                                                "Face Profile Not Found",
                                                "not-found",
                                                "Face profile not found for this tenant."));
        byte[] bytes =
                imageStorage
                        .loadImage(profile.getImagePath())
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_IMAGE_NOT_FOUND",
                                                "Face Image Not Found",
                                                "not-found",
                                                "Stored portrait image not found."));
        return new StoredImagePayload(profile.getMimeType(), bytes);
    }

    @Transactional
    public void deleteFaceProfile(UUID tenantId, UUID userId, UUID profileId) {
        FaceProfile profile =
                faceProfileRepository
                        .findByIdAndTenantId(profileId, tenantId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_PROFILE_NOT_FOUND",
                                                "Face Profile Not Found",
                                                "not-found",
                                                "Face profile not found for this tenant."));
        imageStorage.deleteImage(profile.getImagePath());
        faceProfileRepository.delete(profile);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "FACE_PROFILE_DELETED",
                "FACE_PROFILE",
                profileId,
                "SUCCESS",
                Map.of("name", profile.getName()));
    }

    @Transactional
    public FaceEventDto scanFaces(UUID tenantId, UUID userId, FaceScanRequest request) {
        String mimeType = validateMimeType(request.mimeType());
        DecodedImage decoded = decodeAndValidateImage(request.imageBase64());
        String source = normalizeSource(request.source(), "WEBCAM_MONITOR");

        List<AiEngineDtos.EnrolledFaceRef> enrolledRefs =
                faceProfileRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .limit(MAX_ENROLLED_FACES_FOR_MATCH)
                        .map(
                                p ->
                                        imageStorage
                                                .loadImage(p.getImagePath())
                                                .map(
                                                        bytes ->
                                                                new AiEngineDtos.EnrolledFaceRef(
                                                                        p.getId().toString(),
                                                                        p.getName(),
                                                                        Base64.getEncoder()
                                                                                .encodeToString(
                                                                                        bytes),
                                                                        p.getMimeType()))
                                                .orElse(null))
                        .filter(Objects::nonNull)
                        .toList();

        AiEngineDtos.FaceAnalyzeResponse aiRes =
                aiEngineClient.analyzeFaces(
                        new AiEngineDtos.FaceAnalyzeRequest(
                                tenantId, decoded.cleanBase64(), mimeType, enrolledRefs));

        List<DetectedFaceDto> detections =
                (aiRes.faces() != null ? aiRes.faces() : List.<AiEngineDtos.DetectedFaceBox>of())
                        .stream()
                        .map(
                                f ->
                                        new DetectedFaceDto(
                                                f.x(),
                                                f.y(),
                                                f.w(),
                                                f.h(),
                                                f.score(),
                                                f.matchedProfileId(),
                                                f.matchedName(),
                                                f.confidence(),
                                                f.expression()))
                        .toList();

        List<String> recognizedNames =
                detections.stream()
                        .map(DetectedFaceDto::matchedName)
                        .filter(name -> name != null && !name.isBlank() && !"Unknown".equalsIgnoreCase(name))
                        .distinct()
                        .toList();

        UUID eventId = UUID.randomUUID();
        String imagePath =
                imageStorage.saveImage(tenantId, "face-events", eventId, mimeType, decoded.bytes());

        FaceEvent saved =
                faceEventRepository.save(
                        new FaceEvent(
                                eventId,
                                tenantId,
                                userId,
                                null,
                                source,
                                aiRes.faceCount(),
                                toJson(recognizedNames),
                                toJson(detections),
                                aiRes.summary(),
                                imagePath,
                                mimeType,
                                aiRes.provider(),
                                Instant.now()));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "FACE_SCAN_EXECUTED",
                "FACE_EVENT",
                eventId,
                "SUCCESS",
                Map.of("faceCount", saved.getFaceCount(), "source", source));

        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "FACE_DETECTED",
                        Map.of(
                                "eventId", eventId.toString(),
                                "faceCount", saved.getFaceCount(),
                                "source", source)));

        return toFaceEventDto(saved, detections, recognizedNames);
    }

    @Transactional
    public FaceEventDto recordRobotFaceEvent(
            UUID tenantId, UUID robotId, RobotFaceEventRequest request) {
        User owner = resolveRobotOwner(tenantId);
        int faceCount = request.faceCount() != null ? Math.max(0, request.faceCount()) : 0;

        String imagePath = null;
        String mimeType = null;
        List<DetectedFaceDto> detections = List.of();
        List<String> recognizedNames = List.of();
        String summary =
                request.summary() != null && !request.summary().isBlank()
                        ? request.summary().trim()
                        : (faceCount > 0
                                ? "ESP-WHO phát hiện " + faceCount + " khuôn mặt."
                                : "Không phát hiện khuôn mặt.");
        String provider = "esp-who";

        if (request.imageBase64() != null && !request.imageBase64().isBlank()) {
            mimeType =
                    validateMimeType(
                            request.mimeType() != null && !request.mimeType().isBlank()
                                    ? request.mimeType()
                                    : "image/jpeg");
            DecodedImage decoded = decodeAndValidateImage(request.imageBase64());
            FaceEventDto scanned =
                    saveRobotFaceWithAiRecognition(tenantId, owner.getId(), robotId, decoded, mimeType);
            return scanned;
        }

        if (faceCount > 0 && request.boxW() != null && request.boxH() != null) {
            double x = Math.max(0.0, Math.min(1.0, (request.boxX() != null ? request.boxX() : 0) / 320.0));
            double y = Math.max(0.0, Math.min(1.0, (request.boxY() != null ? request.boxY() : 0) / 240.0));
            double w = Math.max(0.05, Math.min(1.0, request.boxW() / 320.0));
            double h = Math.max(0.05, Math.min(1.0, request.boxH() / 240.0));
            double score = request.score() != null ? request.score() : 0.85;
            detections = List.of(new DetectedFaceDto(x, y, w, h, score, null, "Detected (ESP-WHO)", null, null));
        }

        UUID eventId = UUID.randomUUID();
        FaceEvent saved =
                faceEventRepository.save(
                        new FaceEvent(
                                eventId,
                                tenantId,
                                owner.getId(),
                                robotId,
                                "ROBOT_ESP_WHO",
                                faceCount,
                                toJson(recognizedNames),
                                toJson(detections),
                                summary,
                                imagePath,
                                mimeType,
                                provider,
                                Instant.now()));

        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "FACE_DETECTED",
                        Map.of(
                                "eventId", eventId.toString(),
                                "robotId", robotId.toString(),
                                "faceCount", faceCount)));

        return toFaceEventDto(saved, detections, recognizedNames);
    }

    @Transactional(readOnly = true)
    public FaceEventListResponse listFaceEvents(UUID tenantId) {
        List<FaceEventDto> items =
                faceEventRepository.findTop50ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(this::toFaceEventDto)
                        .toList();
        return new FaceEventListResponse(items);
    }

    @Transactional(readOnly = true)
    public StoredImagePayload loadFaceEventImage(UUID tenantId, UUID eventId) {
        FaceEvent event =
                faceEventRepository
                        .findByIdAndTenantId(eventId, tenantId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_EVENT_NOT_FOUND",
                                                "Face Event Not Found",
                                                "not-found",
                                                "Face event not found for this tenant."));
        byte[] bytes =
                imageStorage
                        .loadImage(event.getImagePath())
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_EVENT_IMAGE_NOT_FOUND",
                                                "Face Event Image Not Found",
                                                "not-found",
                                                "No snapshot stored for this face event."));
        return new StoredImagePayload(
                event.getMimeType() != null ? event.getMimeType() : "image/jpeg", bytes);
    }

    @Transactional
    public void deleteFaceEvent(UUID tenantId, UUID userId, UUID eventId) {
        FaceEvent event =
                faceEventRepository
                        .findByIdAndTenantId(eventId, tenantId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FACE_EVENT_NOT_FOUND",
                                                "Face Event Not Found",
                                                "not-found",
                                                "Face event not found for this tenant."));
        imageStorage.deleteImage(event.getImagePath());
        faceEventRepository.delete(event);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "FACE_EVENT_DELETED",
                "FACE_EVENT",
                eventId,
                "SUCCESS",
                Map.of());
    }

    private FaceEventDto saveRobotFaceWithAiRecognition(
            UUID tenantId, UUID userId, UUID robotId, DecodedImage decoded, String mimeType) {
        List<AiEngineDtos.EnrolledFaceRef> enrolledRefs =
                faceProfileRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .limit(MAX_ENROLLED_FACES_FOR_MATCH)
                        .map(
                                p ->
                                        imageStorage
                                                .loadImage(p.getImagePath())
                                                .map(
                                                        bytes ->
                                                                new AiEngineDtos.EnrolledFaceRef(
                                                                        p.getId().toString(),
                                                                        p.getName(),
                                                                        Base64.getEncoder()
                                                                                .encodeToString(
                                                                                        bytes),
                                                                        p.getMimeType()))
                                                .orElse(null))
                        .filter(Objects::nonNull)
                        .toList();

        AiEngineDtos.FaceAnalyzeResponse aiRes =
                aiEngineClient.analyzeFaces(
                        new AiEngineDtos.FaceAnalyzeRequest(
                                tenantId, decoded.cleanBase64(), mimeType, enrolledRefs));
        List<DetectedFaceDto> detections =
                (aiRes.faces() != null ? aiRes.faces() : List.<AiEngineDtos.DetectedFaceBox>of())
                        .stream()
                        .map(
                                f ->
                                        new DetectedFaceDto(
                                                f.x(),
                                                f.y(),
                                                f.w(),
                                                f.h(),
                                                f.score(),
                                                f.matchedProfileId(),
                                                f.matchedName(),
                                                f.confidence(),
                                                f.expression()))
                        .toList();
        List<String> recognizedNames =
                detections.stream()
                        .map(DetectedFaceDto::matchedName)
                        .filter(name -> name != null && !name.isBlank() && !"Unknown".equalsIgnoreCase(name))
                        .distinct()
                        .toList();

        UUID eventId = UUID.randomUUID();
        String imagePath =
                imageStorage.saveImage(tenantId, "face-events", eventId, mimeType, decoded.bytes());
        FaceEvent saved =
                faceEventRepository.save(
                        new FaceEvent(
                                eventId,
                                tenantId,
                                userId,
                                robotId,
                                "ROBOT_ESP_WHO",
                                aiRes.faceCount(),
                                toJson(recognizedNames),
                                toJson(detections),
                                aiRes.summary(),
                                imagePath,
                                mimeType,
                                aiRes.provider(),
                                Instant.now()));
        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "FACE_DETECTED",
                        Map.of(
                                "eventId", eventId.toString(),
                                "robotId", robotId.toString(),
                                "faceCount", saved.getFaceCount())));
        return toFaceEventDto(saved, detections, recognizedNames);
    }

    private VisionAnalysisDto analyzeInternal(
            UUID tenantId,
            UUID userId,
            VisionAnalyzeRequest request,
            String source,
            UUID robotId) {
        String mimeType = validateMimeType(request.mimeType());
        String mode = request.mode().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MODES.contains(mode)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_VISION_MODE",
                    "Invalid Vision Mode",
                    "validation-failed",
                    "mode must be one of ocr, explain, solve, describe, summarize.");
        }

        DecodedImage decoded = decodeAndValidateImage(request.imageBase64());
        String prompt =
                request.prompt() != null && !request.prompt().isBlank()
                        ? request.prompt().trim()
                        : null;

        String aiMode = mapModeForAiEngine(mode);
        AiEngineDtos.VisionAnalyzeResponse aiRes =
                aiEngineClient.analyzeImage(
                        new AiEngineDtos.VisionAnalyzeRequest(
                                tenantId, aiMode, prompt, decoded.cleanBase64(), mimeType));

        UUID analysisId = UUID.randomUUID();
        String imagePath =
                imageStorage.saveImage(tenantId, "captures", analysisId, mimeType, decoded.bytes());

        VisionAnalysis saved =
                visionRepository.save(
                        new VisionAnalysis(
                                analysisId,
                                tenantId,
                                userId,
                                mode,
                                prompt,
                                mimeType,
                                aiRes.extractedText(),
                                aiRes.summary(),
                                aiRes.provider(),
                                source,
                                robotId,
                                imagePath,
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
                        "source", source,
                        "mimeType", mimeType,
                        "imageBytes", decoded.bytes().length,
                        "provider", saved.getProvider() != null ? saved.getProvider() : "unknown"));

        eventPublisher.publishEvent(
                new TenantRealtimeEvent(
                        tenantId,
                        "VISION_ANALYSIS_CREATED",
                        Map.of("analysisId", saved.getId().toString(), "source", source)));

        return toAnalysisDto(saved, aiRes.model(), aiRes.simulated(), aiRes.latencyMs());
    }

    private User resolveRobotOwner(UUID tenantId) {
        return userRepository
                .findFirstByTenantIdOrderByCreatedAtAsc(tenantId)
                .orElseThrow(
                        () ->
                                new ApiException(
                                        HttpStatus.FORBIDDEN,
                                        "ROBOT_OWNER_NOT_FOUND",
                                        "Robot Owner Not Found",
                                        "forbidden",
                                        "No owning user exists for this robot tenant."));
    }

    private static String validateMimeType(String raw) {
        String mimeType = raw.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MIME_TYPES.contains(mimeType)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Unsupported Image MIME Type",
                    "validation-failed",
                    "mimeType must be one of image/jpeg, image/png, image/webp.");
        }
        return mimeType;
    }

    private static DecodedImage decodeAndValidateImage(String rawBase64) {
        String cleanBase64 = stripDataUrlPrefix(rawBase64.trim());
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
        return new DecodedImage(cleanBase64, decoded);
    }

    private static String normalizeSource(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (upper.length() > 32) {
            return upper.substring(0, 32);
        }
        return upper;
    }

    private VisionAnalysisDto toAnalysisDto(
            VisionAnalysis v, String model, Boolean simulated, Integer latencyMs) {
        boolean hasImage = v.getImagePath() != null && !v.getImagePath().isBlank();
        return new VisionAnalysisDto(
                v.getId(),
                v.getMode(),
                v.getPrompt(),
                v.getMimeType(),
                v.getExtractedText(),
                v.getSummary(),
                v.getProvider(),
                model,
                simulated,
                latencyMs,
                v.getSource(),
                v.getRobotId(),
                hasImage,
                hasImage ? "/api/v1/vision/" + v.getId() + "/image" : null,
                v.getCreatedAt());
    }

    private FaceProfileDto toFaceProfileDto(FaceProfile p) {
        return new FaceProfileDto(
                p.getId(),
                p.getName(),
                p.getRoleTag(),
                p.isConsentGranted(),
                p.getMimeType(),
                "/api/v1/vision/faces/" + p.getId() + "/image",
                p.getCreatedAt());
    }

    private FaceEventDto toFaceEventDto(FaceEvent ev) {
        List<DetectedFaceDto> detections = readJson(ev.getDetectionsJson(), new TypeReference<>() {}, List.of());
        List<String> names = readJson(ev.getRecognizedNames(), new TypeReference<>() {}, List.of());
        return toFaceEventDto(ev, detections, names);
    }

    private FaceEventDto toFaceEventDto(
            FaceEvent ev, List<DetectedFaceDto> detections, List<String> names) {
        boolean hasImage = ev.getImagePath() != null && !ev.getImagePath().isBlank();
        return new FaceEventDto(
                ev.getId(),
                ev.getRobotId(),
                ev.getSource(),
                ev.getFaceCount(),
                names,
                detections,
                ev.getSummary(),
                hasImage,
                hasImage ? "/api/v1/vision/face-monitor/events/" + ev.getId() + "/image" : null,
                ev.getProvider(),
                ev.getCreatedAt());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private <T> T readJson(String raw, TypeReference<T> ref, T fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(raw, ref);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String mapModeForAiEngine(String mode) {
        return switch (mode) {
            case "ocr" -> "OCR";
            case "explain", "solve", "summarize", "study_assist" -> "STUDY_ASSIST";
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

    private record DecodedImage(String cleanBase64, byte[] bytes) {}
}
