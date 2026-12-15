package com.nova.vision;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Vision, Image Gallery, and Face Monitoring (/api/v1/vision). */
public final class VisionDtos {

    private VisionDtos() {}

    public record VisionAnalyzeRequest(
            @NotBlank @Size(max = 24) String mode,
            @Size(max = 1000) String prompt,
            @NotBlank String imageBase64,
            @NotBlank @Size(max = 64) String mimeType,
            @Size(max = 32) String source) {
        public VisionAnalyzeRequest(
                String mode, String prompt, String imageBase64, String mimeType) {
            this(mode, prompt, imageBase64, mimeType, null);
        }
    }

    public record VisionAnalysisDto(
            UUID id,
            String mode,
            String prompt,
            String mimeType,
            String extractedText,
            String summary,
            String provider,
            String model,
            Boolean simulated,
            Integer latencyMs,
            String source,
            UUID robotId,
            boolean hasImage,
            String imageUrl,
            Instant createdAt) {
        public VisionAnalysisDto(
                UUID id,
                String mode,
                String prompt,
                String mimeType,
                String extractedText,
                String summary,
                String provider,
                String model,
                Boolean simulated,
                Integer latencyMs,
                Instant createdAt) {
            this(
                    id,
                    mode,
                    prompt,
                    mimeType,
                    extractedText,
                    summary,
                    provider,
                    model,
                    simulated,
                    latencyMs,
                    "WEB_UPLOAD",
                    null,
                    false,
                    null,
                    createdAt);
        }
    }

    public record VisionHistoryResponse(List<VisionAnalysisDto> items) {}

    public record RobotVisionAnalyzeRequest(
            @NotBlank String imageBase64,
            @NotBlank @Size(max = 64) String mimeType,
            @Size(max = 24) String mode,
            @Size(max = 1000) String prompt,
            Boolean speakReply) {}

    public record RobotVisionAnalyzeResponse(
            UUID id,
            String mode,
            String extractedText,
            String summary,
            String provider,
            String model,
            String audioBase64,
            String audioFormat,
            Integer sampleRateHz,
            Integer latencyMs) {}

    public record EnrollFaceRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 64) String roleTag,
            Boolean consentGranted,
            @NotBlank String imageBase64,
            @NotBlank @Size(max = 64) String mimeType) {}

    public record FaceProfileDto(
            UUID id,
            String name,
            String roleTag,
            boolean consentGranted,
            String mimeType,
            String imageUrl,
            Instant createdAt) {}

    public record FaceProfileListResponse(List<FaceProfileDto> items) {}

    public record FaceScanRequest(
            @NotBlank String imageBase64,
            @NotBlank @Size(max = 64) String mimeType,
            @Size(max = 32) String source) {}

    public record RobotFaceEventRequest(
            Integer faceCount,
            Double score,
            Integer boxX,
            Integer boxY,
            Integer boxW,
            Integer boxH,
            String imageBase64,
            @Size(max = 64) String mimeType,
            @Size(max = 500) String summary) {}

    public record DetectedFaceDto(
            double x,
            double y,
            double w,
            double h,
            double score,
            String matchedProfileId,
            String matchedName,
            Double confidence,
            String expression) {}

    public record FaceEventDto(
            UUID id,
            UUID robotId,
            String source,
            int faceCount,
            List<String> recognizedNames,
            List<DetectedFaceDto> detections,
            String summary,
            boolean hasImage,
            String imageUrl,
            String provider,
            Instant createdAt) {}

    public record FaceEventListResponse(List<FaceEventDto> items) {}

    public record StoredImagePayload(String mimeType, byte[] bytes) {}
}
