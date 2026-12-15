package com.nova.learning;

import com.nova.learning.LearningDtos.PomodoroSessionDto;
import com.nova.learning.LearningDtos.PomodoroSessionListResponse;
import com.nova.learning.LearningDtos.PomodoroStatsDto;
import com.nova.learning.LearningDtos.StartPomodoroRequest;
import com.nova.learning.LearningDtos.StopPomodoroRequest;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Pomodoro focus timer & study stats REST API (/api/v1/pomodoro). */
@RestController
@RequestMapping("/api/v1/pomodoro")
public class PomodoroController {

    private final LearningCoreService learningService;

    public PomodoroController(LearningCoreService learningService) {
        this.learningService = learningService;
    }

    @GetMapping("/sessions")
    public PomodoroSessionListResponse listSessions(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.listPomodoroSessions(user.tenantId(), user.userId());
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public PomodoroSessionDto startSession(
            Authentication authentication,
            @Valid @RequestBody(required = false) StartPomodoroRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.startPomodoro(user.tenantId(), user.userId(), request);
    }

    @PostMapping("/sessions/{sessionId}/pause")
    public PomodoroSessionDto pauseSession(
            Authentication authentication, @PathVariable UUID sessionId) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.pausePomodoro(user.tenantId(), user.userId(), sessionId);
    }

    @PostMapping("/sessions/{sessionId}/resume")
    public PomodoroSessionDto resumeSession(
            Authentication authentication, @PathVariable UUID sessionId) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.resumePomodoro(user.tenantId(), user.userId(), sessionId);
    }

    @PostMapping("/sessions/{sessionId}/stop")
    public PomodoroSessionDto stopSession(
            Authentication authentication,
            @PathVariable UUID sessionId,
            @RequestBody(required = false) StopPomodoroRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        boolean completed = request == null || request.completed() == null || request.completed();
        return learningService.stopPomodoro(user.tenantId(), user.userId(), sessionId, completed);
    }

    @GetMapping("/stats")
    public PomodoroStatsDto getStats(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.getPomodoroStats(user.tenantId(), user.userId());
    }

    @PostMapping("/sessions/{sessionId}/sync-robot")
    public Map<String, Integer> syncRobot(
            Authentication authentication, @PathVariable UUID sessionId) {
        CurrentUser user = CurrentUser.from(authentication);
        int synced =
                learningService.syncPomodoroToRobot(user.tenantId(), user.userId(), sessionId);
        return Map.of("syncedRobots", synced);
    }
}
