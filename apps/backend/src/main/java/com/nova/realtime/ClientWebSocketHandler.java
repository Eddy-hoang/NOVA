package com.nova.realtime;

import com.nova.common.TenantRealtimeEvent;
import com.nova.security.JwtService;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

/**
 * Tenant-isolated WebSocket endpoint (/ws/client) for Web/Mobile realtime notifications.
 * Never broadcasts one tenant's events to another tenant's sessions.
 */
@Component
public class ClientWebSocketHandler extends TextWebSocketHandler {

    private static final int MAX_TEXT_BYTES = 8 * 1024;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final Map<UUID, Set<WebSocketSession>> sessionsByTenant = new ConcurrentHashMap<>();
    private final Map<String, UUID> tenantBySessionId = new ConcurrentHashMap<>();

    public ClientWebSocketHandler(JwtService jwtService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        session.setTextMessageSizeLimit(MAX_TEXT_BYTES);
        String token = extractJwt(session);
        if (token == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Missing user JWT"));
            return;
        }
        try {
            Jwt jwt = jwtService.decode(token);
            UUID tenantId = UUID.fromString(jwt.getClaimAsString("tenantId"));
            sessionsByTenant
                    .computeIfAbsent(tenantId, k -> ConcurrentHashMap.newKeySet())
                    .add(session);
            tenantBySessionId.put(session.getId(), tenantId);
        } catch (Exception ex) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid user JWT"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID tenantId = tenantBySessionId.remove(session.getId());
        if (tenantId != null) {
            Set<WebSocketSession> set = sessionsByTenant.get(tenantId);
            if (set != null) {
                set.remove(session);
            }
        }
    }

    // Clients refetch immediately, so the new state must already be visible.
    @TransactionalEventListener(fallbackExecution = true)
    public void onTenantEvent(TenantRealtimeEvent event) {
        Set<WebSocketSession> sessions = sessionsByTenant.get(event.tenantId());
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        String json;
        try {
            json =
                    objectMapper.writeValueAsString(
                            Map.of(
                                    "version", "1.0",
                                    "eventId", UUID.randomUUID().toString(),
                                    "eventType", event.eventType(),
                                    "tenantId", event.tenantId().toString(),
                                    "occurredAt", Instant.now().toString(),
                                    "payload", event.payload()));
        } catch (Exception ex) {
            return;
        }
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession s : sessions) {
            if (s.isOpen()) {
                try {
                    synchronized (s) {
                        s.sendMessage(msg);
                    }
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String extractJwt(WebSocketSession session) {
        String auth = session.getHandshakeHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        URI uri = session.getUri();
        if (uri != null && uri.getQuery() != null) {
            for (String part : uri.getQuery().split("&")) {
                if (part.startsWith("token=")) {
                    return part.substring(6);
                }
            }
        }
        return null;
    }
}
