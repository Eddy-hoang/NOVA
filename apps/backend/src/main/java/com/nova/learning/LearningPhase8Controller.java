package com.nova.learning;

import com.nova.learning.LearningPhase8Dtos.FlashcardDeckDto;
import com.nova.learning.LearningPhase8Dtos.FlashcardDeckListResponse;
import com.nova.learning.LearningPhase8Dtos.FlashcardDto;
import com.nova.learning.LearningPhase8Dtos.GenerateFlashcardDeckRequest;
import com.nova.learning.LearningPhase8Dtos.GenerateQuizRequest;
import com.nova.learning.LearningPhase8Dtos.LearningAnalyticsDto;
import com.nova.learning.LearningPhase8Dtos.QuizAttemptDto;
import com.nova.learning.LearningPhase8Dtos.QuizDto;
import com.nova.learning.LearningPhase8Dtos.QuizListResponse;
import com.nova.learning.LearningPhase8Dtos.ReviewFlashcardRequest;
import com.nova.learning.LearningPhase8Dtos.SubmitQuizRequest;
import com.nova.learning.LearningPhase8Dtos.TutorAskRequest;
import com.nova.learning.LearningPhase8Dtos.TutorAskResponse;
import com.nova.learning.LearningPhase8Dtos.TutorSessionListResponse;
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

/** Phase 8 Learning Suite REST API: AI Tutor, Quizzes, Flashcards & Analytics (/api/v1/learning). */
@RestController
@RequestMapping("/api/v1/learning")
public class LearningPhase8Controller {

    private final LearningPhase8Service learningService;

    public LearningPhase8Controller(LearningPhase8Service learningService) {
        this.learningService = learningService;
    }

    // --- AI Tutor ---

    @GetMapping("/tutor/sessions")
    public TutorSessionListResponse listTutorSessions(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.listTutorSessions(user.tenantId(), user.userId());
    }

    @PostMapping("/tutor/ask")
    public TutorAskResponse askTutor(
            Authentication authentication, @Valid @RequestBody TutorAskRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.askTutor(user.tenantId(), user.userId(), request);
    }

    // --- Quizzes ---

    @GetMapping("/quizzes")
    public QuizListResponse listQuizzes(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.listQuizzes(user.tenantId(), user.userId());
    }

    @PostMapping("/quizzes/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public QuizDto generateQuiz(
            Authentication authentication, @Valid @RequestBody GenerateQuizRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.generateQuiz(user.tenantId(), user.userId(), request);
    }

    @PostMapping("/quizzes/{quizId}/submit")
    public QuizAttemptDto submitQuiz(
            Authentication authentication,
            @PathVariable UUID quizId,
            @Valid @RequestBody SubmitQuizRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.submitQuiz(user.tenantId(), user.userId(), quizId, request);
    }

    // --- Flashcards ---

    @GetMapping("/flashcards/decks")
    public FlashcardDeckListResponse listFlashcardDecks(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.listFlashcardDecks(user.tenantId(), user.userId());
    }

    @PostMapping("/flashcards/decks/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public FlashcardDeckDto generateFlashcardDeck(
            Authentication authentication,
            @Valid @RequestBody GenerateFlashcardDeckRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.generateFlashcardDeck(user.tenantId(), user.userId(), request);
    }

    @PostMapping("/flashcards/{cardId}/review")
    public FlashcardDto reviewFlashcard(
            Authentication authentication,
            @PathVariable UUID cardId,
            @Valid @RequestBody ReviewFlashcardRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.reviewFlashcard(user.tenantId(), user.userId(), cardId, request);
    }

    @DeleteMapping("/flashcards/decks/{deckId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFlashcardDeck(
            Authentication authentication, @PathVariable UUID deckId) {
        CurrentUser user = CurrentUser.from(authentication);
        learningService.deleteFlashcardDeck(user.tenantId(), user.userId(), deckId);
    }

    // --- Analytics ---

    @GetMapping("/analytics")
    public LearningAnalyticsDto getAnalytics(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.getAnalytics(user.tenantId(), user.userId());
    }
}
