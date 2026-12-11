package com.nova.learning;

import com.nova.integration.ai.AiEngineDtos.RagCitation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Phase 8 Learning (AI Tutor, Quizzes, Flashcards, Analytics). */
public final class LearningPhase8Dtos {

    private LearningPhase8Dtos() {}

    // --- AI Tutor ---

    public record TutorMessageDto(String role, String content, Instant timestamp) {}

    public record TutorSessionDto(
            UUID id,
            String topic,
            String level,
            List<TutorMessageDto> messages,
            Instant createdAt,
            Instant updatedAt) {}

    public record TutorSessionListResponse(List<TutorSessionDto> items) {}

    public record TutorAskRequest(
            UUID sessionId,
            @NotBlank @Size(min = 1, max = 200) String topic,
            @NotBlank @Size(min = 1, max = 2000) String question,
            @Size(max = 24) String level,
            Boolean useRag) {}

    public record TutorAskResponse(
            TutorSessionDto session,
            String reply,
            List<String> keyConcepts,
            List<String> followUpQuestions,
            List<RagCitation> citations,
            String provider,
            String model,
            boolean simulated) {}

    // --- Quizzes ---

    public record GenerateQuizRequest(
            @NotBlank @Size(min = 1, max = 200) String topic,
            @Size(max = 24) String difficulty,
            @Min(1) @Max(20) Integer questionCount,
            @Size(max = 20000) String sourceText,
            Boolean useRag) {}

    public record StoredQuizQuestion(
            String question, List<String> options, int correctIndex, String explanation) {}

    public record QuizQuestionDto(int index, String question, List<String> options) {}

    public record QuizDto(
            UUID id,
            String title,
            String topic,
            String difficulty,
            List<QuizQuestionDto> questions,
            Instant createdAt) {}

    public record QuizListResponse(List<QuizDto> items) {}

    public record SubmitQuizRequest(@NotNull List<Integer> answers) {}

    public record QuizQuestionResultDto(
            int index,
            String question,
            int selectedIndex,
            int correctIndex,
            boolean correct,
            String explanation) {}

    public record QuizAttemptDto(
            UUID id,
            UUID quizId,
            int score,
            int totalQuestions,
            double accuracyPct,
            List<QuizQuestionResultDto> results,
            Instant submittedAt) {}

    // --- Flashcards ---

    public record GenerateFlashcardDeckRequest(
            @NotBlank @Size(min = 1, max = 200) String topic,
            @Min(1) @Max(30) Integer cardCount,
            @Size(max = 20000) String sourceText,
            Boolean useRag) {}

    public record FlashcardDto(
            UUID id,
            UUID deckId,
            String front,
            String back,
            String hint,
            int reviewCount,
            double easeFactor,
            int intervalDays,
            Instant nextReviewAt,
            Instant lastReviewedAt,
            Instant createdAt) {}

    public record FlashcardDeckDto(
            UUID id,
            String title,
            String topic,
            List<FlashcardDto> cards,
            Instant createdAt,
            Instant updatedAt) {}

    public record FlashcardDeckListResponse(List<FlashcardDeckDto> items) {}

    public record ReviewFlashcardRequest(@NotNull @Min(1) @Max(5) Integer quality) {}

    // --- Real Learning Analytics ---

    public record LearningAnalyticsDto(
            long totalDocuments,
            long totalIndexedChunks,
            long totalMemoryItems,
            long totalQuizzes,
            long totalQuizAttempts,
            double averageQuizScorePct,
            long totalFlashcardDecks,
            long totalFlashcards,
            long totalFlashcardReviews,
            long totalTutorSessions,
            long totalPomodoroSessions,
            long completedPomodoroSessions,
            double totalFocusMinutes) {}
}
