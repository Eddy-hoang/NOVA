package com.nova.learning;

import com.nova.audit.AuditService;
import com.nova.common.AccessGuard;
import com.nova.common.ApiException;
import com.nova.integration.ai.AiEngineClient;
import com.nova.integration.ai.AiEngineDtos;
import com.nova.integration.ai.AiEngineDtos.ConversationTurnItem;
import com.nova.integration.ai.AiEngineDtos.FlashcardsGenerateRequest;
import com.nova.integration.ai.AiEngineDtos.FlashcardsGenerateResponse;
import com.nova.integration.ai.AiEngineDtos.GeneratedFlashcard;
import com.nova.integration.ai.AiEngineDtos.GeneratedQuizQuestion;
import com.nova.integration.ai.AiEngineDtos.QuizGenerateRequest;
import com.nova.integration.ai.AiEngineDtos.QuizGenerateResponse;
import com.nova.integration.ai.AiEngineDtos.RagCitation;
import com.nova.integration.ai.AiEngineDtos.TutorRequest;
import com.nova.integration.ai.AiEngineDtos.TutorResponse;
import com.nova.knowledge.KnowledgeDocumentRepository;
import com.nova.learning.LearningPhase8Dtos.FlashcardDeckDto;
import com.nova.learning.LearningPhase8Dtos.FlashcardDeckListResponse;
import com.nova.learning.LearningPhase8Dtos.FlashcardDto;
import com.nova.learning.LearningPhase8Dtos.GenerateFlashcardDeckRequest;
import com.nova.learning.LearningPhase8Dtos.GenerateQuizRequest;
import com.nova.learning.LearningPhase8Dtos.LearningAnalyticsDto;
import com.nova.learning.LearningPhase8Dtos.QuizAttemptDto;
import com.nova.learning.LearningPhase8Dtos.QuizDto;
import com.nova.learning.LearningPhase8Dtos.QuizListResponse;
import com.nova.learning.LearningPhase8Dtos.QuizQuestionDto;
import com.nova.learning.LearningPhase8Dtos.QuizQuestionResultDto;
import com.nova.learning.LearningPhase8Dtos.ReviewFlashcardRequest;
import com.nova.learning.LearningPhase8Dtos.StoredQuizQuestion;
import com.nova.learning.LearningPhase8Dtos.SubmitQuizRequest;
import com.nova.learning.LearningPhase8Dtos.TutorAskRequest;
import com.nova.learning.LearningPhase8Dtos.TutorAskResponse;
import com.nova.learning.LearningPhase8Dtos.TutorMessageDto;
import com.nova.learning.LearningPhase8Dtos.TutorSessionDto;
import com.nova.learning.LearningPhase8Dtos.TutorSessionListResponse;
import com.nova.memory.MemoryItemRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Orchestrates Phase 8 Learning features: AI Tutor sessions, Quizzes with server-side grading,
 * Flashcards with SM-2 lite spaced repetition, and real DB Learning Analytics.
 */
@Service
public class LearningPhase8Service {

    private static final int MAX_TUTOR_HISTORY_TURNS = 12;
    private static final int DEFAULT_QUIZ_COUNT = 5;
    private static final int DEFAULT_CARD_COUNT = 6;
    private static final Set<String> ALLOWED_LEVELS = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED");
    private static final Set<String> ALLOWED_DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD");

    private final TutorSessionRepository tutorSessionRepository;
    private final QuizRepository quizRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final FlashcardDeckRepository deckRepository;
    private final FlashcardRepository flashcardRepository;
    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final MemoryItemRepository memoryItemRepository;
    private final PomodoroSessionRepository pomodoroSessionRepository;
    private final AiEngineClient aiEngineClient;
    private final AuditService auditService;
    private final AccessGuard accessGuard;
    private final ObjectMapper objectMapper;

