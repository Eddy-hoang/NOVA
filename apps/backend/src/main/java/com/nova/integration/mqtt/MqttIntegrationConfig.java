package com.nova.integration.mqtt;

import com.nova.iot.IotDeviceService;
import com.nova.iot.MqttCommandPublisher;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.config.EnableIntegration;
import org.springframework.integration.core.MessageProducer;
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.DefaultPahoMessageConverter;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.support.MessageBuilder;

/**
 * Spring Integration MQTT configuration connecting exclusively as nova_backend_svc.
 * Publishes non-retained QoS 1 commands and routes inbound ack/state/telemetry/lwt topics.
 */
@Configuration
@EnableIntegration
@EnableConfigurationProperties(MqttProperties.class)
@ConditionalOnProperty(prefix = "nova.mqtt", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MqttIntegrationConfig {

    private static final Pattern TOPIC_PATTERN =
            Pattern.compile("^nova/([^/]+)/devices/([^/]+)/(ack|state|telemetry|lwt)$");

    @Bean
    public MqttPahoClientFactory mqttClientFactory(MqttProperties props) {
        DefaultMqttPahoClientFactory factory = new DefaultMqttPahoClientFactory();
        MqttConnectOptions options = new MqttConnectOptions();
        options.setServerURIs(new String[] {props.getBrokerUri()});
        if (props.getUsername() != null && !props.getUsername().isBlank()) {
            options.setUserName(props.getUsername());
        }
        if (props.getPassword() != null) {
            options.setPassword(props.getPassword().toCharArray());
        }
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(10);
        factory.setConnectionOptions(options);
        return factory;
    }

    @Bean
    public MessageChannel mqttInboundChannel() {
        return new DirectChannel();
    }

    @Bean
    public MessageChannel mqttOutboundChannel() {
        return new DirectChannel();
    }

    @Bean
    public MessageProducer mqttInboundAdapter(
            MqttPahoClientFactory clientFactory, MqttProperties props) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter(
                        props.getClientId() + "-in-" + UUID.randomUUID().toString().substring(0, 6),
                        clientFactory,
                        "nova/+/devices/+/ack",
                        "nova/+/devices/+/state",
                        "nova/+/devices/+/telemetry",
                        "nova/+/devices/+/lwt");
        adapter.setCompletionTimeout(5000);
        adapter.setConverter(new DefaultPahoMessageConverter());
        adapter.setQos(1);
        adapter.setOutputChannel(mqttInboundChannel());
        return adapter;
    }

    @Bean
    @ServiceActivator(inputChannel = "mqttOutboundChannel")
    public MessageHandler mqttOutboundHandler(
            MqttPahoClientFactory clientFactory, MqttProperties props) {
        MqttPahoMessageHandler handler =
                new MqttPahoMessageHandler(
                        props.getClientId() + "-out-" + UUID.randomUUID().toString().substring(0, 6),
                        clientFactory);
        handler.setAsync(true);
        handler.setDefaultQos(1);
        // Commands MUST NOT be retained so offline devices never execute stale commands on reconnect
        handler.setDefaultRetained(false);
        return handler;
    }

    @Bean
    public MqttCommandPublisher mqttCommandPublisher(MessageChannel mqttOutboundChannel) {
        return (tenantId, deviceId, payloadJson) -> {
            String topic = String.format("nova/%s/devices/%s/command", tenantId, deviceId);
            mqttOutboundChannel.send(
                    MessageBuilder.withPayload(payloadJson)
                            .setHeader(MqttHeaders.TOPIC, topic)
                            .setHeader(MqttHeaders.QOS, 1)
                            .setHeader(MqttHeaders.RETAINED, false)
                            .build());
        };
    }

    @Bean
    @ServiceActivator(inputChannel = "mqttInboundChannel")
    public MessageHandler mqttInboundRouter(IotDeviceService iotDeviceService) {
        return message -> {
            Object topicObj = message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC);
            if (topicObj == null) {
                return;
            }
            Matcher matcher = TOPIC_PATTERN.matcher(topicObj.toString());
            if (!matcher.matches()) {
                return;
            }
            try {
                UUID tenantId = UUID.fromString(matcher.group(1));
                UUID deviceId = UUID.fromString(matcher.group(2));
                String channel = matcher.group(3);
                String payload = String.valueOf(message.getPayload());
                switch (channel) {
                    case "ack" -> iotDeviceService.handleMqttAck(tenantId, deviceId, payload);
                    case "state" -> iotDeviceService.handleMqttState(tenantId, deviceId, payload);
                    case "telemetry" -> iotDeviceService.handleMqttTelemetry(tenantId, deviceId, payload);
                    case "lwt" -> iotDeviceService.handleMqttLwt(tenantId, deviceId);
                    default -> {}
                }
            } catch (IllegalArgumentException ignored) {
            }
        };
    }
}
