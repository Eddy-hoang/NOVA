package com.nova.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nova.audit.AuditLogRepository;
import com.nova.conversation.AiToolExecutionGateway;
import com.nova.conversation.AiToolExecutionGateway.ToolExecutionBatch;
import com.nova.integration.ai.AiEngineDtos.ProposedToolCall;
import com.nova.iot.MqttCommandPublisher;
import com.nova.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
class SmartHubAndPomodoroIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_phase7_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    private static final List<String> PUBLISHED_MQTT = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class StubMqttConfig {
        @Bean
        MqttCommandPublisher mqttCommandPublisher() {
            return (tenantId, deviceId, payloadJson) ->
                    PUBLISHED_MQTT.add(tenantId + "|" + deviceId + "|" + payloadJson);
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
    @Autowired private AiToolExecutionGateway toolGateway;
    @Autowired private AuditLogRepository auditLogRepository;

    private record UserSession(String token, UUID tenantId, UUID userId, String email) {
        CurrentUser toCurrentUser() {
            return new CurrentUser(userId, tenantId, email, List.of("ROLE_USER"));
        }
    }

    private UserSession registerUser(String email) throws Exception {
        MvcResult reg =
                mockMvc.perform(
                                post("/api/v1/auth/register")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"email\":\""
                                                        + email
                                                        + "\",\"password\":\"StrongPass123!\",\"displayName\":\"Phase7 Owner\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        String token =
                objectMapper
                        .readTree(reg.getResponse().getContentAsString())
                        .get("accessToken")
                        .asText();
        MvcResult me =
                mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn();
        JsonNode meJson = objectMapper.readTree(me.getResponse().getContentAsString());
        return new UserSession(
                token,
                UUID.fromString(meJson.get("tenantId").asText()),
                UUID.fromString(meJson.get("id").asText()),
                email);
    }

    private UUID createDevice(UserSession owner, String code, String name, String type)
            throws Exception {
        MvcResult res =
                mockMvc.perform(
                                post("/api/v1/devices")
                                        .header("Authorization", "Bearer " + owner.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"deviceCode\":\""
                                                        + code
                                                        + "\",\"name\":\""
                                                        + name
                                                        + "\",\"deviceType\":\""
                                                        + type
                                                        + "\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        return UUID.fromString(
                objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    void roomsScenesAutomationsAndCrossTenantIsolation_shouldWorkEndToEnd() throws Exception {
        PUBLISHED_MQTT.clear();
        UserSession tenantA = registerUser("p7-hub-a@nova.local");
        UserSession tenantB = registerUser("p7-hub-b@nova.local");

        UUID lightA = createDevice(tenantA, "P7-LIGHT-A1", "Đèn học A", "LIGHT");
        UUID fanA = createDevice(tenantA, "P7-FAN-A1", "Quạt bàn A", "FAN");
        UUID lightB = createDevice(tenantB, "P7-LIGHT-B1", "Đèn học B", "LIGHT");

        // 1. Rooms CRUD + duplicate conflict + cross-tenant isolation
        MvcResult roomRes =
                mockMvc.perform(
                                post("/api/v1/rooms")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"name\":\"Phòng học\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.name").value("Phòng học"))
                        .andReturn();
        UUID roomId =
                UUID.fromString(
                        objectMapper
                                .readTree(roomRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        mockMvc.perform(
                        post("/api/v1/rooms")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"phòng học\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ROOM_ALREADY_EXISTS"));

        mockMvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // Tenant B cannot delete Tenant A's room -> 403
        mockMvc.perform(
                        delete("/api/v1/rooms/" + roomId)
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ROOM_FORBIDDEN"));

        // 2. Scenes CRUD + full success + partial failure reporting
        String scenePayload =
                """
                {
                  "name": "Chế độ Tập trung",
                  "description": "Bật đèn và bật quạt",
                  "actions": [
                    {"deviceId": "%s", "action": "TURN_ON", "parameters": {"brightness": 85}},
                    {"deviceId": "%s", "action": "TURN_ON", "parameters": {}}
                  ]
                }
                """
                        .formatted(lightA, fanA);
        MvcResult sceneRes =
                mockMvc.perform(
                                post("/api/v1/scenes")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(scenePayload))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.name").value("Chế độ Tập trung"))
                        .andExpect(jsonPath("$.actions.length()").value(2))
                        .andReturn();
        UUID sceneId =
                UUID.fromString(
                        objectMapper
                                .readTree(sceneRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        mockMvc.perform(
                        post("/api/v1/scenes/" + sceneId + "/execute")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.failedCount").value(0));
        assertThat(PUBLISHED_MQTT).hasSize(2);

        // Update scene to include one valid owned device and one missing/foreign device -> PARTIAL_FAILURE
        PUBLISHED_MQTT.clear();
        UUID nonexistentDevice = UUID.randomUUID();
        String partialScenePayload =
                """
                {
                  "name": "Ngữ cảnh có thiết bị lỗi",
                  "description": "Một hợp lệ, một không tồn tại, một thuộc tenant khác",
                  "actions": [
                    {"deviceId": "%s", "action": "TURN_OFF", "parameters": {}},
                    {"deviceId": "%s", "action": "TURN_ON", "parameters": {}},
                    {"deviceId": "%s", "action": "TURN_ON", "parameters": {}}
                  ]
                }
                """
                        .formatted(lightA, nonexistentDevice, lightB);
        mockMvc.perform(
                        put("/api/v1/scenes/" + sceneId)
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(partialScenePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actions.length()").value(3));

        mockMvc.perform(
                        post("/api/v1/scenes/" + sceneId + "/execute")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIAL_FAILURE"))
                .andExpect(jsonPath("$.totalActions").value(3))
                .andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(2))
                .andExpect(jsonPath("$.results[0].status").value("DISPATCHED"))
                .andExpect(jsonPath("$.results[1].status").value("FAILED"))
                .andExpect(jsonPath("$.results[1].errorCode").value("IOT_DEVICE_NOT_FOUND"))
                .andExpect(jsonPath("$.results[2].status").value("FAILED"))
                .andExpect(jsonPath("$.results[2].errorCode").value("IOT_FORBIDDEN"));
        assertThat(PUBLISHED_MQTT).hasSize(1);
        assertThat(PUBLISHED_MQTT).noneMatch(msg -> msg.contains(lightB.toString()));

        // Cross-tenant isolation on scenes -> 403
        mockMvc.perform(
                        get("/api/v1/scenes/" + sceneId)
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SCENE_FORBIDDEN"));
        mockMvc.perform(
                        post("/api/v1/scenes/" + sceneId + "/execute")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SCENE_FORBIDDEN"));

        // 3. Automations CRUD + cooldown anti-loop guard + disabled + circular loop guard
        PUBLISHED_MQTT.clear();
        String autoPayload =
                """
                {
                  "name": "Bật đèn tự động",
                  "triggerType": "MANUAL",
                  "triggerConfig": {},
                  "condition": {},
                  "action": {"type": "IOT_COMMAND", "deviceId": "%s", "action": "TURN_ON"},
                  "enabled": true,
                  "cooldownSeconds": 60
                }
                """
                        .formatted(lightA);
        MvcResult autoRes =
                mockMvc.perform(
                                post("/api/v1/automations")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(autoPayload))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.cooldownSeconds").value(60))
                        .andReturn();
        UUID ruleId =
                UUID.fromString(
                        objectMapper
                                .readTree(autoRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // First run -> SUCCESS
        mockMvc.perform(
                        post("/api/v1/automations/" + ruleId + "/run")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        assertThat(PUBLISHED_MQTT).hasSize(1);

        // Immediate second run within 60s cooldown -> SKIPPED_COOLDOWN (zero extra MQTT!)
        mockMvc.perform(
                        post("/api/v1/automations/" + ruleId + "/run")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SKIPPED_COOLDOWN"));
        assertThat(PUBLISHED_MQTT).hasSize(1);

        // Disable rule via PATCH -> SKIPPED_DISABLED
        mockMvc.perform(
                        patch("/api/v1/automations/" + ruleId)
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(
                        post("/api/v1/automations/" + ruleId + "/run")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SKIPPED_DISABLED"));

        // Verify runs history persisted (3 runs)
        mockMvc.perform(
                        get("/api/v1/automations/" + ruleId + "/runs")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3));

        // Self-loop rejected with 400
        mockMvc.perform(
                        patch("/api/v1/automations/" + ruleId)
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"action\":{\"type\":\"TRIGGER_AUTOMATION\",\"ruleId\":\""
                                                + ruleId
                                                + "\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("AUTOMATION_SELF_LOOP"));

        // 2-node cycle A -> B -> A blocked by anti-loop guard (BLOCKED_LOOP)
        MvcResult loopARes =
                mockMvc.perform(
                                post("/api/v1/automations")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Loop A\",\"triggerType\":\"MANUAL\",\"action\":{\"type\":\"IOT_COMMAND\",\"deviceId\":\""
                                                        + lightA
                                                        + "\",\"action\":\"TURN_ON\"},\"cooldownSeconds\":0}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID loopAId =
                UUID.fromString(
                        objectMapper
                                .readTree(loopARes.getResponse().getContentAsString())
                                .get("id")
                                .asText());
        MvcResult loopBRes =
                mockMvc.perform(
                                post("/api/v1/automations")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Loop B\",\"triggerType\":\"MANUAL\",\"action\":{\"type\":\"TRIGGER_AUTOMATION\",\"ruleId\":\""
                                                        + loopAId
                                                        + "\"},\"cooldownSeconds\":0}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID loopBId =
                UUID.fromString(
                        objectMapper
                                .readTree(loopBRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());
        mockMvc.perform(
                        patch("/api/v1/automations/" + loopAId)
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"action\":{\"type\":\"TRIGGER_AUTOMATION\",\"ruleId\":\""
                                                + loopBId
                                                + "\"}}"))
                .andExpect(status().isOk());

        mockMvc.perform(
                        post("/api/v1/automations/" + loopAId + "/run")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED_LOOP"));

        // Cross-tenant isolation on automation rules -> 403
        mockMvc.perform(
                        post("/api/v1/automations/" + ruleId + "/run")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("AUTOMATION_FORBIDDEN"));
        mockMvc.perform(
                        get("/api/v1/automations/" + ruleId + "/runs")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("AUTOMATION_FORBIDDEN"));

        // Delete room & scene cleanup
        // Also verify AiToolExecutionGateway scene.execute (owned -> ACKNOWLEDGED, foreign -> DENIED)
        ToolExecutionBatch ownSceneBatch =
                toolGateway.executeProposedTools(
                        tenantA.toCurrentUser(),
                        List.of(
                                new ProposedToolCall(
                                        "call-scene-own",
                                        "scene.execute",
                                        Map.of("sceneId", sceneId.toString()))));
        assertThat(ownSceneBatch.internalResults()).hasSize(1);
        assertThat(ownSceneBatch.internalResults().get(0).outcome()).isEqualTo("ACKNOWLEDGED");

        ToolExecutionBatch foreignSceneBatch =
                toolGateway.executeProposedTools(
                        tenantB.toCurrentUser(),
                        List.of(
                                new ProposedToolCall(
                                        "call-scene-foreign",
                                        "scene.execute",
                                        Map.of("sceneId", sceneId.toString()))));
        assertThat(foreignSceneBatch.internalResults()).hasSize(1);
        assertThat(foreignSceneBatch.internalResults().get(0).outcome()).isEqualTo("DENIED");

        mockMvc.perform(
                        delete("/api/v1/rooms/" + roomId)
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isNoContent());
        mockMvc.perform(
                        delete("/api/v1/scenes/" + sceneId)
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isNoContent());

        assertThat(auditLogRepository.findAll())
                .anyMatch(
                        a ->
                                "SCENE_EXECUTED".equals(a.getAction())
                                        && "PARTIAL_FAILURE".equals(a.getOutcome())
                                        && tenantA.tenantId().equals(a.getTenantId()));
    }

    @Test
    void remindersPomodoroAndAiToolGateway_shouldWorkWithCrossTenantIsolation() throws Exception {
        UserSession tenantA = registerUser("p7-learn-a@nova.local");
        UserSession tenantB = registerUser("p7-learn-b@nova.local");

        // 1. Reminders CRUD + completion + timezone validation + cross-tenant isolation
        Instant dueAt = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        MvcResult remRes =
                mockMvc.perform(
                                post("/api/v1/reminders")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"title\":\"Ôn thi Giải tích\",\"dueAt\":\""
                                                        + dueAt
                                                        + "\",\"timezone\":\"Asia/Ho_Chi_Minh\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("PENDING"))
                        .andExpect(jsonPath("$.timezone").value("Asia/Ho_Chi_Minh"))
                        .andReturn();
        UUID reminderId =
                UUID.fromString(
                        objectMapper
                                .readTree(remRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // Invalid timezone rejected -> 400
        mockMvc.perform(
                        post("/api/v1/reminders")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"Bad TZ\",\"dueAt\":\""
                                                + dueAt
                                                + "\",\"timezone\":\"Mars/Olympus\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_TIMEZONE"));

        // Cross-tenant reminder access -> 403
        mockMvc.perform(
                        patch("/api/v1/reminders/" + reminderId)
                                .header("Authorization", "Bearer " + tenantB.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("REMINDER_FORBIDDEN"));

        // Complete reminder
        mockMvc.perform(
                        patch("/api/v1/reminders/" + reminderId)
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        mockMvc.perform(
                        get("/api/v1/reminders?status=COMPLETED")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // 2. Pomodoro lifecycle: start -> pause -> resume -> stop + real DB stats
        MvcResult pomoRes =
                mockMvc.perform(
                                post("/api/v1/pomodoro/sessions")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"topic\":\"Deep Work Spring Boot\",\"focusMinutes\":25,\"breakMinutes\":5}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("RUNNING"))
                        .andExpect(jsonPath("$.focusMinutes").value(25))
                        .andReturn();
        UUID pomoId =
                UUID.fromString(
                        objectMapper
                                .readTree(pomoRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // Tenant B cannot pause Tenant A's Pomodoro -> 403
        mockMvc.perform(
                        post("/api/v1/pomodoro/sessions/" + pomoId + "/pause")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("POMODORO_FORBIDDEN"));

        // Pause -> Resume -> Stop
        mockMvc.perform(
                        post("/api/v1/pomodoro/sessions/" + pomoId + "/pause")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"))
                .andExpect(jsonPath("$.pausedAt").isNotEmpty());

        mockMvc.perform(
                        post("/api/v1/pomodoro/sessions/" + pomoId + "/resume")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.pausedAt").isEmpty());

        mockMvc.perform(
                        post("/api/v1/pomodoro/sessions/" + pomoId + "/stop")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"completed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.endedAt").isNotEmpty());

        mockMvc.perform(
                        get("/api/v1/pomodoro/stats")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(1))
                .andExpect(jsonPath("$.completedSessions").value(1))
                .andExpect(jsonPath("$.activeSessions").value(0));

        // 3. AiToolExecutionGateway executing learning.start_pomodoro, learning.stop_pomodoro, reminder.create
        Instant aiDue = Instant.now().plus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        ToolExecutionBatch batch =
                toolGateway.executeProposedTools(
                        tenantA.toCurrentUser(),
                        List.of(
                                new ProposedToolCall(
                                        "call-pomo-start",
                                        "learning.start_pomodoro",
                                        Map.of(
                                                "focusMinutes", 30,
                                                "breakMinutes", 5,
                                                "topic", "AI Study")),
                                new ProposedToolCall(
                                        "call-rem-create",
                                        "reminder.create",
                                        Map.of(
                                                "title", "Nộp báo cáo Phase 7",
                                                "dueAt", aiDue.toString(),
                                                "timezone", "Asia/Ho_Chi_Minh"))));

        assertThat(batch.internalResults()).hasSize(2);
        assertThat(batch.internalResults().get(0).toolName()).isEqualTo("learning.start_pomodoro");
        assertThat(batch.internalResults().get(0).outcome()).isEqualTo("ACKNOWLEDGED");
        assertThat(batch.internalResults().get(1).toolName()).isEqualTo("reminder.create");
        assertThat(batch.internalResults().get(1).outcome()).isEqualTo("ACKNOWLEDGED");

        // Stop the AI-started Pomodoro via learning.stop_pomodoro tool
        ToolExecutionBatch stopBatch =
                toolGateway.executeProposedTools(
                        tenantA.toCurrentUser(),
                        List.of(
                                new ProposedToolCall(
                                        "call-pomo-stop",
                                        "learning.stop_pomodoro",
                                        Map.of("completed", true))));
        assertThat(stopBatch.internalResults()).hasSize(1);
        assertThat(stopBatch.internalResults().get(0).outcome()).isEqualTo("ACKNOWLEDGED");

        // Confirm real DB stats updated to 2 completed sessions and reminders increased to 2
        mockMvc.perform(
                        get("/api/v1/pomodoro/stats")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(2))
                .andExpect(jsonPath("$.completedSessions").value(2));

        mockMvc.perform(
                        get("/api/v1/reminders")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        // Cleanup reminder
        mockMvc.perform(
                        delete("/api/v1/reminders/" + reminderId)
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isNoContent());

        assertThat(auditLogRepository.findAll())
                .anyMatch(
                        a ->
                                "AI_TOOL_EXECUTION".equals(a.getAction())
                                        && "POMODORO_SESSION".equals(a.getResourceType())
                                        && "ACKNOWLEDGED".equals(a.getOutcome())
                                        && tenantA.tenantId().equals(a.getTenantId()));
    }
}
