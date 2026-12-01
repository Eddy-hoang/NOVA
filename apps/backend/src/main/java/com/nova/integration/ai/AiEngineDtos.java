package com.nova.integration.ai;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** DTOs mirroring packages/api-contracts/internal-ai-api.v1.yaml. */
public final class AiEngineDtos {

    private AiEngineDtos() {}

    public record DeviceContextSummary(
            UUID deviceId, String name, String deviceType, Map<String, Object> currentState) {}

    public record RobotContextSummary(
            UUID robotId, String name, String status, Integer volume, Integer brightness) {}

    public record ConversationTurnItem(String role, String content) {}

    public record ProposedToolCall(
            String callId, String toolName, Map<String, Object> arguments) {}

    public record ExecutedToolResultItem(
            String callId,
            String toolName,
            String outcome,
            String detail,
            Map<String, Object> data) {}

    public record OrchestratorTurnRequest(
            UUID tenantId,
            UUID userId,
            UUID conversationId,
            String userText,
            List<ConversationTurnItem> recentHistory,
            List<DeviceContextSummary> allowedDevices,
            List<RobotContextSummary> allowedRobots,
            boolean useRag) {}

    public record OrchestratorTurnResponse(
            String assistantDraftText,
            List<ProposedToolCall> proposedTools,
            String suggestedEmotion,
            String provider,
            boolean simulated,
            int latencyMs,
            Map<String, Object> usage) {}

    public record OrchestratorRespondRequest(
            UUID tenantId,
            UUID userId,
            UUID conversationId,
            String userText,
            String assistantDraftText,
            List<ExecutedToolResultItem> toolResults) {}

    public record OrchestratorRespondResponse(
            String finalText,
            String suggestedEmotion,
            String provider,
            boolean simulated,
            int latencyMs) {}

    public record SttRequest(
            UUID sessionId,
            String audioBase64,
            int sampleRateHz,
            String format,
            String languageHint,
            String mockTranscriptHint) {}

    public record SttResponse(
            UUID sessionId,
            String text,
            double confidence,
            String provider,
            boolean simulated,
            int latencyMs) {}

    public record TtsRequest(
            String text, String language, int targetSampleRateHz, String emotion) {}

    public record TtsResponse(
            String audioBase64,
            int sampleRateHz,
            String format,
            int channels,
            String contentType,
            int durationMs,
            String provider,
            boolean simulated,
            int latencyMs) {}
}
