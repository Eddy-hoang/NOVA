package com.nova.conversation;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.common.RequestIdFilter;
import com.nova.conversation.AiToolExecutionGateway.ToolExecutionBatch;
import com.nova.conversation.ConversationDtos.ConversationDto;
import com.nova.conversation.ConversationDtos.ConversationListResponse;
import com.nova.conversation.ConversationDtos.ConversationMessageDto;
import com.nova.conversation.ConversationDtos.ConversationMessageListResponse;
import com.nova.conversation.ConversationDtos.CreateConversationRequest;
import com.nova.conversation.ConversationDtos.MessageTurnResponse;
import com.nova.conversation.ConversationDtos.SendMessageRequest;
import com.nova.conversation.ConversationDtos.VoiceTurnRequest;
import com.nova.conversation.ConversationDtos.VoiceTurnResponse;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos;
import com.nova.integration.ai.AiEngineDtos.ConversationTurnItem;
import com.nova.integration.ai.AiEngineDtos.DeviceContextSummary;
import com.nova.integration.ai.AiEngineDtos.OrchestratorRespondRequest;
import com.nova.integration.ai.AiEngineDtos.OrchestratorRespondResponse;
import com.nova.integration.ai.AiEngineDtos.OrchestratorTurnRequest;
import com.nova.integration.ai.AiEngineDtos.OrchestratorTurnResponse;
import com.nova.integration.ai.AiEngineDtos.RobotContextSummary;
import com.nova.integration.ai.AiEngineDtos.SttRequest;
import com.nova.integration.ai.AiEngineDtos.SttResponse;
import com.nova.integration.ai.AiEngineDtos.TtsRequest;
import com.nova.integration.ai.AiEngineDtos.TtsResponse;
import com.nova.integration.ai.AiEngineProperties;
import com.nova.iot.IotDeviceService;
import com.nova.iot.IotDeviceService.IotDevicePageResponse;
import com.nova.robot.RobotService;
import com.nova.security.CurrentUser;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** Coordinates tenant-isolated text & voice AI conversations without leaking business authority. */
@Service
public class ConversationService {

    private static final String DEFAULT_TITLE = "Cuộc trò chuyện mới";

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final IotDeviceService iotDeviceService;
    private final RobotService robotService;
    private final AiEngineClient aiEngineClient;
    private final AiToolExecutionGateway toolGateway;
    private final AiEngineProperties aiProperties;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationMessageRepository messageRepository,
            IotDeviceService iotDeviceService,
            RobotService robotService,
            AiEngineClient aiEngineClient,
            AiToolExecutionGateway toolGateway,
            AiEngineProperties aiProperties,
            AuditService auditService,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.iotDeviceService = iotDeviceService;
        this.robotService = robotService;
        this.aiEngineClient = aiEngineClient;
        this.toolGateway = toolGateway;
        this.aiProperties = aiProperties;
        this.auditService = auditService;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ConversationListResponse listConversations(CurrentUser user) {
        List<ConversationDto> items =
                conversationRepository
                        .findByTenantIdAndUserIdOrderByUpdatedAtDesc(
                                user.tenantId(), user.userId())
                        .stream()
                        .map(ConversationService::toConversationDto)
                        .toList();
        return new ConversationListResponse(items);
    }

    @Transactional
    public ConversationDto createConversation(CurrentUser user, CreateConversationRequest req) {
        Instant now = Instant.now();
        String title =
                req != null && req.title() != null && !req.title().isBlank()
                        ? req.title().trim()
                        : DEFAULT_TITLE;
        Conversation saved =
                conversationRepository.save(
                        new Conversation(
                                UUID.randomUUID(),
                                user.tenantId(),
                                user.userId(),
                                title,
                                now,
                                now));
        auditService.record(
                user.tenantId(),
                user.userId(),
                "USER",
                "CONVERSATION_CREATED",
                "CONVERSATION",
                saved.getId(),
                "SUCCESS",
                Map.of("title", title));
        return toConversationDto(saved);
    }

    @Transactional(readOnly = true)
    public ConversationMessageListResponse listMessages(CurrentUser user, UUID conversationId) {
        requireOwnedConversation(user, conversationId);
        List<ConversationMessageDto> items =
                messageRepository
                        .findByTenantIdAndConversationIdOrderByCreatedAtAsc(
                                user.tenantId(), conversationId)
                        .stream()
                        .map(
                                m ->
                                        new ConversationMessageDto(
                                                m.getId(),
                                                m.getRole(),
                                                m.getContent(),
                                                m.getCreatedAt()))
                        .toList();
        return new ConversationMessageListResponse(items);
    }

