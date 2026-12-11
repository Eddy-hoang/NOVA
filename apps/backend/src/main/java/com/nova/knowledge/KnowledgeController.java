package com.nova.knowledge;

import com.nova.knowledge.KnowledgeDtos.CreateKnowledgeDocumentRequest;
import com.nova.knowledge.KnowledgeDtos.KnowledgeDocumentDto;
import com.nova.knowledge.KnowledgeDtos.KnowledgeDocumentListResponse;
import com.nova.knowledge.KnowledgeDtos.KnowledgeQueryRequest;
import com.nova.knowledge.KnowledgeDtos.KnowledgeQueryResponse;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Knowledge Base & RAG REST API (/api/v1/knowledge). */
@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping("/documents")
    public KnowledgeDocumentListResponse listDocuments(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return knowledgeService.listDocuments(user.tenantId());
    }

    @PostMapping("/documents")
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeDocumentDto createDocument(
            Authentication authentication,
            @Valid @RequestBody CreateKnowledgeDocumentRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return knowledgeService.createDocument(user.tenantId(), user.userId(), request);
    }

    @DeleteMapping("/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(
            Authentication authentication, @PathVariable UUID documentId) {
        CurrentUser user = CurrentUser.from(authentication);
        knowledgeService.deleteDocument(user.tenantId(), user.userId(), documentId);
    }

    @PostMapping("/query")
    public KnowledgeQueryResponse queryKnowledge(
            Authentication authentication,
            @Valid @RequestBody KnowledgeQueryRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return knowledgeService.queryKnowledge(user.tenantId(), user.userId(), request);
    }
}