    public LearningPhase8Service(
            TutorSessionRepository tutorSessionRepository,
            QuizRepository quizRepository,
            QuizAttemptRepository quizAttemptRepository,
            FlashcardDeckRepository deckRepository,
            FlashcardRepository flashcardRepository,
            KnowledgeDocumentRepository knowledgeDocumentRepository,
            MemoryItemRepository memoryItemRepository,
            PomodoroSessionRepository pomodoroSessionRepository,
            AiEngineClient aiEngineClient,
            AuditService auditService,
            AccessGuard accessGuard,
            ObjectMapper objectMapper) {
        this.tutorSessionRepository = tutorSessionRepository;
        this.quizRepository = quizRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.deckRepository = deckRepository;
        this.flashcardRepository = flashcardRepository;
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.memoryItemRepository = memoryItemRepository;
        this.pomodoroSessionRepository = pomodoroSessionRepository;
        this.aiEngineClient = aiEngineClient;
        this.auditService = auditService;
        this.accessGuard = accessGuard;
        this.objectMapper = objectMapper;
    }

    // ==================== AI TUTOR ====================

    @Transactional(readOnly = true)
    public TutorSessionListResponse listTutorSessions(UUID tenantId, UUID userId) {
        List<TutorSessionDto> items =
                tutorSessionRepository
                        .findByTenantIdAndUserIdOrderByUpdatedAtDesc(tenantId, userId)
                        .stream()
                        .map(this::toTutorSessionDto)
                        .toList();
        return new TutorSessionListResponse(items);
    }

    @Transactional
    public TutorAskResponse askTutor(UUID tenantId, UUID userId, TutorAskRequest request) {
        String topic = request.topic().trim();
        String question = request.question().trim();
        String level = normalizeLevel(request.level());
        boolean useRag = request.useRag() == null || request.useRag();

        TutorSession session;
        List<TutorMessageDto> messages;
        if (request.sessionId() != null) {
            Optional<TutorSession> existing =
                    tutorSessionRepository.findByIdAndTenantIdAndUserId(
                            request.sessionId(), tenantId, userId);
            session =
                    existing.orElseThrow(
                            () ->
                                    accessGuard.denyOrNotFound(
                                            tutorSessionRepository.existsById(request.sessionId()),
                                            tenantId,
                                            userId,
                                            "TUTOR_ASK",
                                            "TUTOR_SESSION",
                                            request.sessionId(),
                                            "TUTOR_SESSION",
                                            "Tutor session"));
            messages = new ArrayList<>(parseTutorMessages(session.getMessagesJson()));
        } else {
            Instant now = Instant.now();
            session =
                    new TutorSession(
                            UUID.randomUUID(), tenantId, userId, topic, level, "[]", now);
            messages = new ArrayList<>();
        }

        List<ConversationTurnItem> recentHistory =
                messages.stream()
                        .skip(Math.max(0, messages.size() - MAX_TUTOR_HISTORY_TURNS))
                        .map(m -> new ConversationTurnItem(m.role(), m.content()))
                        .toList();

        TutorResponse aiRes =
                aiEngineClient.askTutor(
                        new TutorRequest(
                                tenantId,
                                session.getTopic(),
                                question,
                                session.getLevel(),
                                useRag,
                                recentHistory));

        Instant turnTime = Instant.now();
        messages.add(new TutorMessageDto("user", question, turnTime));
        messages.add(new TutorMessageDto("assistant", aiRes.reply(), Instant.now()));
        session.updateMessages(writeJson(messages), Instant.now());
        TutorSession saved = tutorSessionRepository.save(session);

        auditService.record(
                tenantId,
                userId,
                "USER",
                "TUTOR_TURN_COMPLETED",
                "TUTOR_SESSION",
                saved.getId(),
                "SUCCESS",
                Map.of("topic", saved.getTopic(), "level", saved.getLevel(), "useRag", useRag));

        List<String> keyConcepts =
                aiRes.keyConcepts() != null ? aiRes.keyConcepts() : List.of();
        List<String> followUps =
                aiRes.followUpQuestions() != null ? aiRes.followUpQuestions() : List.of();
        List<RagCitation> citations =
                aiRes.citations() != null ? aiRes.citations() : List.of();

        return new TutorAskResponse(
                toTutorSessionDto(saved),
                aiRes.reply(),
                keyConcepts,
                followUps,
                citations,
                aiRes.provider(),
                aiRes.model(),
                aiRes.simulated());
    }

    // ==================== QUIZZES ====================