    public MessageTurnResponse sendMessage(
            CurrentUser user, UUID conversationId, SendMessageRequest req) {
        TurnContext context = prepareTurnContext(user, conversationId);
        OrchestratorTurnExecution execution =
                executeOrchestratorPipeline(user, conversationId, req.content().trim(), context);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("provider", execution.provider());
        metadata.put("simulated", execution.simulated());
        metadata.put("latencyMs", execution.turnResponse().latencyMs());
        metadata.put("usage", execution.turnResponse().usage());
        metadata.put("mode", "TEXT");

        SavedTurn saved =
                persistTurn(
                        user,
                        conversationId,
                        req.content().trim(),
                        execution.finalReply(),
                        execution.toolBatch().publicOutcomes(),
                        metadata);

        auditService.recordIsolated(
                user.tenantId(),
                user.userId(),
                "USER",
                "AI_CONVERSATION_TURN",
                "CONVERSATION",
                conversationId,
                "SUCCESS",
                Map.of(
                        "provider", execution.provider(),
                        "simulated", execution.simulated(),
                        "toolCount", execution.toolBatch().publicOutcomes().size()));

        return new MessageTurnResponse(
                saved.assistantMessage().getId(),
                conversationId,
                execution.finalReply(),
                execution.toolBatch().publicOutcomes(),
                execution.provider(),
                execution.simulated(),
                saved.assistantMessage().getCreatedAt());
    }

    public VoiceTurnResponse processVoiceTurn(
            CurrentUser user, UUID conversationId, VoiceTurnRequest req) {
        TurnContext context = prepareTurnContext(user, conversationId);
        String languageHint =
                req.languageHint() != null && !req.languageHint().isBlank()
                        ? req.languageHint().trim()
                        : "vi";

        SttResponse stt =
                aiEngineClient.transcribeSpeech(
                        new SttRequest(
                                conversationId,
                                req.audioBase64(),
                                req.sampleRateHz(),
                                req.format(),
                                languageHint,
                                req.mockTranscriptHint()));

        String transcript = stt.text() != null ? stt.text().trim() : "";
        if (transcript.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_SPEECH_TRANSCRIPT",
                    "Empty Speech Transcript",
                    "validation-error",
                    "Speech-to-Text could not detect spoken text in the audio.");
        }

        OrchestratorTurnExecution execution =
                executeOrchestratorPipeline(user, conversationId, transcript, context);

        TtsResponse tts =
                aiEngineClient.synthesizeSpeech(
                        new TtsRequest(
                                execution.finalReply(),
                                languageHint,
                                16000,
                                execution.suggestedEmotion()));

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("mode", "VOICE_PHASE_A");
        metadata.put("llmProvider", execution.provider());
        metadata.put("sttProvider", stt.provider());
        metadata.put("ttsProvider", tts.provider());
        metadata.put("simulated", execution.simulated() || stt.simulated() || tts.simulated());
        metadata.put("sttLatencyMs", stt.latencyMs());
        metadata.put("llmLatencyMs", execution.turnResponse().latencyMs());
        metadata.put("ttsLatencyMs", tts.latencyMs());
        metadata.put("durationMs", tts.durationMs());

        SavedTurn saved =
                persistTurn(
                        user,
                        conversationId,
                        transcript,
                        execution.finalReply(),
                        execution.toolBatch().publicOutcomes(),
                        metadata);

        auditService.recordIsolated(
                user.tenantId(),
                user.userId(),
                "USER",
                "AI_VOICE_TURN",
                "CONVERSATION",
                conversationId,
                "SUCCESS",
                Map.of(
                        "sttProvider", stt.provider(),
                        "llmProvider", execution.provider(),
                        "ttsProvider", tts.provider(),
                        "simulated", stt.simulated() || execution.simulated() || tts.simulated()));

