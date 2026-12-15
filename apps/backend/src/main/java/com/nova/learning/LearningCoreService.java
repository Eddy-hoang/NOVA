package com.nova.learning;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.learning.LearningDtos.CreateReminderRequest;
import com.nova.learning.LearningDtos.PomodoroSessionDto;
import com.nova.learning.LearningDtos.PomodoroSessionListResponse;
import com.nova.learning.LearningDtos.PomodoroStatsDto;
import com.nova.learning.LearningDtos.ReminderDto;
import com.nova.learning.LearningDtos.ReminderListResponse;
import com.nova.learning.LearningDtos.StartPomodoroRequest;
import com.nova.learning.LearningDtos.UpdateReminderRequest;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages tenant- and user-isolated Reminders and Pomodoro focus sessions + real DB stats. */
@Service
public class LearningCoreService {

    private static final String DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";
    private static final String DEFAULT_POMODORO_TOPIC = "Focus Session";
    private static final int DEFAULT_FOCUS_MINUTES = 25;
    private static final int DEFAULT_BREAK_MINUTES = 5;
    private static final List<String> ACTIVE_POMODORO_STATUSES = List.of("RUNNING", "PAUSED");

    private final ReminderRepository reminderRepository;
    private final PomodoroSessionRepository pomodoroRepository;
    private final AuditService auditService;
    private final ObjectProvider<RobotLearningBridge> robotLearningBridge;

    public LearningCoreService(
            ReminderRepository reminderRepository,
            PomodoroSessionRepository pomodoroRepository,
            AuditService auditService) {
        this(reminderRepository, pomodoroRepository, auditService, null);
    }

    @Autowired
    public LearningCoreService(
            ReminderRepository reminderRepository,
            PomodoroSessionRepository pomodoroRepository,
            AuditService auditService,
            ObjectProvider<RobotLearningBridge> robotLearningBridge) {
        this.reminderRepository = reminderRepository;
        this.pomodoroRepository = pomodoroRepository;
        this.auditService = auditService;
        this.robotLearningBridge = robotLearningBridge;
    }

    // ==================== REMINDERS ====================

    @Transactional(readOnly = true)
    public ReminderListResponse listReminders(UUID tenantId, UUID userId, String statusFilter) {
        List<Reminder> rows;
        if (statusFilter != null && !statusFilter.isBlank()) {
            String normalized = statusFilter.trim().toUpperCase();
            rows =
                    reminderRepository.findByTenantIdAndUserIdAndStatusOrderByDueAtAsc(
                            tenantId, userId, normalized);
        } else {
            rows = reminderRepository.findByTenantIdAndUserIdOrderByDueAtAsc(tenantId, userId);
        }
        return new ReminderListResponse(rows.stream().map(LearningCoreService::toReminderDto).toList());
    }

    @Transactional
    public ReminderDto createReminder(
            UUID tenantId, UUID userId, CreateReminderRequest request) {
        return createReminder(
                tenantId,
                userId,
                request.title(),
                request.dueAt(),
                request.timezone(),
                request.recurrenceRule());
    }

