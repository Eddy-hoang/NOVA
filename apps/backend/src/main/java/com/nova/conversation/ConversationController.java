package com.nova.conversation;

import com.nova.conversation.ConversationDtos.ConversationDto;
import com.nova.conversation.ConversationDtos.ConversationListResponse;
import com.nova.conversation.ConversationDtos.ConversationMessageListResponse;
import com.nova.conversation.ConversationDtos.CreateConversationRequest;
import com.nova.conversation.ConversationDtos.MessageTurnResponse;
import com.nova.conversation.ConversationDtos.SendMessageRequest;
import com.nova.conversation.ConversationDtos.VoiceTurnRequest;
import com.nova.conversation.ConversationDtos.VoiceTurnResponse;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated endpoints for text & Phase A push-to-talk voice conversations. */
@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @GetMapping
    public ConversationListResponse listConversations(Authentication auth) {
        return conversationService.listConversations(CurrentUser.from(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationDto createConversation(
            Authentication auth,
            @Valid @RequestBody(required = false) CreateConversationRequest request) {
        return conversationService.createConversation(CurrentUser.from(auth), request);
    }

    @DeleteMapping("/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteConversation(Authentication auth, @PathVariable UUID conversationId) {
        conversationService.deleteConversation(CurrentUser.from(auth), conversationId);
    }

    @GetMapping("/{conversationId}/messages")
    public ConversationMessageListResponse listMessages(
            Authentication auth, @PathVariable UUID conversationId) {
        return conversationService.listMessages(CurrentUser.from(auth), conversationId);
    }

    @PostMapping("/{conversationId}/messages")
    public MessageTurnResponse sendMessage(
            Authentication auth,
            @PathVariable UUID conversationId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SendMessageRequest request) {
        return conversationService.sendMessage(
                CurrentUser.from(auth), conversationId, request, idempotencyKey);
    }

    @PostMapping("/{conversationId}/voice-turn")
    public VoiceTurnResponse voiceTurn(
            Authentication auth,
            @PathVariable UUID conversationId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody VoiceTurnRequest request) {
        return conversationService.processVoiceTurn(
                CurrentUser.from(auth), conversationId, request, idempotencyKey);
    }
}
