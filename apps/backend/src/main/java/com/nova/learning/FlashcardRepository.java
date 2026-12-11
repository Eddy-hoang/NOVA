package com.nova.learning;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FlashcardRepository extends JpaRepository<Flashcard, UUID> {

    List<Flashcard> findByTenantIdAndDeckIdOrderByCreatedAtAsc(UUID tenantId, UUID deckId);

    List<Flashcard> findByTenantIdAndDeckIdInOrderByCreatedAtAsc(
            UUID tenantId, Collection<UUID> deckIds);

    @Query(
            "SELECT COUNT(f) FROM Flashcard f JOIN FlashcardDeck d "
                    + "ON f.deckId = d.id AND f.tenantId = d.tenantId "
                    + "WHERE d.tenantId = :tenantId AND d.userId = :userId")
    long countCardsByOwner(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId);

    @Query(
            "SELECT COALESCE(SUM(f.reviewCount), 0) FROM Flashcard f JOIN FlashcardDeck d "
                    + "ON f.deckId = d.id AND f.tenantId = d.tenantId "
                    + "WHERE d.tenantId = :tenantId AND d.userId = :userId")
    long sumReviewsByOwner(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId);
}