    @Transactional
    public ReminderDto createReminder(
            UUID tenantId,
            UUID userId,
            String rawTitle,
            Instant dueAt,
            String rawTimezone,
            String rawRecurrenceRule) {
        if (rawTitle == null || rawTitle.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REMINDER",
                    "Invalid Reminder Title",
                    "validation-failed",
                    "Reminder title must not be blank.");
        }
        if (dueAt == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REMINDER",
                    "Invalid Reminder Due Time",
                    "validation-failed",
                    "Reminder dueAt timestamp is required.");
        }
        String timezone = validateTimezone(rawTimezone);
        String title = rawTitle.trim();
        String recurrence =
                rawRecurrenceRule != null && !rawRecurrenceRule.isBlank()
                        ? rawRecurrenceRule.trim()
                        : null;

        Reminder saved =
                reminderRepository.save(
                        new Reminder(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                title,
                                dueAt,
                                timezone,
                                recurrence,
                                Instant.now()));

        auditService.record(
                tenantId,
                userId,
                "USER",
                "REMINDER_CREATED",
                "REMINDER",
                saved.getId(),
                "SUCCESS",
                Map.of("title", title, "dueAt", dueAt.toString(), "timezone", timezone));
        return toReminderDto(saved);
    }

    @Transactional
    public ReminderDto updateReminder(
            UUID tenantId, UUID userId, UUID reminderId, UpdateReminderRequest request) {
        Reminder reminder = requireOwnedReminder(tenantId, userId, reminderId, "REMINDER_UPDATE");
        if (request.title() != null && !request.title().isBlank()) {
            reminder.setTitle(request.title().trim());
        }
        if (request.dueAt() != null) {
            reminder.setDueAt(request.dueAt());
        }
        if (request.timezone() != null && !request.timezone().isBlank()) {
            reminder.setTimezone(validateTimezone(request.timezone()));
        }
        if (request.recurrenceRule() != null) {
            reminder.setRecurrenceRule(
                    request.recurrenceRule().isBlank() ? null : request.recurrenceRule().trim());
        }
        if (request.status() != null && !request.status().isBlank()) {
            String nextStatus = request.status().trim();
            reminder.setStatus(nextStatus);
            if ("COMPLETED".equals(nextStatus)) {
                if (reminder.getCompletedAt() == null) {
                    reminder.setCompletedAt(Instant.now());
                }
            } else {
                reminder.setCompletedAt(null);
            }
        }
        Reminder saved = reminderRepository.save(reminder);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "REMINDER_UPDATED",
                "REMINDER",
                saved.getId(),
                "SUCCESS",
                Map.of("status", saved.getStatus()));
        return toReminderDto(saved);
    }

    @Transactional
    public void deleteReminder(UUID tenantId, UUID userId, UUID reminderId) {
        Reminder reminder = requireOwnedReminder(tenantId, userId, reminderId, "REMINDER_DELETE");
        reminderRepository.delete(reminder);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "REMINDER_DELETED",
                "REMINDER",
                reminderId,
                "SUCCESS",
                Map.of("title", reminder.getTitle()));
    }

    @Transactional(readOnly = true)
    public int notifyReminderToRobot(UUID tenantId, UUID userId, UUID reminderId) {
        Reminder reminder = requireOwnedReminder(tenantId, userId, reminderId, "REMINDER_NOTIFY");
        RobotLearningBridge bridge =
                robotLearningBridge != null ? robotLearningBridge.getIfAvailable() : null;
        if (bridge == null) {
            return 0;
        }
        return bridge.pushReminderNotification(tenantId, "REMINDER", reminder.getTitle(), 8000);
    }

    // ==================== POMODORO ====================

    @Transactional(readOnly = true)
    public PomodoroSessionListResponse listPomodoroSessions(UUID tenantId, UUID userId) {
        List<PomodoroSessionDto> items =
                pomodoroRepository
                        .findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId)
                        .stream()
                        .map(LearningCoreService::toPomodoroDto)
                        .toList();
        return new PomodoroSessionListResponse(items);
    }

    @Transactional
    public PomodoroSessionDto startPomodoro(
            UUID tenantId, UUID userId, StartPomodoroRequest request) {
        String topic =
                request != null && request.topic() != null && !request.topic().isBlank()
                        ? request.topic().trim()
                        : DEFAULT_POMODORO_TOPIC;
        int focusMinutes =
                request != null && request.focusMinutes() != null
                        ? request.focusMinutes()
                        : DEFAULT_FOCUS_MINUTES;
        int breakMinutes =
                request != null && request.breakMinutes() != null
                        ? request.breakMinutes()
                        : DEFAULT_BREAK_MINUTES;
        return startPomodoro(tenantId, userId, topic, focusMinutes, breakMinutes);
    }

    @Transactional
    public PomodoroSessionDto startPomodoro(
            UUID tenantId, UUID userId, String rawTopic, int focusMinutes, int breakMinutes) {
        if (focusMinutes < 1 || focusMinutes > 180) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_POMODORO_DURATION",
                    "Invalid Focus Duration",
                    "validation-failed",
                    "focusMinutes must be between 1 and 180.");
        }
        if (breakMinutes < 1 || breakMinutes > 60) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_POMODORO_DURATION",
                    "Invalid Break Duration",
                    "validation-failed",
                    "breakMinutes must be between 1 and 60.");
        }
        String topic =
                rawTopic != null && !rawTopic.isBlank() ? rawTopic.trim() : DEFAULT_POMODORO_TOPIC;
        PomodoroSession saved =
                pomodoroRepository.save(
                        new PomodoroSession(
                                UUID.randomUUID(),
                                tenantId,
                                userId,
                                topic,
                                focusMinutes,
                                breakMinutes,
                                Instant.now()));
        auditService.record(
                tenantId,
                userId,
                "USER",
                "POMODORO_STARTED",
                "POMODORO_SESSION",
                saved.getId(),
                "SUCCESS",
                Map.of(
                        "topic", topic,
                        "focusMinutes", focusMinutes,
                        "breakMinutes", breakMinutes));
        pushPomodoroState(saved);
        return toPomodoroDto(saved);
    }

    @Transactional
    public PomodoroSessionDto pausePomodoro(UUID tenantId, UUID userId, UUID sessionId) {
        PomodoroSession session =
                requireOwnedPomodoro(tenantId, userId, sessionId, "POMODORO_PAUSE");
        if (!"RUNNING".equals(session.getStatus())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_POMODORO_STATE",
                    "Invalid Pomodoro State",
                    "conflict",
                    "Only a RUNNING Pomodoro session can be paused.");
        }
        Instant now = Instant.now();
        int deltaSeconds = computeElapsedSeconds(session.getStartedAt(), now);
        session.markPaused(deltaSeconds, now);
        PomodoroSession saved = pomodoroRepository.save(session);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "POMODORO_PAUSED",
                "POMODORO_SESSION",
                saved.getId(),
                "SUCCESS",
                Map.of("completedFocusSeconds", saved.getCompletedFocusSeconds()));
        pushPomodoroState(saved);
        return toPomodoroDto(saved);
    }

    @Transactional
    public PomodoroSessionDto resumePomodoro(UUID tenantId, UUID userId, UUID sessionId) {
        PomodoroSession session =
                requireOwnedPomodoro(tenantId, userId, sessionId, "POMODORO_RESUME");
        if (!"PAUSED".equals(session.getStatus())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_POMODORO_STATE",
                    "Invalid Pomodoro State",
                    "conflict",
                    "Only a PAUSED Pomodoro session can be resumed.");
        }
        session.markResumed(Instant.now());
        PomodoroSession saved = pomodoroRepository.save(session);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "POMODORO_RESUMED",
                "POMODORO_SESSION",
                saved.getId(),
                "SUCCESS",
                Map.of("topic", saved.getTopic()));
        pushPomodoroState(saved);
        return toPomodoroDto(saved);
    }

    @Transactional
    public PomodoroSessionDto stopPomodoro(
            UUID tenantId, UUID userId, UUID sessionId, boolean completed) {
        PomodoroSession session =
                requireOwnedPomodoro(tenantId, userId, sessionId, "POMODORO_STOP");
        return doStopPomodoro(tenantId, userId, session, completed);
    }

    @Transactional
    public PomodoroSessionDto stopLatestActivePomodoro(
            UUID tenantId, UUID userId, boolean completed) {
        PomodoroSession session =
                pomodoroRepository
                        .findFirstByTenantIdAndUserIdAndStatusInOrderByCreatedAtDesc(
                                tenantId, userId, ACTIVE_POMODORO_STATUSES)
                        .orElseThrow(
                                () ->
                                        new ApiException(
                                                HttpStatus.NOT_FOUND,
                                                "NO_ACTIVE_POMODORO",
                                                "No Active Pomodoro Session",
                                                "not-found",
                                                "No active RUNNING or PAUSED Pomodoro session was found."));
        return doStopPomodoro(tenantId, userId, session, completed);
    }

    @Transactional(readOnly = true)
    public PomodoroStatsDto getPomodoroStats(UUID tenantId, UUID userId) {
        long total = pomodoroRepository.countByTenantIdAndUserId(tenantId, userId);
        long completed =
                pomodoroRepository.countByTenantIdAndUserIdAndStatus(tenantId, userId, "COMPLETED");
        long cancelled =
                pomodoroRepository.countByTenantIdAndUserIdAndStatus(tenantId, userId, "CANCELLED");
        long active =
                pomodoroRepository.countByTenantIdAndUserIdAndStatusIn(
                        tenantId, userId, ACTIVE_POMODORO_STATUSES);
        long totalFocusSeconds = pomodoroRepository.sumCompletedFocusSeconds(tenantId, userId);
        double totalFocusMinutes = Math.round((totalFocusSeconds / 60.0) * 100.0) / 100.0;
        return new PomodoroStatsDto(
                total, completed, cancelled, active, totalFocusSeconds, totalFocusMinutes);
    }

    private PomodoroSessionDto doStopPomodoro(
            UUID tenantId, UUID userId, PomodoroSession session, boolean completed) {
        if ("COMPLETED".equals(session.getStatus()) || "CANCELLED".equals(session.getStatus())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_POMODORO_STATE",
                    "Pomodoro Already Ended",
                    "conflict",
                    "This Pomodoro session has already ended.");
        }
        Instant now = Instant.now();
        int addedSeconds =
                "RUNNING".equals(session.getStatus())
                        ? computeElapsedSeconds(session.getStartedAt(), now)
                        : 0;
        session.markStopped(addedSeconds, completed, now);
        PomodoroSession saved = pomodoroRepository.save(session);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "POMODORO_STOPPED",
                "POMODORO_SESSION",
                saved.getId(),
                saved.getStatus(),
                Map.of("completedFocusSeconds", saved.getCompletedFocusSeconds()));
        pushPomodoroState(saved);
        return toPomodoroDto(saved);
    }

    @Transactional(readOnly = true)
    public int syncPomodoroToRobot(UUID tenantId, UUID userId, UUID sessionId) {
        PomodoroSession session =
                requireOwnedPomodoro(tenantId, userId, sessionId, "POMODORO_SYNC");
        return pushPomodoroState(session);
    }

    private int pushPomodoroState(PomodoroSession session) {
        RobotLearningBridge bridge =
                robotLearningBridge != null ? robotLearningBridge.getIfAvailable() : null;
        if (bridge == null) {
            return 0;
        }
        int totalSec = Math.max(1, session.getFocusMinutes() * 60);
        int remainingSec = 0;
        if ("RUNNING".equals(session.getStatus())) {
            int elapsed =
                    session.getCompletedFocusSeconds()
                            + computeElapsedSeconds(session.getStartedAt(), Instant.now());
            remainingSec = Math.max(0, totalSec - elapsed);
        } else if ("PAUSED".equals(session.getStatus())) {
            remainingSec = Math.max(0, totalSec - session.getCompletedFocusSeconds());
        }
        return bridge.pushPomodoroToRobots(
                session.getTenantId(),
                session.getStatus(),
                remainingSec,
                totalSec,
                session.getTopic());
    }

    private Reminder requireOwnedReminder(
            UUID tenantId, UUID userId, UUID reminderId, String action) {
        Optional<Reminder> owned =
                reminderRepository.findByIdAndTenantIdAndUserId(reminderId, tenantId, userId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (reminderRepository.existsById(reminderId)) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    "REMINDER",
                    reminderId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_or_user_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "REMINDER_FORBIDDEN",
                    "Forbidden Reminder Access",
                    "forbidden",
                    "You do not have permission to access this reminder.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "REMINDER_NOT_FOUND",
                "Reminder Not Found",
                "not-found",
                "Reminder was not found.");
    }

    private PomodoroSession requireOwnedPomodoro(
            UUID tenantId, UUID userId, UUID sessionId, String action) {
        Optional<PomodoroSession> owned =
                pomodoroRepository.findByIdAndTenantIdAndUserId(sessionId, tenantId, userId);
        if (owned.isPresent()) {
            return owned.get();
        }
        if (pomodoroRepository.existsById(sessionId)) {
            auditService.recordIsolated(
                    tenantId,
                    userId,
                    "USER",
                    action,
                    "POMODORO_SESSION",
                    sessionId,
                    "DENIED",
                    Map.of("reason", "cross_tenant_or_user_access"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "POMODORO_FORBIDDEN",
                    "Forbidden Pomodoro Access",
                    "forbidden",
                    "You do not have permission to access this Pomodoro session.");
        }
        throw new ApiException(
                HttpStatus.NOT_FOUND,
                "POMODORO_NOT_FOUND",
                "Pomodoro Session Not Found",
                "not-found",
                "Pomodoro session was not found.");
    }

    private static String validateTimezone(String rawTimezone) {
        String tz =
                rawTimezone != null && !rawTimezone.isBlank()
                        ? rawTimezone.trim()
                        : DEFAULT_TIMEZONE;
        try {
            return ZoneId.of(tz).getId();
        } catch (DateTimeException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIMEZONE",
                    "Invalid IANA Timezone",
                    "validation-failed",
                    "Timezone must be a valid IANA zone identifier (e.g. Asia/Ho_Chi_Minh, UTC).");
        }
    }

    private static int computeElapsedSeconds(Instant from, Instant to) {
        if (from == null || to == null || to.isBefore(from)) {
            return 0;
        }
        long seconds = Duration.between(from, to).getSeconds();
        return (int) Math.min(seconds, Integer.MAX_VALUE);
    }

    private static ReminderDto toReminderDto(Reminder r) {
        return new ReminderDto(
                r.getId(),
                r.getTitle(),
                r.getDueAt(),
                r.getTimezone(),
                r.getRecurrenceRule(),
                r.getStatus(),
                r.getCompletedAt(),
                r.getCreatedAt());
    }

    private static PomodoroSessionDto toPomodoroDto(PomodoroSession p) {
        return new PomodoroSessionDto(
                p.getId(),
                p.getTopic(),
                p.getFocusMinutes(),
                p.getBreakMinutes(),
                p.getStatus(),
                p.getStartedAt(),
                p.getPausedAt(),
                p.getEndedAt(),
                p.getCompletedFocusSeconds(),
                p.getCreatedAt());
    }
}
