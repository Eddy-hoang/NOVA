package com.nova.learning;

import com.nova.learning.LearningDtos.CreateReminderRequest;
import com.nova.learning.LearningDtos.ReminderDto;
import com.nova.learning.LearningDtos.ReminderListResponse;
import com.nova.learning.LearningDtos.UpdateReminderRequest;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Timezone-aware Reminders REST API (/api/v1/reminders). */
@RestController
@RequestMapping("/api/v1/reminders")
public class ReminderController {

    private final LearningCoreService learningService;

    public ReminderController(LearningCoreService learningService) {
        this.learningService = learningService;
    }

    @GetMapping
    public ReminderListResponse listReminders(
            Authentication authentication,
            @RequestParam(required = false) String status) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.listReminders(user.tenantId(), user.userId(), status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReminderDto createReminder(
            Authentication authentication, @Valid @RequestBody CreateReminderRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.createReminder(user.tenantId(), user.userId(), request);
    }

    @PatchMapping("/{reminderId}")
    public ReminderDto updateReminder(
            Authentication authentication,
            @PathVariable UUID reminderId,
            @Valid @RequestBody UpdateReminderRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return learningService.updateReminder(user.tenantId(), user.userId(), reminderId, request);
    }

    @DeleteMapping("/{reminderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReminder(Authentication authentication, @PathVariable UUID reminderId) {
        CurrentUser user = CurrentUser.from(authentication);
        learningService.deleteReminder(user.tenantId(), user.userId(), reminderId);
    }

    @PostMapping("/{reminderId}/notify")
    public Map<String, Integer> notifyRobot(
            Authentication authentication, @PathVariable UUID reminderId) {
        CurrentUser user = CurrentUser.from(authentication);
        int notified =
                learningService.notifyReminderToRobot(user.tenantId(), user.userId(), reminderId);
        return Map.of("notifiedRobots", notified);
    }
}
