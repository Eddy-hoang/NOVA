package com.nova.iot;

import java.util.UUID;

/** Outbound MQTT command publisher implemented by com.nova.integration.mqtt. */
public interface MqttCommandPublisher {
    void publishDeviceCommand(UUID tenantId, UUID deviceId, String payloadJson);
}
