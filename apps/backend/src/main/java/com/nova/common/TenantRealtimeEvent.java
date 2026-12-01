package com.nova.common;

import java.util.Map;
import java.util.UUID;

/** Spring ApplicationEvent for tenant-scoped WebSocket notifications (avoids circular deps). */
public record TenantRealtimeEvent(UUID tenantId, String eventType, Map<String, Object> payload) {}
