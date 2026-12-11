package com.nova.knowledge;

import com.nova.audit.AuditService;
import com.nova.common.AccessGuard;
import com.nova.common.ApiException;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos.RagCitation;
import com.nova.integration.ai.AiEngineDtos.RagIndexRequest;
import com.nova.integration.ai.AiEngineDtos.RagIndexResponse;
import com.nova.integration.ai.AiEngineDtos.RagQueryRequest;
import com.nova.integration.ai.AiEngineDtos.RagQueryResponse;
import com.nova.knowledge.KnowledgeDtos.CreateKnowledgeDocumentRequest;
import com.nova.knowledge.KnowledgeDtos.KnowledgeDocumentDto;
import com.nova.knowledge.KnowledgeDtos.KnowledgeDocumentListResponse;
import com.nova.knowledge.KnowledgeDtos.KnowledgeQueryRequest;
import com.nova.knowledge.KnowledgeDtos.KnowledgeQueryResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tenant-isolated Knowledge Base metadata & RAG proxy delegating vector ops to AI Engine. */
@Service
public class KnowledgeService {

    static final int MAX_CONTENT_BYTES = 200 * 1024; // 200 KB UTF-8 text limit
    private static final int DEFAULT_TOP_K = 5;
    private static final Set<String> ALLOWED_SOURCE_TYPES = Set.of("TEXT", "NOTE", "MARKDOWN", "OCR");

    private final KnowledgeDocumentRepository documentRepository;
    private final AiEngineClient aiEngineClient;
    private final AuditService auditService;
    private final AccessGuard accessGuard;

    public KnowledgeService(
            KnowledgeDocumentRepository documentRepository,
            AiEngineClient aiEngineClient,
            AuditService auditService,
            AccessGuard accessGuard) {
        this.documentRepository = documentRepository;
        this.aiEngineClient = aiEngineClient;
        this.auditService = auditService;
        this.accessGuard = accessGuard;
    }

    @Transactional(readOnly = true)
    public KnowledgeDocumentListResponse listDocuments(UUID tenantId) {
        List<KnowledgeDocumentDto> items =
                documentRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(KnowledgeService::toDto)
                        .toList();
        return new KnowledgeDocumentListResponse(items);
    }

    @Transactional
    public KnowledgeDocumentDto createDocument(
            UUID tenantId, UUID userId, CreateKnowledgeDocumentRequest request) {
        String title = request.title().trim();
        String content = request.content();
        if (content.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_KNOWLEDGE_CONTENT",
                    "Invalid Document Content",
                    "validation-failed",
                    "Document content must not be blank.");
        }
        int sizeBytes = content.getBytes(StandardCharsets.UTF_8).length;
        if (sizeBytes > MAX_CONTENT_BYTES) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "KNOWLEDGE_DOCUMENT_TOO_LARGE",
                    "Knowledge Document Too Large",
                    "validation-failed",
                    "Document content exceeds maximum size of 200 KB.");
        }

        String sourceType = normalizeSourceType(request.sourceType());
        Instant now = Instant.now();
        KnowledgeDocument doc =
                documentRepository.save(
                        new KnowledgeDocument(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                title,
                                sourceType,
                                content,
                                sizeBytes,
                                now));

        RagIndexResponse indexed =
                aiEngineClient.indexDocument(
                        new RagIndexRequest(
                                tenantId,
                                doc.getId(),
                                title,
                                content,
                                Map.of("sourceType", sourceType)));

        doc.markIndexed(indexed.chunkCount(), Instant.now());
        KnowledgeDocument saved = documentRepository.save(doc);

        auditService.record(
                tenantId,
                userId,
                "USER",
                "KNOWLEDGE_DOCUMENT_INDEXED",
                "KNOWLEDGE_DOCUMENT",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "title", title,
                        "sourceType", sourceType,
                        "contentSizeBytes", sizeBytes,
                        "chunkCount", saved.getChunkCount()));
        return toDto(saved);
    }

    @Transactional
    public void deleteDocument(UUID tenantId, UUID userId, UUID documentId) {
        KnowledgeDocument doc = requireOwnedDocument(tenantId, userId, documentId, "KNOWLEDGE_DOCUMENT_DELETE");
        aiEngineClient.deleteDocument(tenantId, documentId);
        documentRepository.delete(doc);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "KNOWLEDGE_DOCUMENT_DELETED",
                "KNOWLEDGE_DOCUMENT",
                documentId,
                "SUCCESS",
                Map.of("title", doc.getTitle()));
    }

    @Transactional(readOnly = true)
    public KnowledgeQueryResponse queryKnowledge(
            UUID tenantId, UUID userId, KnowledgeQueryRequest request) {
        List<UUID> requestedIds = request.documentIds();
        if (requestedIds != null && !requestedIds.isEmpty()) {
            List<UUID> distinctIds = requestedIds.stream().distinct().toList();
            long ownedCount = documentRepository.countByTenantIdAndIdIn(tenantId, distinctIds);
            if (ownedCount != distinctIds.size()) {
                auditService.recordIsolated(
                        tenantId,
                        userId,
                        "USER",
                        "KNOWLEDGE_QUERY",
                        "KNOWLEDGE_DOCUMENT",
                        distinctIds.get(0),
                        "DENIED",
                        Map.of("reason", "unowned_or_missing_document_filter"));
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "KNOWLEDGE_DOCUMENT_FORBIDDEN",
                        "Forbidden Document Filter",
                        "forbidden",
                        "One or more requested documentIds do not belong to your tenant.");
            }
            requestedIds = distinctIds;
        }

        int topK = request.topK() != null ? request.topK() : DEFAULT_TOP_K;
        RagQueryResponse response =
                aiEngineClient.queryKnowledge(
                        new RagQueryRequest(tenantId, request.query().trim(), topK, requestedIds));
        List<RagCitation> citations =
                response.citations() != null ? response.citations() : List.of();
        return new KnowledgeQueryResponse(
                response.answer(),
                response.grounded(),
                citations,
                response.provider(),
                response.model(),
                response.simulated());
    }

    private KnowledgeDocument requireOwnedDocument(
            UUID tenantId, UUID userId, UUID documentId, String action) {
        Optional<KnowledgeDocument> owned =
                documentRepository.findByIdAndTenantId(documentId, tenantId);
        if (owned.isPresent()) {
            return owned.get();
        }
        throw accessGuard.denyOrNotFound(
                documentRepository.existsById(documentId),
                tenantId,
                userId,
                action,
                "KNOWLEDGE_DOCUMENT",
                documentId,
                "KNOWLEDGE_DOCUMENT",
                "Knowledge document");
    }

    private static String normalizeSourceType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "TEXT";
        }
        String normalized = raw.trim().toUpperCase();
        if (!ALLOWED_SOURCE_TYPES.contains(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SOURCE_TYPE",
                    "Invalid Source Type",
                    "validation-failed",
                    "sourceType must be one of TEXT, NOTE, MARKDOWN, OCR.");
        }
        return normalized;
    }

    private static KnowledgeDocumentDto toDto(KnowledgeDocument d) {
        return new KnowledgeDocumentDto(
                d.getId(),
                d.getTitle(),
                d.getSourceType(),
                d.getContentSizeBytes(),
                d.getChunkCount(),
                d.getStatus(),
                d.getCreatedAt(),
                d.getUpdatedAt());
    }
}
