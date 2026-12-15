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

    // ==================== Phase 8: Knowledge / RAG ====================

    public record RagIndexRequest(
            UUID tenantId,
            UUID documentId,
            String title,
            String content,
            Map<String, Object> metadata) {}

    public record RagIndexResponse(
            UUID documentId,
            UUID tenantId,
            int chunkCount,
            String embeddingModel,
            Integer embeddingDim,
            String storage) {}

    public record RagDeleteResponse(UUID documentId, int deletedChunks) {}

    public record RagQueryRequest(
            UUID tenantId, String query, int topK, List<UUID> documentIds) {}

    public record RagCitation(
            String chunkId,
            UUID documentId,
            String title,
            Integer chunkIndex,
            String excerpt,
            Double score) {}

    public record RagQueryResponse(
            String answer,
            boolean grounded,
            List<RagCitation> citations,
            String provider,
            String model,
            boolean simulated) {}

    // ==================== Phase 8: Vision / OCR ====================

    public record VisionAnalyzeRequest(
            UUID tenantId, String mode, String prompt, String imageBase64, String mimeType) {}

    public record VisionAnalyzeResponse(
            String mode,
            String extractedText,
            String summary,
            String provider,
            String model,
            boolean simulated,
            Integer latencyMs) {}

    public record EnrolledFaceRef(
            String profileId, String name, String imageBase64, String mimeType) {}

    public record FaceAnalyzeRequest(
            UUID tenantId,
            String imageBase64,
            String mimeType,
            List<EnrolledFaceRef> enrolledFaces) {}

    public record DetectedFaceBox(
            double x,
            double y,
            double w,
            double h,
            double score,
            String matchedProfileId,
            String matchedName,
            Double confidence,
            String expression) {}

    public record FaceAnalyzeResponse(
            int faceCount,
            List<DetectedFaceBox> faces,
            String summary,
            String provider,
            String model,
            boolean simulated,
            Integer latencyMs) {}

    // ==================== Phase 8: Learning ====================

    public record TutorRequest(
            UUID tenantId,
            String topic,
            String question,
            String level,
            boolean useRag,
            List<ConversationTurnItem> history) {}

    public record TutorResponse(
            String reply,
            List<String> keyConcepts,
            List<String> followUpQuestions,
            List<RagCitation> citations,
            String provider,
            String model,
            boolean simulated) {}

    public record QuizGenerateRequest(
            UUID tenantId,
            String topic,
            String difficulty,
            int questionCount,
            String sourceText,
            boolean useRag) {}

    public record GeneratedQuizQuestion(
            String question, List<String> options, Integer correctIndex, String explanation) {}

    public record QuizGenerateResponse(
            String title,
            String topic,
            String difficulty,
            List<GeneratedQuizQuestion> questions,
            String provider,
            String model,
            boolean simulated) {}

    public record FlashcardsGenerateRequest(
            UUID tenantId, String topic, int cardCount, String sourceText, boolean useRag) {}

    public record GeneratedFlashcard(String front, String back, String hint) {}

    public record FlashcardsGenerateResponse(
            String deckTitle,
            String topic,
            List<GeneratedFlashcard> cards,
            String provider,
            String model,
            boolean simulated) {}
}