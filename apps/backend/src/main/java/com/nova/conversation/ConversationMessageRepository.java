package com.nova.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, UUID> {

    List<ConversationMessage> findByTenantIdAndConversationIdOrderByCreatedAtAsc(
            UUID tenantId, UUID conversationId);
}
