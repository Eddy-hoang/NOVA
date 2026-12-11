package com.nova.knowledge;

import com.nova.integration.ai.AiEngineDtos.RagCitation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Knowledge Base & RAG (/api/v1/knowledge). */
public final class KnowledgeDtos {

    private KnowledgeDtos() {}

    public record CreateKnowledgeDocumentRequest(
            @NotBlank @Size(min = 1, max = 200) String title,
            @NotBlank String content,
            @Size(max = 32) String sourceType) {}

    public record KnowledgeDocumentDto(
            UUID id,
            String title,
            String sourceType,
            int contentSizeBytes,
            int chunkCount,
            String status,
            Instant createdAt,
            Instant updatedAt) {}

    public record KnowledgeDocumentListResponse(List<KnowledgeDocumentDto> items) {}

    public record KnowledgeQueryRequest(
            @NotBlank @Size(min = 1, max = 2000) String query,
            @Min(1) @Max(20) Integer topK,
            List<UUID> documentIds) {}

    public record KnowledgeQueryResponse(
            String answer,
            boolean grounded,
            List<RagCitation> citations,
            String provider,
            String model,
            boolean simulated) {}
}
