package com.nova.memory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Consented Memory (/api/v1/memory). */
public final class MemoryDtos {

    private MemoryDtos() {}

    public record CreateMemoryRequest(
            @NotBlank @Size(min = 1, max = 40) String category,
            @NotBlank @Size(min = 1, max = 2000) String content,
            Boolean consentGranted) {}

    public record MemoryItemDto(
            UUID id,
            String category,
            String content,
            boolean consentGranted,
            Instant consentedAt,
            Instant createdAt,
            Instant updatedAt) {}

    public record MemoryListResponse(List<MemoryItemDto> items) {}
}
