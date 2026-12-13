package com.nova.ota;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OtaDtos {

    private OtaDtos() {}

    public record CreateFirmwareReleaseRequest(
            @NotBlank @Size(min = 1, max = 64) String version,
            @Size(max = 32) String channel,
            @NotBlank
            @Pattern(regexp = "^[0-9a-fA-F]{64}$", message = "sha256 must be a 64-character hex digest")
            String sha256,
            @Min(1) @Max(0x400000) long binarySizeBytes,
            @NotBlank @Size(max = 512) String downloadUrl,
            @Size(max = 2000) String releaseNotes,
            Boolean rollbackAllowed) {}

    public record FirmwareReleaseDto(
            UUID id,
            String version,
            String channel,
            String sha256,
            long binarySizeBytes,
            String downloadUrl,
            String releaseNotes,
            boolean rollbackAllowed,
            String status,
            Instant createdAt,
            Instant updatedAt) {}

    public record FirmwareReleaseListResponse(List<FirmwareReleaseDto> items) {}
}
