package com.nova.conversation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Public REST DTOs for Phase 3 text & voice conversations. */
public final class ConversationDtos {

    private ConversationDtos() {}

    public record CreateConversationRequest(
            @Size(max = 160) String title) {}

    public record ConversationDto(
            UUID id, String title, Instant createdAt, Instant updatedAt) {}

    public record ConversationListResponse(List<ConversationDto> items) {}

    public record SendMessageRequest(
            @NotBlank @Size(min = 1, max = 4000) String content) {}

    public record ExecutedToolOutcome(
            String toolName, String outcome, String detail) {}

    public record MessageTurnResponse(
            UUID messageId,
            UUID conversationId,
            String assistantReply,
            List<ExecutedToolOutcome> executedTools,
            String provider,
            boolean simulated,
            Instant createdAt) {}

    public record ConversationMessageDto(
            UUID id, String role, String content, Instant createdAt) {}

    public record ConversationMessageListResponse(List<ConversationMessageDto> items) {}

    public record VoiceTurnRequest(
            @NotBlank @Size(max = 1450000) String audioBase64,
            @NotBlank @Pattern(regexp = "WAV|PCM_S16LE") String format,
            @Min(16000) @Max(16000) int sampleRateHz,
            @Min(1) @Max(1) Integer channels,
            @Size(max = 16) String languageHint,
            @Size(max = 500) String mockTranscriptHint) {}

    public record VoiceTurnResponse(
            UUID messageId,
            UUID conversationId,
            String transcript,
            String assistantReply,
            List<ExecutedToolOutcome> executedTools,
            String audioBase64,
            String audioFormat,
            int sampleRateHz,
            int channels,
            int durationMs,
            String provider,
            boolean simulated,
            Instant createdAt) {}
}
