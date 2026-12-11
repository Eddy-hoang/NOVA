package com.nova.vision;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Vision & OCR proxy (/api/v1/vision). */
public final class VisionDtos {

    private VisionDtos() {}

    public record VisionAnalyzeRequest(
            @NotBlank @Size(max = 24) String mode,
            @Size(max = 1000) String prompt,
            @NotBlank String imageBase64,
            @NotBlank @Size(max = 64) String mimeType) {}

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
            Instant createdAt) {}

    public record VisionHistoryResponse(List<VisionAnalysisDto> items) {}
}
