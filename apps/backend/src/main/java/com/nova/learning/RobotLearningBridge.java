package com.nova.learning;

import com.nova.robot.Robot;
import com.nova.robot.RobotCommandPushGateway;
import com.nova.robot.RobotRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Pushes real-time Pomodoro countdown states and Reminder notifications to
 * WebSocket-connected NOVA robots owned by the tenant.
 */
@Service
public class RobotLearningBridge {

    private static final Logger log = LoggerFactory.getLogger(RobotLearningBridge.class);
    private static final long DUE_LOOKBACK_SECONDS = 300L;
    private static final long NOTIFY_CACHE_TTL_SECONDS = 600L;

    private final RobotRepository robotRepository;
    private final ReminderRepository reminderRepository;
    private final ObjectProvider<RobotCommandPushGateway> commandPushGateway;
    private final Map<String, Instant> notifiedDueKeys = new ConcurrentHashMap<>();

    public RobotLearningBridge(
            RobotRepository robotRepository,
            ReminderRepository reminderRepository,
            ObjectProvider<RobotCommandPushGateway> commandPushGateway) {
        this.robotRepository = robotRepository;
        this.reminderRepository = reminderRepository;
        this.commandPushGateway = commandPushGateway;
    }

    public int pushPomodoroToRobots(
            UUID tenantId,
            String status,
            int remainingSeconds,
            int totalSeconds,
            String topic) {
        Map<String, Object> params = new HashMap<>();
        params.put("status", status);
        params.put("remainingSeconds", Math.max(0, remainingSeconds));
        params.put("totalSeconds", Math.max(0, totalSeconds));
        params.put("topic", topic != null ? topic : "Focus Session");
        return broadcastToTenantRobots(tenantId, "SHOW_POMODORO", params);
    }

    public int pushReminderNotification(
            UUID tenantId, String kind, String title, int durationMs) {
        Map<String, Object> params = new HashMap<>();
        params.put("kind", kind != null ? kind : "REMINDER");
        params.put("title", title != null ? title : "Reminder");
        params.put("durationMs", Math.max(2000, Math.min(durationMs, 30000)));
        return broadcastToTenantRobots(tenantId, "NOTIFY", params);
    }

    @Scheduled(fixedDelayString = "${nova.reminders.check-interval-ms:15000}")
    public void checkDueReminders() {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(NOTIFY_CACHE_TTL_SECONDS);
        notifiedDueKeys.entrySet().removeIf(entry -> entry.getValue().isBefore(cutoff));

        List<Reminder> due =
                reminderRepository.findByStatusAndDueAtBetween(
                        "PENDING", now.minusSeconds(DUE_LOOKBACK_SECONDS), now);
        for (Reminder reminder : due) {
            String key = reminder.getId() + ":" + reminder.getDueAt();
            if (notifiedDueKeys.putIfAbsent(key, now) == null) {
                int sent =
                        pushReminderNotification(
                                reminder.getTenantId(), "REMINDER", reminder.getTitle(), 8000);
                if (sent > 0) {
                    log.info(
                            "Pushed due reminder {} ('{}') to {} online robot(s)",
                            reminder.getId(),
                            reminder.getTitle(),
                            sent);
                }
            }
        }
    }

    private int broadcastToTenantRobots(
            UUID tenantId, String action, Map<String, Object> parameters) {
        RobotCommandPushGateway gateway = commandPushGateway.getIfAvailable();
        if (gateway == null) {
            return 0;
        }
        List<Robot> robots = robotRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId);
        int sentCount = 0;
        for (Robot robot : robots) {
            if (!"ONLINE".equals(robot.getStatus()) || !gateway.hasActiveSession(robot.getId())) {
                continue;
            }
            if (gateway.sendCommand(robot.getId(), UUID.randomUUID(), action, parameters)) {
                sentCount++;
            }
        }
        return sentCount;
    }
}