        return new VoiceTurnResponse(
                saved.assistantMessage().getId(),
                conversationId,
                transcript,
                execution.finalReply(),
                execution.toolBatch().publicOutcomes(),
                tts.audioBase64(),
                tts.format(),
                tts.sampleRateHz(),
                tts.channels(),
                tts.durationMs(),
                execution.provider(),
                execution.simulated() || stt.simulated() || tts.simulated(),
                saved.assistantMessage().getCreatedAt());
    }

    private TurnContext prepareTurnContext(CurrentUser user, UUID conversationId) {
        return transactionTemplate.execute(
                status -> {
                    requireOwnedConversation(user, conversationId);
                    List<ConversationMessage> allMessages =
                            messageRepository.findByTenantIdAndConversationIdOrderByCreatedAtAsc(
                                    user.tenantId(), conversationId);
                    int limit = Math.max(1, aiProperties.getMaxHistoryMessages());
                    int startIndex = Math.max(0, allMessages.size() - limit);
                    List<ConversationTurnItem> history =
                            allMessages.subList(startIndex, allMessages.size()).stream()
                                    .map(m -> new ConversationTurnItem(m.getRole(), m.getContent()))
                                    .toList();

                    IotDevicePageResponse devicePage =
                            iotDeviceService.listDevices(user.tenantId(), PageRequest.of(0, 50));
                    List<DeviceContextSummary> devices =
                            devicePage.items().stream()
                                    .map(
                                            d ->
                                                    new DeviceContextSummary(
                                                            d.id(),
                                                            d.name(),
                                                            d.deviceType(),
                                                            d.currentState()))
                                    .toList();

                    List<RobotContextSummary> robots =
                            robotService.listRobots(user.tenantId()).stream()
                                    .map(
                                            r ->
                                                    new RobotContextSummary(
                                                            r.id(),
                                                            r.name(),
                                                            r.status(),
                                                            r.volume(),
                                                            r.brightness()))
                                    .toList();

                    return new TurnContext(history, devices, robots);
                });
    }

    private OrchestratorTurnExecution executeOrchestratorPipeline(
            CurrentUser user, UUID conversationId, String userText, TurnContext context) {
        OrchestratorTurnResponse turnResp =
                aiEngineClient.orchestrateTurn(
                        new OrchestratorTurnRequest(
                                user.tenantId(),
                                user.userId(),
                                conversationId,
                                userText,
                                context.history(),
                                context.devices(),
                                context.robots(),
                                false));

        List<AiEngineDtos.ProposedToolCall> proposed =
                turnResp.proposedTools() != null ? turnResp.proposedTools() : List.of();
        ToolExecutionBatch toolBatch = toolGateway.executeProposedTools(user, proposed);

        String finalReply = turnResp.assistantDraftText();
        String emotion =
                turnResp.suggestedEmotion() != null ? turnResp.suggestedEmotion() : "SPEAKING";

        if (!toolBatch.internalResults().isEmpty()) {
            OrchestratorRespondResponse synth =
                    aiEngineClient.synthesizeToolResponse(
                            new OrchestratorRespondRequest(
                                    user.tenantId(),
                                    user.userId(),
                                    conversationId,
                                    userText,
                                    turnResp.assistantDraftText(),
                                    toolBatch.internalResults()));
            finalReply = synth.finalText();
            if (synth.suggestedEmotion() != null && !synth.suggestedEmotion().isBlank()) {
                emotion = synth.suggestedEmotion();
            }
        }

        return new OrchestratorTurnExecution(
                turnResp,
                toolBatch,
                finalReply,
                emotion,
                turnResp.provider(),
                turnResp.simulated());
    }

    private SavedTurn persistTurn(
            CurrentUser user,
            UUID conversationId,
            String userContent,
            String assistantContent,
            List<ConversationDtos.ExecutedToolOutcome> toolOutcomes,
            Map<String, Object> metadata) {
        return transactionTemplate.execute(
                status -> {
                    Conversation conv = requireOwnedConversation(user, conversationId);
                    Instant userAt = Instant.now();
                    Instant assistantAt = userAt.plusMillis(1);
                    String requestId = MDC.get(RequestIdFilter.MDC_KEY);

                    ConversationMessage userMsg =
                            messageRepository.save(
                                    new ConversationMessage(
                                            UUID.randomUUID(),
                                            user.tenantId(),
                                            conversationId,
                                            "user",
                                            userContent,
                                            "[]",
                                            "{}",
                                            requestId,
                                            userAt));

                    ConversationMessage assistantMsg =
                            messageRepository.save(
                                    new ConversationMessage(
                                            UUID.randomUUID(),
                                            user.tenantId(),
                                            conversationId,
                                            "assistant",
                                            assistantContent,
                                            toJson(toolOutcomes, "[]"),
                                            toJson(metadata, "{}"),
                                            requestId,
                                            assistantAt));

                    conv.setUpdatedAt(assistantAt);
                    conversationRepository.save(conv);
                    return new SavedTurn(userMsg, assistantMsg);
                });
    }

    private Conversation requireOwnedConversation(CurrentUser user, UUID conversationId) {
        return conversationRepository
                .findByIdAndTenantIdAndUserId(conversationId, user.tenantId(), user.userId())
                .orElseThrow(
                        () ->
                                new ApiException(
                                        HttpStatus.NOT_FOUND,
                                        "CONVERSATION_NOT_FOUND",
                                        "Conversation Not Found",
                                        "not-found",
                                        "Conversation was not found."));
    }

    private String toJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static ConversationDto toConversationDto(Conversation c) {
        return new ConversationDto(c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt());
    }

    private record TurnContext(
            List<ConversationTurnItem> history,
            List<DeviceContextSummary> devices,
            List<RobotContextSummary> robots) {}

    private record OrchestratorTurnExecution(
            OrchestratorTurnResponse turnResponse,
            ToolExecutionBatch toolBatch,
            String finalReply,
            String suggestedEmotion,
            String provider,
            boolean simulated) {}

    private record SavedTurn(
            ConversationMessage userMessage, ConversationMessage assistantMessage) {}
}
