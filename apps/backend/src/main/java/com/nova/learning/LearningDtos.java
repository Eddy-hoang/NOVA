package com.nova.learning;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTOs for Learning Core (Reminders & Pomodoro). */
public final class LearningDtos {

    private LearningDtos() {}

    // --- Reminders ---

    public record CreateReminderRequest(
            @NotBlank @Size(min = 1, max = 200) String title,
            @NotNull Instant dueAt,
            @Size(max = 64) String timezone,
            @Size(max = 120) String recurrenceRule) {}

    public record UpdateReminderRequest(
            @Size(min = 1, max = 200) String title,
            Instant dueAt,
            @Size(max = 64) String timezone,
            @Size(max = 120) String recurrenceRule,
            @Pattern(regexp = "PENDING|COMPLETED|CANCELLED") String status) {}

    public record ReminderDto(
            UUID id,
            String title,
            Instant dueAt,
            String timezone,
            String recurrenceRule,
            String status,
            Instant completedAt,
            Instant createdAt) {}

    public record ReminderListResponse(List<ReminderDto> items) {}

    // --- Pomodoro ---

    public record StartPomodoroRequest(
            @Size(max = 160) String topic,
            @Min(1) @Max(180) Integer focusMinutes,
            @Min(1) @Max(60) Integer breakMinutes) {}

    public record StopPomodoroRequest(Boolean completed) {}

    public record PomodoroSessionDto(
            UUID id,
            String topic,
            int focusMinutes,
            int breakMinutes,
            String status,
            Instant startedAt,
            Instant pausedAt,
            Instant endedAt,
            int completedFocusSeconds,
            Instant createdAt) {}

    public record PomodoroSessionListResponse(List<PomodoroSessionDto> items) {}

    public record PomodoroStatsDto(
            long totalSessions,
            long completedSessions,
            long cancelledSessions,
            long activeSessions,
            long totalFocusSeconds,
            double totalFocusMinutes) {}
}
