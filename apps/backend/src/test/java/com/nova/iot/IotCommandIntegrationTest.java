package com.nova.iot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class IotCommandIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_iot_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    static final List<String> PUBLISHED_COMMANDS = new ArrayList<>();

    @TestConfiguration
    static class StubMqttConfig {
        @Bean
        MqttCommandPublisher mqttCommandPublisher() {
            return (tenantId, deviceId, payloadJson) ->
                    PUBLISHED_COMMANDS.add(tenantId + "|" + deviceId + "|" + payloadJson);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String b64Secret =
                Base64.getEncoder()
                        .encodeToString(
                                "1234567890abcdef1234567890abcdef".getBytes(StandardCharsets.UTF_8));
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "?currentSchema=core");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("nova.security.jwt.secret-base64", () -> b64Secret);
        registry.add("nova.mqtt.enabled", () -> "false");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private IotDeviceService iotDeviceService;
    @Autowired private IotDeviceRepository deviceRepository;
    @Autowired private TelemetryRepository telemetryRepository;

    private record UserTokens(String accessToken, UUID tenantId) {}

    private UserTokens register(String email) throws Exception {
        MvcResult reg =
                mockMvc.perform(
                                post("/api/v1/auth/register")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"email\":\""
                                                        + email
                                                        + "\",\"password\":\"StrongPass123!\",\"displayName\":\"Owner\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        String token =
                objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();
        MvcResult me =
                mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn();
        UUID tenantId =
                UUID.fromString(
                        objectMapper.readTree(me.getResponse().getContentAsString()).get("tenantId").asText());
        return new UserTokens(token, tenantId);
    }

    @Test
    void idempotentCommandCrossTenantForbiddenAckTelemetryAndLwt() throws Exception {
        PUBLISHED_COMMANDS.clear();
        UserTokens owner = register("iot-owner@nova.local");
        UserTokens attacker = register("iot-attacker@nova.local");

        // 1. Register device
        MvcResult devRes =
                mockMvc.perform(
                                post("/api/v1/devices")
                                        .header("Authorization", "Bearer " + owner.accessToken())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"deviceCode":"IoT-SIM-001","name":"Study Light","deviceType":"LIGHT","roomName":"Desk"}
                                                """))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.deviceCode").value("IoT-SIM-001"))
                        .andReturn();
        UUID deviceId =
                UUID.fromString(
                        objectMapper.readTree(devRes.getResponse().getContentAsString()).get("id").asText());

        // 2. Duplicate deviceCode in same tenant -> 409
        mockMvc.perform(
                        post("/api/v1/devices")
                                .header("Authorization", "Bearer " + owner.accessToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"deviceCode":"IoT-SIM-001","name":"Dup Light","deviceType":"LIGHT"}
                                        """))
                .andExpect(status().isConflict());

        // 3. Cross-tenant attacker gets 403 Forbidden (IDOR isolation)
        UUID attackerIdemKey = UUID.randomUUID();
        mockMvc.perform(
                        post("/api/v1/devices/" + deviceId + "/commands")
                                .header("Authorization", "Bearer " + attacker.accessToken())
                                .header("X-Idempotency-Key", attackerIdemKey.toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"action\":\"TURN_ON\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("IOT_FORBIDDEN"));
        assertThat(PUBLISHED_COMMANDS).isEmpty();

        // 4. Owner sends TURN_ON twice with same X-Idempotency-Key -> publishes ONCE
        UUID idemKey = UUID.randomUUID();
        MvcResult cmdRes1 =
                mockMvc.perform(
                                post("/api/v1/devices/" + deviceId + "/commands")
                                        .header("Authorization", "Bearer " + owner.accessToken())
                                        .header("X-Idempotency-Key", idemKey.toString())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"action\":\"TURN_ON\"}"))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.status").value("PENDING_ACK"))
                        .andReturn();
        JsonNode cmdJson = objectMapper.readTree(cmdRes1.getResponse().getContentAsString());
        UUID commandId = UUID.fromString(cmdJson.get("commandId").asText());

        mockMvc.perform(
                        post("/api/v1/devices/" + deviceId + "/commands")
                                .header("Authorization", "Bearer " + owner.accessToken())
                                .header("X-Idempotency-Key", idemKey.toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"action\":\"TURN_ON\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.commandId").value(commandId.toString()));
        assertThat(PUBLISHED_COMMANDS).hasSize(1);

        // 5. Wrong-device ACK is rejected
        boolean badAck =
                iotDeviceService.handleMqttAck(
                        owner.tenantId(),
                        deviceId,
                        "{\"version\":\"1.0\",\"commandId\":\""
                                + commandId
                                + "\",\"deviceId\":\""
                                + UUID.randomUUID()
                                + "\",\"status\":\"SUCCESS\"}");
        assertThat(badAck).isFalse();

        // 6. Valid ACK marks ACKNOWLEDGED and updates device state ONLINE + power=ON
        boolean okAck =
                iotDeviceService.handleMqttAck(
                        owner.tenantId(),
                        deviceId,
                        "{\"version\":\"1.0\",\"commandId\":\""
                                + commandId
                                + "\",\"deviceId\":\""
                                + deviceId
                                + "\",\"status\":\"SUCCESS\",\"resultingState\":{\"power\":\"ON\",\"brightness\":80}}");
        assertThat(okAck).isTrue();

        mockMvc.perform(
                        get("/api/v1/devices/" + deviceId + "/commands/" + commandId)
                                .header("Authorization", "Bearer " + owner.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        IotDevice updated = deviceRepository.findById(deviceId).orElseThrow();
        assertThat(updated.getConnectivityStatus()).isEqualTo("ONLINE");
        assertThat(objectMapper.readTree(updated.getCurrentState()).get("power").asText())
                .isEqualTo("ON");

        // 7. Telemetry ingestion & LWT offline transition
        iotDeviceService.handleMqttTelemetry(
                owner.tenantId(),
                deviceId,
                "{\"version\":\"1.0\",\"deviceId\":\""
                        + deviceId
                        + "\",\"rssiDbm\":-54,\"metrics\":{\"temperatureC\":27.2},\"recordedAt\":\""
                        + Instant.now()
                        + "\"}");
        assertThat(
                        telemetryRepository.findTop20ByTenantIdAndDeviceIdOrderByRecordedAtDesc(
                                owner.tenantId(), deviceId))
                .hasSize(1);

        mockMvc.perform(get("/api/v1/devices/" + deviceId + "/telemetry")
                        .header("Authorization", "Bearer " + owner.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].metrics.temperatureC").value(27.2))
                .andExpect(jsonPath("$[0].rssiDbm").value(-54));
        mockMvc.perform(get("/api/v1/devices/" + deviceId + "/telemetry")
                        .header("Authorization", "Bearer " + attacker.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("IOT_FORBIDDEN"));

        iotDeviceService.handleMqttLwt(owner.tenantId(), deviceId);
        assertThat(deviceRepository.findById(deviceId).orElseThrow().getConnectivityStatus())
                .isEqualTo("OFFLINE");

        // 8. Command history, device update (PATCH), cross-tenant 403, and delete (DELETE)
        mockMvc.perform(
                        get("/api/v1/devices/" + deviceId + "/commands")
                                .header("Authorization", "Bearer " + owner.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].commandId").value(commandId.toString()))
                .andExpect(jsonPath("$.items[0].action").value("TURN_ON"))
                .andExpect(jsonPath("$.items[0].status").value("ACKNOWLEDGED"));

        mockMvc.perform(
                        patch("/api/v1/devices/" + deviceId)
                                .header("Authorization", "Bearer " + attacker.accessToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Hijacked\",\"roomName\":\"Bad\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("IOT_FORBIDDEN"));

        mockMvc.perform(
                        patch("/api/v1/devices/" + deviceId)
                                .header("Authorization", "Bearer " + owner.accessToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Bedroom Lamp\",\"roomName\":\"Bedroom\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bedroom Lamp"))
                .andExpect(jsonPath("$.roomName").value("Bedroom"));

        mockMvc.perform(
                        delete("/api/v1/devices/" + deviceId)
                                .header("Authorization", "Bearer " + attacker.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("IOT_FORBIDDEN"));

        mockMvc.perform(
                        delete("/api/v1/devices/" + deviceId)
                                .header("Authorization", "Bearer " + owner.accessToken()))
                .andExpect(status().isNoContent());

        assertThat(deviceRepository.findById(deviceId)).isEmpty();
    }

    @Test
    void staleOnlineIotDeviceReportsOfflineAndWatchdogPersistsCleanup() throws Exception {
        UserTokens owner = register("iot-stale-owner@nova.local");

        MvcResult createRes =
                mockMvc.perform(
                                post("/api/v1/devices")
                                        .header("Authorization", "Bearer " + owner.accessToken())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"deviceCode\":\"stale-lamp-01\",\"name\":\"Stale Lamp\",\"deviceType\":\"LIGHT\",\"roomName\":\"Study\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID deviceId =
                UUID.fromString(
                        objectMapper
                                .readTree(createRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        IotDevice stale = deviceRepository.findById(deviceId).orElseThrow();
        stale.setConnectivityStatus("ONLINE");
        stale.setLastSeenAt(Instant.now().minusSeconds(600));
        deviceRepository.save(stale);

        mockMvc.perform(
                        get("/api/v1/devices/" + deviceId)
                                .header("Authorization", "Bearer " + owner.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connectivityStatus").value("OFFLINE"));

        iotDeviceService.evictStaleOnlineDevices();
        assertThat(deviceRepository.findById(deviceId).orElseThrow().getConnectivityStatus())
                .isEqualTo("OFFLINE");
    }
}