    @Transactional(readOnly = true)
    public QuizListResponse listQuizzes(UUID tenantId, UUID userId) {
        List<QuizDto> items =
                quizRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId)
                        .stream()
                        .map(this::toQuizDto)
                        .toList();
        return new QuizListResponse(items);
    }

    @Transactional
    public QuizDto generateQuiz(UUID tenantId, UUID userId, GenerateQuizRequest request) {
        String topic = request.topic().trim();
        String difficulty = normalizeDifficulty(request.difficulty());
        int questionCount =
                request.questionCount() != null ? request.questionCount() : DEFAULT_QUIZ_COUNT;
        boolean useRag = request.useRag() == null || request.useRag();
        String sourceText =
                request.sourceText() != null && !request.sourceText().isBlank()
                        ? request.sourceText().trim()
                        : null;

        QuizGenerateResponse aiRes =
                aiEngineClient.generateQuiz(
                        new QuizGenerateRequest(
                                tenantId, topic, difficulty, questionCount, sourceText, useRag));

        List<GeneratedQuizQuestion> rawQuestions = aiRes.questions();
        if (rawQuestions == null || rawQuestions.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_EMPTY_QUIZ",
                    "Empty Quiz Generated",
                    "bad-gateway",
                    "AI Engine returned no quiz questions.");
        }

        List<StoredQuizQuestion> storedQuestions = new ArrayList<>();
        for (GeneratedQuizQuestion q : rawQuestions) {
            List<String> options = q.options() != null ? q.options() : List.of();
            int correctIndex = q.correctIndex() != null ? q.correctIndex() : 0;
            if (!options.isEmpty() && (correctIndex < 0 || correctIndex >= options.size())) {
                correctIndex = 0;
            }
            storedQuestions.add(
                    new StoredQuizQuestion(
                            q.question(),
                            options,
                            correctIndex,
                            q.explanation() != null ? q.explanation() : ""));
        }

        String title =
                aiRes.title() != null && !aiRes.title().isBlank()
                        ? truncate(aiRes.title().trim(), 200)
                        : truncate("Quiz: " + topic, 200);
        String persistedDifficulty =
                aiRes.difficulty() != null && !aiRes.difficulty().isBlank()
                        ? truncate(aiRes.difficulty().trim().toUpperCase(Locale.ROOT), 24)
                        : difficulty;

        Quiz saved =
                quizRepository.save(
                        new Quiz(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                title,
                                topic,
                                persistedDifficulty,
                                writeJson(storedQuestions),
                                Instant.now()));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "QUIZ_GENERATED",
                "QUIZ",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "topic", topic,
                        "difficulty", persistedDifficulty,
                        "questionCount", storedQuestions.size()));

        return toQuizDto(saved);
    }

    @Transactional
    public QuizAttemptDto submitQuiz(
            UUID tenantId, UUID userId, UUID quizId, SubmitQuizRequest request) {
        Quiz quiz =
                quizRepository
                        .findByIdAndTenantIdAndUserId(quizId, tenantId, userId)
                        .orElseThrow(
                                () ->
                                        accessGuard.denyOrNotFound(
                                                quizRepository.existsById(quizId),
                                                tenantId,
                                                userId,
                                                "QUIZ_SUBMIT",
                                                "QUIZ",
                                                quizId,
                                                "QUIZ",
                                                "Quiz"));

        List<StoredQuizQuestion> questions = parseQuizQuestions(quiz.getQuestionsJson());
        List<Integer> answers = request.answers();
        if (answers.size() != questions.size()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_QUIZ_ANSWERS",
                    "Invalid Answer Count",
                    "validation-failed",
                    "Expected "
                            + questions.size()
                            + " answers but received "
                            + answers.size()
                            + ".");
        }

        int score = 0;
        List<QuizQuestionResultDto> results = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            StoredQuizQuestion q = questions.get(i);
            Integer rawAnswer = answers.get(i);
            int selected = rawAnswer != null ? rawAnswer : -1;
            boolean correct = selected == q.correctIndex();
            if (correct) {
                score++;
            }
            results.add(
                    new QuizQuestionResultDto(
                            i,
                            q.question(),
                            selected,
                            q.correctIndex(),
                            correct,
                            q.explanation()));
        }

        int total = questions.size();
        double accuracyPct =
                total > 0 ? Math.round((score * 10000.0) / total) / 100.0 : 0.0;

        QuizAttempt saved =
                quizAttemptRepository.save(
                        new QuizAttempt(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                quiz.getId(),
                                writeJson(answers),
                                score,
                                total,
                                Instant.now()));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "QUIZ_SUBMITTED",
                "QUIZ_ATTEMPT",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "quizId", quiz.getId().toString(),
                        "score", score,
                        "totalQuestions", total,
                        "accuracyPct", accuracyPct));

        return new QuizAttemptDto(
                saved.getId(),
                quiz.getId(),
                score,
                total,
                accuracyPct,
                results,
                saved.getSubmittedAt());
    }

    // ==================== FLASHCARDS ====================

    @Transactional(readOnly = true)
    public FlashcardDeckListResponse listFlashcardDecks(UUID tenantId, UUID userId) {
        List<FlashcardDeck> decks =
                deckRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId);
        if (decks.isEmpty()) {
            return new FlashcardDeckListResponse(List.of());
        }
        List<UUID> deckIds = decks.stream().map(FlashcardDeck::getId).toList();
        List<Flashcard> allCards =
                flashcardRepository.findByTenantIdAndDeckIdInOrderByCreatedAtAsc(tenantId, deckIds);
        Map<UUID, List<FlashcardDto>> cardsByDeck = new HashMap<>();
        for (Flashcard c : allCards) {
            cardsByDeck.computeIfAbsent(c.getDeckId(), k -> new ArrayList<>()).add(toFlashcardDto(c));
        }
        List<FlashcardDeckDto> items =
                decks.stream()
                        .map(
                                d ->
                                        new FlashcardDeckDto(
                                                d.getId(),
                                                d.getTitle(),
                                                d.getTopic(),
                                                cardsByDeck.getOrDefault(d.getId(), List.of()),
                                                d.getCreatedAt(),
                                                d.getUpdatedAt()))
                        .toList();
        return new FlashcardDeckListResponse(items);
    }

    @Transactional
    public FlashcardDeckDto generateFlashcardDeck(
            UUID tenantId, UUID userId, GenerateFlashcardDeckRequest request) {
        String topic = request.topic().trim();
        int cardCount = request.cardCount() != null ? request.cardCount() : DEFAULT_CARD_COUNT;
        boolean useRag = request.useRag() == null || request.useRag();
        String sourceText =
                request.sourceText() != null && !request.sourceText().isBlank()
                        ? request.sourceText().trim()
                        : null;

        FlashcardsGenerateResponse aiRes =
                aiEngineClient.generateFlashcards(
                        new FlashcardsGenerateRequest(
                                tenantId, topic, cardCount, sourceText, useRag));

        List<GeneratedFlashcard> generatedCards = aiRes.cards();
        if (generatedCards == null || generatedCards.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_EMPTY_FLASHCARDS",
                    "Empty Flashcards Generated",
                    "bad-gateway",
                    "AI Engine returned no flashcards.");
        }

        String title =
                aiRes.deckTitle() != null && !aiRes.deckTitle().isBlank()
                        ? truncate(aiRes.deckTitle().trim(), 200)
                        : truncate("Deck: " + topic, 200);
        Instant now = Instant.now();
        FlashcardDeck deck =
                deckRepository.save(
                        new FlashcardDeck(UUID.randomUUID(), tenantId, userId, title, topic, now));

        List<FlashcardDto> savedCards = new ArrayList<>();
        for (GeneratedFlashcard gc : generatedCards) {
            Flashcard card =
                    flashcardRepository.save(
                            new Flashcard(
                                    UUID.randomUUID(),
                                    tenantId,
                                    deck.getId(),
                                    truncate(gc.front(), 1000),
                                    truncate(gc.back(), 2000),
                                    gc.hint() != null ? truncate(gc.hint(), 500) : null,
                                    now));
            savedCards.add(toFlashcardDto(card));
        }

        auditService.record(
                tenantId,
                userId,
                "USER",
                "FLASHCARD_DECK_GENERATED",
                "FLASHCARD_DECK",
                deck.getId(),
                "SUCCESS",
                Map.of("topic", topic, "cardCount", savedCards.size()));

        return new FlashcardDeckDto(
                deck.getId(),
                deck.getTitle(),
                deck.getTopic(),
                savedCards,
                deck.getCreatedAt(),
                deck.getUpdatedAt());
    }

    @Transactional
    public FlashcardDto reviewFlashcard(
            UUID tenantId, UUID userId, UUID cardId, ReviewFlashcardRequest request) {
        Flashcard card =
                flashcardRepository
                        .findById(cardId)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "FLASHCARD_NOT_FOUND",
                                                "Flashcard Not Found",
                                                "not-found",
                                                "Flashcard was not found."));

        Optional<FlashcardDeck> ownedDeck =
                deckRepository.findByIdAndTenantIdAndUserId(card.getDeckId(), tenantId, userId);
        if (ownedDeck.isEmpty()) {
            throw accessGuard.denyOrNotFound(
                    true,
                    tenantId,
                    userId,
                    "FLASHCARD_REVIEW",
                    "FLASHCARD",
                    cardId,
                    "FLASHCARD",
                    "Flashcard");
        }

        int quality = request.quality();
        double prevEase = card.getEaseFactor();
        int prevReviews = card.getReviewCount();
        int prevInterval = card.getIntervalDays();

        // SM-2 lite spaced repetition update
        double rawEase = prevEase + (0.1 - (5 - quality) * (0.08 + (5 - quality) * 0.02));
        double nextEase = Math.round(Math.max(1.3, rawEase) * 100.0) / 100.0;
        int nextIntervalDays;
        if (quality < 3) {
            nextIntervalDays = 1;
        } else if (prevReviews == 0) {
            nextIntervalDays = 1;
        } else if (prevReviews == 1) {
            nextIntervalDays = 6;
        } else {
            nextIntervalDays = Math.max(1, (int) Math.round(Math.max(1, prevInterval) * nextEase));
        }

        Instant now = Instant.now();
        Instant nextReviewAt = now.plus(nextIntervalDays, ChronoUnit.DAYS);
        card.applyReview(prevReviews + 1, nextEase, nextIntervalDays, nextReviewAt, now);
        Flashcard saved = flashcardRepository.save(card);

        FlashcardDeck deck = ownedDeck.get();
        deck.touch(now);
        deckRepository.save(deck);

        auditService.record(
                tenantId,
                userId,
                "USER",
                "FLASHCARD_REVIEWED",
                "FLASHCARD",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "quality", quality,
                        "reviewCount", saved.getReviewCount(),
                        "easeFactor", saved.getEaseFactor(),
                        "intervalDays", saved.getIntervalDays()));
        return toFlashcardDto(saved);
    }

    @Transactional
    public void deleteFlashcardDeck(UUID tenantId, UUID userId, UUID deckId) {
        FlashcardDeck deck =
                deckRepository
                        .findByIdAndTenantIdAndUserId(deckId, tenantId, userId)
                        .orElseThrow(
                                () ->
                                        accessGuard.denyOrNotFound(
                                                deckRepository.existsById(deckId),
                                                tenantId,
                                                userId,
                                                "FLASHCARD_DECK_DELETE",
                                                "FLASHCARD_DECK",
                                                deckId,
                                                "FLASHCARD_DECK",
                                                "Flashcard deck"));
        deckRepository.delete(deck);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "FLASHCARD_DECK_DELETED",
                "FLASHCARD_DECK",
                deckId,
                "SUCCESS",
                Map.of("title", deck.getTitle()));
    }

    // ==================== REAL LEARNING ANALYTICS ====================

    @Transactional(readOnly = true)
    public LearningAnalyticsDto getAnalytics(UUID tenantId, UUID userId) {
        long totalDocuments = knowledgeDocumentRepository.countByTenantId(tenantId);
        long totalIndexedChunks = knowledgeDocumentRepository.sumIndexedChunksByTenantId(tenantId);
        long totalMemoryItems = memoryItemRepository.countByTenantIdAndUserId(tenantId, userId);

        long totalQuizzes = quizRepository.countByTenantIdAndUserId(tenantId, userId);
        List<QuizAttempt> attempts =
                quizAttemptRepository.findByTenantIdAndUserIdOrderBySubmittedAtDesc(
                        tenantId, userId);
        long totalQuizAttempts = attempts.size();
        double averageQuizScorePct = 0.0;
        if (!attempts.isEmpty()) {
            double sumPct = 0.0;
            int counted = 0;
            for (QuizAttempt a : attempts) {
                if (a.getTotalQuestions() > 0) {
                    sumPct += (a.getScore() * 100.0) / a.getTotalQuestions();
                    counted++;
                }
            }
            if (counted > 0) {
                averageQuizScorePct = Math.round((sumPct / counted) * 100.0) / 100.0;
            }
        }

        long totalFlashcardDecks = deckRepository.countByTenantIdAndUserId(tenantId, userId);
        long totalFlashcards = flashcardRepository.countCardsByOwner(tenantId, userId);
        long totalFlashcardReviews = flashcardRepository.sumReviewsByOwner(tenantId, userId);
        long totalTutorSessions =
                tutorSessionRepository.countByTenantIdAndUserId(tenantId, userId);

        long totalPomodoroSessions =
                pomodoroSessionRepository.countByTenantIdAndUserId(tenantId, userId);
        long completedPomodoroSessions =
                pomodoroSessionRepository.countByTenantIdAndUserIdAndStatus(
                        tenantId, userId, "COMPLETED");
        long totalFocusSeconds =
                pomodoroSessionRepository.sumCompletedFocusSeconds(tenantId, userId);
        double totalFocusMinutes = Math.round((totalFocusSeconds / 60.0) * 100.0) / 100.0;

        return new LearningAnalyticsDto(
                totalDocuments,
                totalIndexedChunks,
                totalMemoryItems,
                totalQuizzes,
                totalQuizAttempts,
                averageQuizScorePct,
                totalFlashcardDecks,
                totalFlashcards,
                totalFlashcardReviews,
                totalTutorSessions,
                totalPomodoroSessions,
                completedPomodoroSessions,
                totalFocusMinutes);
    }

    // ==================== HELPERS ====================

    private TutorSessionDto toTutorSessionDto(TutorSession s) {
        return new TutorSessionDto(
                s.getId(),
                s.getTopic(),
                s.getLevel(),
                parseTutorMessages(s.getMessagesJson()),
                s.getCreatedAt(),
                s.getUpdatedAt());
    }

    private QuizDto toQuizDto(Quiz q) {
        List<StoredQuizQuestion> stored = parseQuizQuestions(q.getQuestionsJson());
        List<QuizQuestionDto> views = new ArrayList<>(stored.size());
        for (int i = 0; i < stored.size(); i++) {
            StoredQuizQuestion item = stored.get(i);
            views.add(new QuizQuestionDto(i, item.question(), item.options()));
        }
        return new QuizDto(
                q.getId(), q.getTitle(), q.getTopic(), q.getDifficulty(), views, q.getCreatedAt());
    }

    private static FlashcardDto toFlashcardDto(Flashcard c) {
        return new FlashcardDto(
                c.getId(),
                c.getDeckId(),
                c.getFront(),
                c.getBack(),
                c.getHint(),
                c.getReviewCount(),
                c.getEaseFactor(),
                c.getIntervalDays(),
                c.getNextReviewAt(),
                c.getLastReviewedAt(),
                c.getCreatedAt());
    }

    private List<TutorMessageDto> parseTutorMessages(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<TutorMessageDto>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<StoredQuizQuestion> parseQuizQuestions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<StoredQuizQuestion>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON column", ex);
        }
    }

    private static String normalizeLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "INTERMEDIATE";
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_LEVELS.contains(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TUTOR_LEVEL",
                    "Invalid Tutor Level",
                    "validation-failed",
                    "level must be one of BEGINNER, INTERMEDIATE, ADVANCED.");
        }
        return normalized;
    }

    private static String normalizeDifficulty(String raw) {
        if (raw == null || raw.isBlank()) {
            return "MEDIUM";
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_DIFFICULTIES.contains(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_QUIZ_DIFFICULTY",
                    "Invalid Quiz Difficulty",
                    "validation-failed",
                    "difficulty must be one of EASY, MEDIUM, HARD.");
        }
        return normalized;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
