package com.nova.realtime;

import com.nova.robot.RobotCommandPushGateway;
import com.nova.robot.RobotService;
import com.nova.robot.RobotService.RobotAuthContext;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * WebSocket handler for robot devices (/ws/robot) using Bearer deviceToken auth.
 * Handles lifecycle (ONLINE/OFFLINE), HEARTBEAT, ACK messages, and command push.
 */
@Component
public class RobotWebSocketHandler extends TextWebSocketHandler
        implements RobotCommandPushGateway {

    private static final int MAX_TEXT_BYTES = 16 * 1024;
    private final RobotService robotService;
    private final ObjectMapper objectMapper;
    private final Map<UUID, WebSocketSession> activeByRobotId = new ConcurrentHashMap<>();
    private final Map<String, RobotAuthContext> contextBySessionId = new ConcurrentHashMap<>();

    public RobotWebSocketHandler(RobotService robotService, ObjectMapper objectMapper) {
        this.robotService = robotService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        session.setTextMessageSizeLimit(MAX_TEXT_BYTES);
        String token = extractBearerToken(session);
        if (token == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Missing device token"));
            return;
        }
        Optional<RobotAuthContext> authOpt = robotService.authenticateDeviceToken(token);
        if (authOpt.isEmpty()) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid device token"));
            return;
        }
        RobotAuthContext ctx = authOpt.get();
        activeByRobotId.put(ctx.robotId(), session);
        contextBySessionId.put(session.getId(), ctx);
        robotService.markOnline(ctx.tenantId(), ctx.robotId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message)
            throws Exception {
        RobotAuthContext ctx = contextBySessionId.get(session.getId());
        if (ctx == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        JsonNode node = objectMapper.readTree(message.getPayload());
        String type = node.hasNonNull("type") ? node.get("type").asText() : "";
        if ("HEARTBEAT".equals(type)) {
            String state = node.hasNonNull("state") ? node.get("state").asText() : "IDLE";
            robotService.recordHeartbeat(ctx.tenantId(), ctx.robotId(), state);
        } else if (node.hasNonNull("commandId") && node.hasNonNull("status")) {
            robotService.recordAck(
                    ctx.tenantId(),
                    ctx.robotId(),
                    node.get("commandId").asText(),
                    node.get("status").asText());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        RobotAuthContext ctx = contextBySessionId.remove(session.getId());
        if (ctx != null && activeByRobotId.remove(ctx.robotId(), session)) {
            robotService.markOffline(ctx.tenantId(), ctx.robotId());
        }
    }

    @Override
    public boolean hasActiveSession(UUID robotId) {
        WebSocketSession session = activeByRobotId.get(robotId);
        return session != null && session.isOpen();
    }

    @Override
    public void closeSession(UUID robotId, String reason) {
        WebSocketSession session = activeByRobotId.remove(robotId);
        if (session != null) {
            contextBySessionId.remove(session.getId());
            if (session.isOpen()) {
                try {
                    session.close(CloseStatus.GOING_AWAY.withReason(reason));
                } catch (IOException ignored) {
                }
            }
        }
    }

    @Override
    public boolean sendCommand(
            UUID robotId, UUID commandId, String action, Map<String, Object> parameters) {
        WebSocketSession session = activeByRobotId.get(robotId);
        if (session == null || !session.isOpen()) {
            return false;
        }
        try {
            String json =
                    objectMapper.writeValueAsString(
                            Map.of(
                                    "commandId", commandId.toString(),
                                    "action", action,
                                    "parameters", parameters != null ? parameters : Map.of()));
            synchronized (session) {
                session.sendMessage(new TextMessage(json));
            }
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    private static String extractBearerToken(WebSocketSession session) {
        String deviceHeader = session.getHandshakeHeaders().getFirst("X-Device-Token");
        if (deviceHeader != null && !deviceHeader.isBlank()) {
            return deviceHeader.trim();
        }
        String auth = session.getHandshakeHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return null;
    }
}
