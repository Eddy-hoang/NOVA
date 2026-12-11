package com.nova.memory;

import com.nova.audit.AuditService;
import com.nova.common.AccessGuard;
import com.nova.common.ApiException;
import com.nova.memory.MemoryDtos.CreateMemoryRequest;
import com.nova.memory.MemoryDtos.MemoryItemDto;
import com.nova.memory.MemoryDtos.MemoryListResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages explicit-consent long-term user memory with right-to-forget and full audit trail. */
@Service
public class MemoryService {

    private final MemoryItemRepository memoryRepository;
    private final AuditService auditService;
    private final AccessGuard accessGuard;

    public MemoryService(
            MemoryItemRepository memoryRepository,
            AuditService auditService,
            AccessGuard accessGuard) {
        this.memoryRepository = memoryRepository;
        this.auditService = auditService;
        this.accessGuard = accessGuard;
    }

    @Transactional(readOnly = true)
    public MemoryListResponse listMemory(UUID tenantId, UUID userId) {
        List<MemoryItemDto> items =
                memoryRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId)
                        .stream()
                        .map(MemoryService::toDto)
                        .toList();
        return new MemoryListResponse(items);
    }

    @Transactional
    public MemoryItemDto createMemory(
            UUID tenantId, UUID userId, CreateMemoryRequest request) {
        if (!Boolean.TRUE.equals(request.consentGranted())) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    "MEMORY_CREATE",
                    "MEMORY_ITEM",
                    null,
                    "DENIED",
                    Map.of("reason", "consent_not_granted"));
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MEMORY_CONSENT_REQUIRED",
                    "Memory Consent Required",
                    "consent-required",
                    "Explicit consent (consentGranted=true) is required before storing personal memory.");
        }

        String category = request.category().trim().toUpperCase();
        String content = request.content().trim();
        Instant now = Instant.now();

        MemoryItem saved =
                memoryRepository.save(
                        new MemoryItem(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                category,
                                content,
                                true,
                                now,
                                now));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "MEMORY_CREATED",
                "MEMORY_ITEM",
                saved.getId(),
                "SUCCESS",
                Map.of("category", category, "consentGranted", true));
        return toDto(saved);
    }

    @Transactional
    public void deleteMemory(UUID tenantId, UUID userId, UUID memoryId) {
        Optional<MemoryItem> owned =
                memoryRepository.findByIdAndTenantIdAndUserId(memoryId, tenantId, userId);
        MemoryItem item =
                owned.orElseThrow(
                        () ->
                                accessGuard.denyOrNotFound(
                                        memoryRepository.existsById(memoryId),
                                        tenantId,
                                        userId,
                                        "MEMORY_DELETE",
                                        "MEMORY_ITEM",
                                        memoryId,
                                        "MEMORY",
                                        "Memory item"));
        memoryRepository.delete(item);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "MEMORY_DELETED",
                "MEMORY_ITEM",
                memoryId,
                "SUCCESS",
                Map.of("category", item.getCategory(), "reason", "right_to_forget"));
    }

    private static MemoryItemDto toDto(MemoryItem m) {
        return new MemoryItemDto(
                m.getId(),
                m.getCategory(),
                m.getContent(),
                m.isConsentGranted(),
                m.getConsentedAt(),
                m.getCreatedAt(),
                m.getUpdatedAt());
    }
}
