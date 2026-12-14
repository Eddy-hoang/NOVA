package com.nova.robot;

import java.util.Map;
import java.util.UUID;

/** Outbound push contract implemented by com.nova.realtime.RobotWebSocketHandler. */
public interface RobotCommandPushGateway {
    boolean sendCommand(UUID robotId, UUID commandId, String action, Map<String, Object> parameters);

    default boolean hasActiveSession(UUID robotId) {
        return false;
    }

    default void closeSession(UUID robotId, String reason) {}
}
