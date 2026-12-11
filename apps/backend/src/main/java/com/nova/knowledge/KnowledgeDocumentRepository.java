package com.nova.knowledge;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, UUID> {

    List<KnowledgeDocument> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<KnowledgeDocument> findByIdAndTenantId(UUID id, UUID tenantId);

    long countByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    long countByTenantId(UUID tenantId);

    @Query(
            "SELECT COALESCE(SUM(d.chunkCount), 0) FROM KnowledgeDocument d "
                    + "WHERE d.tenantId = :tenantId AND d.status = 'INDEXED'")
    long sumIndexedChunksByTenantId(@Param("tenantId") UUID tenantId);
}
