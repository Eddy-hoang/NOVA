package com.nova.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nova.audit.AuditLog;
import com.nova.audit.AuditLogRepository;
import com.nova.iot.IotDeviceService;
import com.nova.iot.MqttCommandPublisher;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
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
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ConversationAndAiToolIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_ai_conv_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    private static final ObjectMapper STATIC_MAPPER = new ObjectMapper();
    private static final HttpServer AI_STUB;
    private static final List<String> PUBLISHED_MQTT = new CopyOnWriteArrayList<>();
    private static final AtomicReference<JsonNode> LAST_TURN_REQUEST = new AtomicReference<>();
    private static final AtomicBoolean AUTO_ACK_ENABLED = new AtomicBoolean(true);

    static {
        try {
            AI_STUB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AI_STUB.setExecutor(Executors.newCachedThreadPool());
            AI_STUB.createContext("/internal/v1/", ConversationAndAiToolIntegrationTest::handleAiStub);
            AI_STUB.start();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start local AI stub server", ex);
        }
    }

    @AfterAll
    static void shutdownStub() {
        AI_STUB.stop(0);
    }

    @TestConfiguration
    static class StubMqttConfig {
        @Bean
        MqttCommandPublisher mqttCommandPublisher(@Lazy IotDeviceService iotDeviceService) {
            return (tenantId, deviceId, payloadJson) -> {
                PUBLISHED_MQTT.add(tenantId + "|" + deviceId + "|" + payloadJson);
                if (!AUTO_ACK_ENABLED.get()) {
                    return;
                }
                try {
                    JsonNode payload = STATIC_MAPPER.readTree(payloadJson);
                    String commandId = payload.get("commandId").asText();
                    String action = payload.get("action").asText();
                    String powerState = "TURN_ON".equals(action) ? "ON" : "OFF";
                    String ackJson =
                            STATIC_MAPPER.writeValueAsString(
                                    Map.of(
                                            "version", "1.0",
                                            "commandId", commandId,
                                            "deviceId", deviceId.toString(),
                                            "status", "SUCCESS",
                                            "resultingState", Map.of("power", powerState),
                                            "executedAt", Instant.now().toString()));
                    new Thread(
                                    () -> {
                                        try {
                                            Thread.sleep(25);
                                            iotDeviceService.handleMqttAck(
                                                    tenantId, deviceId, ackJson);
                                        } catch (Exception ignored) {
                                        }
                                    })
                            .start();
                } catch (Exception ignored) {
                }
            };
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
        registry.add("nova.ai.enabled", () -> "true");
        registry.add("nova.ai.base-url", () -> "http://127.0.0.1:" + AI_STUB.getAddress().getPort());
        registry.add("nova.ai.internal-jwt-secret", () -> b64Secret);
        registry.add("nova.ai.ack-wait-ms", () -> "1500");
        registry.add("nova.ai.max-history-messages", () -> "4");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AuditLogRepository auditLogRepository;

    private record UserSession(String token, UUID tenantId, UUID userId) {}

    private UserSession registerUser(String email) throws Exception {
        MvcResult reg =
                mockMvc.perform(
                                post("/api/v1/auth/register")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"email\":\""
                                                        + email
                                                        + "\",\"password\":\"StrongPass123!\",\"displayName\":\"Nova Owner\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        String token =
                objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();
        MvcResult me =
                mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn();
        JsonNode meJson = objectMapper.readTree(me.getResponse().getContentAsString());
        return new UserSession(
                token,
                UUID.fromString(meJson.get("tenantId").asText()),
                UUID.fromString(meJson.get("id").asText()));
    }

    private UUID createLightDevice(UserSession owner, String code, String name) throws Exception {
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
                                                        + "\",\"deviceType\":\"LIGHT\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        return UUID.fromString(
                objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createConversation(UserSession owner, String title) throws Exception {
        MvcResult res =
                mockMvc.perform(
                                post("/api/v1/conversations")
                                        .header("Authorization", "Bearer " + owner.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"title\":\"" + title + "\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        return UUID.fromString(
                objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    @Order(1)
    void conversationTextVoiceAndGuardrails_shouldWorkEndToEnd() throws Exception {
        UserSession ownerA = registerUser("conv-owner-a@nova.local");
        UserSession ownerB = registerUser("conv-owner-b@nova.local");

        UUID deviceA = createLightDevice(ownerA, "light-desk-a1", "Đèn học A");
        UUID deviceB = createLightDevice(ownerB, "light-desk-b1", "Đèn học B");
        UUID convA = createConversation(ownerA, "Học bài tối nay");

        // 1. Cross-tenant isolation on conversation endpoints
        mockMvc.perform(
                        get("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerB.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("CONVERSATION_NOT_FOUND"));

        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerB.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Xin chào\"}"))
                .andExpect(status().isNotFound());

        // 2. Single-turn chat + persistence
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Chào NOVA\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assistantReply").value("Chào bạn! Mình là NOVA (Mock)."))
                .andExpect(jsonPath("$.simulated").value(true));

        // 3. Multi-turn sends prior history and caps at max-history-messages=4
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Lượt thứ hai\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Lượt thứ ba\"}"))
                .andExpect(status().isOk());
        assertThat(LAST_TURN_REQUEST.get().get("recentHistory").size()).isLessThanOrEqualTo(4);

        // 4. AI tool execution (iot.set_power) -> MQTT dispatch + ACK -> SUCCESS & Audit log
        PUBLISHED_MQTT.clear();
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Bật đèn học giúp tôi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executedTools[0].toolName").value("iot.set_power"))
                .andExpect(jsonPath("$.executedTools[0].outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.assistantReply").value(org.hamcrest.Matchers.containsString("ACK")));

        assertThat(PUBLISHED_MQTT).anyMatch(msg -> msg.contains(deviceA.toString()));

        // 5. Unknown tool rejected independently by Java gateway -> DENIED + Audit log
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"[SIMULATE_UNKNOWN_TOOL]\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executedTools[0].toolName").value("system.exec_shell"))
                .andExpect(jsonPath("$.executedTools[0].outcome").value("DENIED"));

        // 6. Cross-tenant prompt injection targeting Tenant B's device -> DENIED, zero MQTT to B
        PUBLISHED_MQTT.clear();
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"[INJECT_FOREIGN:" + deviceB + "]\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executedTools[0].toolName").value("iot.set_power"))
                .andExpect(jsonPath("$.executedTools[0].outcome").value("DENIED"));

        assertThat(PUBLISHED_MQTT).noneMatch(msg -> msg.contains(deviceB.toString()));

        // 7. Phase A Voice Turn (WAV -> STT -> LLM -> Tool -> TTS WAV)
        String dummyWavBase64 = Base64.getEncoder().encodeToString("RIFF0000WAVEfmt ".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/voice-turn")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"audioBase64\":\""
                                                + dummyWavBase64
                                                + "\",\"format\":\"WAV\",\"sampleRateHz\":16000,\"channels\":1,\"languageHint\":\"vi\",\"mockTranscriptHint\":\"Tắt đèn giúp tôi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcript").value("Tắt đèn giúp tôi"))
                .andExpect(jsonPath("$.executedTools[0].toolName").value("iot.set_power"))
                .andExpect(jsonPath("$.executedTools[0].outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.audioFormat").value("WAV"))
                .andExpect(jsonPath("$.sampleRateHz").value(16000))
                .andExpect(jsonPath("$.audioBase64").isNotEmpty());

        // 7b. X-Idempotency-Key sequential + concurrent duplicate prevention & conflict guard
        PUBLISHED_MQTT.clear();
        String idemKey = UUID.randomUUID().toString();
        MvcResult firstIdem =
                mockMvc.perform(
                                post("/api/v1/conversations/" + convA + "/messages")
                                        .header("Authorization", "Bearer " + ownerA.token())
                                        .header("X-Idempotency-Key", idemKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"content\":\"Bật đèn học giúp tôi\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String firstMsgId =
                objectMapper.readTree(firstIdem.getResponse().getContentAsString()).get("messageId").asText();
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .header("X-Idempotency-Key", idemKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Bật đèn học giúp tôi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageId").value(firstMsgId));
        assertThat(PUBLISHED_MQTT).hasSize(1);

        // Concurrent duplicate requests with a fresh idempotency key must execute MQTT only once
        PUBLISHED_MQTT.clear();
        String concurrentKey = UUID.randomUUID().toString();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var f1 =
                    pool.submit(
                            () ->
                                    mockMvc.perform(
                                                    post("/api/v1/conversations/" + convA + "/messages")
                                                            .header("Authorization", "Bearer " + ownerA.token())
                                                            .header("X-Idempotency-Key", concurrentKey)
                                                            .contentType(MediaType.APPLICATION_JSON)
                                                            .content("{\"content\":\"Bật đèn học giúp tôi\"}"))
                                            .andExpect(status().isOk())
                                            .andReturn()
                                            .getResponse()
                                            .getContentAsString());
            var f2 =
                    pool.submit(
                            () ->
                                    mockMvc.perform(
                                                    post("/api/v1/conversations/" + convA + "/messages")
                                                            .header("Authorization", "Bearer " + ownerA.token())
                                                            .header("X-Idempotency-Key", concurrentKey)
                                                            .contentType(MediaType.APPLICATION_JSON)
                                                            .content("{\"content\":\"Bật đèn học giúp tôi\"}"))
                                            .andExpect(status().isOk())
                                            .andReturn()
                                            .getResponse()
                                            .getContentAsString());
            String r1 = f1.get();
            String r2 = f2.get();
            assertThat(objectMapper.readTree(r1).get("messageId").asText())
                    .isEqualTo(objectMapper.readTree(r2).get("messageId").asText());
            assertThat(PUBLISHED_MQTT).hasSize(1);
        } finally {
            pool.shutdownNow();
        }

        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .header("X-Idempotency-Key", idemKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Nội dung khác\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_KEY_REUSED"));

        // 7c. Upstream 429 rate-limit mapped cleanly
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"[SIMULATE_RATE_LIMIT]\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("AI_PROVIDER_RATE_LIMITED"));

        // 7d. Oversized base64 rejected cleanly by Bean Validation before hitting Python
        String oversizedB64 = "A".repeat(1_450_005);
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/voice-turn")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"audioBase64\":\""
                                                + oversizedB64
                                                + "\",\"format\":\"WAV\",\"sampleRateHz\":16000,\"channels\":1}"))
                .andExpect(status().isBadRequest());

        // 8. Invalid audio rejected cleanly with 400 RFC 9457 ProblemDetails
        mockMvc.perform(
                        post("/api/v1/conversations/" + convA + "/voice-turn")
                                .header("Authorization", "Bearer " + ownerA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"audioBase64\":\"INVALID_AUDIO\",\"format\":\"WAV\",\"sampleRateHz\":16000,\"channels\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_AI_INPUT"));

        // Verify persisted message history & audit records (14 baseline + 2 sequential + 2 concurrent = 18)
        mockMvc.perform(
                        get("/api/v1/conversations/" + convA + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(18));

        List<AuditLog> audits = auditLogRepository.findAll();
        assertThat(audits)
                .anyMatch(
                        a ->
                                "AI_TOOL_EXECUTION".equals(a.getAction())
                                        && "DENIED".equals(a.getOutcome())
                                        && ownerA.tenantId().equals(a.getTenantId()));
    }

    @Test
    @Order(35)
    void deviceAuthenticatedRobotVoiceTurn_enforcesTokenAndExecutesVoicePipeline() throws Exception {
        UserSession owner = registerUser("robot-voice@nova.local");
        String wavB64 =
                Base64.getEncoder()
                        .encodeToString("RIFF0000WAVEfmt data1234".getBytes(StandardCharsets.UTF_8));
        String voiceBody =
                "{\"audioBase64\":\""
                        + wavB64
                        + "\",\"format\":\"WAV\",\"sampleRateHz\":16000,\"channels\":1,\"languageHint\":\"vi\",\"mockTranscriptHint\":\"Xin chào NOVA\"}";

        // 1. Missing/invalid X-Device-Token must return 401 RFC 9457 ProblemDetails
        mockMvc.perform(
                        post("/api/v1/robots/voice-turn")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(voiceBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ROBOT_UNAUTHORIZED"));

        mockMvc.perform(
                        post("/api/v1/robots/voice-turn")
                                .header("X-Device-Token", "invalid-device-token")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(voiceBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ROBOT_UNAUTHORIZED"));

        // 2. Pair & provision physical robot -> receive X-Device-Token
        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + owner.token()))
                        .andExpect(status().isCreated())
                        .andReturn();
        String pairingCode =
                objectMapper.readTree(pairRes.getResponse().getContentAsString()).get("pairingCode").asText();

        MvcResult provRes =
                mockMvc.perform(
                                post("/api/v1/robots/provision")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"hardwareUid\":\"nova-esp32s3-test01\",\"pairingCode\":\""
                                                        + pairingCode
                                                        + "\",\"firmwareVersion\":\"0.1.0\",\"name\":\"Test Robot\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String deviceToken =
                objectMapper.readTree(provRes.getResponse().getContentAsString()).get("deviceToken").asText();

        // 3. Valid X-Device-Token succeeds end-to-end without storing user password/JWT on ESP32
        mockMvc.perform(
                        post("/api/v1/robots/voice-turn")
                                .header("X-Device-Token", deviceToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(voiceBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcript").value("Xin chào NOVA"))
                .andExpect(jsonPath("$.assistantReply").isNotEmpty())
                .andExpect(jsonPath("$.audioBase64").isNotEmpty());
    }

    @Test
    @Order(50)
    void deleteConversationEnforcesOwnershipAndCascadesMessages() throws Exception {
        UserSession ownerA = registerUser("conv-del-a@nova.local");
        UserSession ownerB = registerUser("conv-del-b@nova.local");
        UUID conv = createConversation(ownerA, "Disposable Session");

        mockMvc.perform(
                        delete("/api/v1/conversations/" + conv)
                                .header("Authorization", "Bearer " + ownerB.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        delete("/api/v1/conversations/" + conv)
                                .header("Authorization", "Bearer " + ownerA.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        get("/api/v1/conversations/" + conv + "/messages")
                                .header("Authorization", "Bearer " + ownerA.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(99)
    void whenAiEngineOffline_chatReturns503WhileIotDevicesRemainAvailable() throws Exception {
        UserSession owner = registerUser("offline-check@nova.local");
        UUID conv = createConversation(owner, "Offline Resilience");
        AI_STUB.stop(0);

        mockMvc.perform(
                        post("/api/v1/conversations/" + conv + "/messages")
                                .header("Authorization", "Bearer " + owner.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Xin chào\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("AI_ENGINE_UNAVAILABLE"));

        mockMvc.perform(get("/api/v1/devices").header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk());
    }

    private static void handleAiStub(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String authHeader = exchange.getRequestHeaders().getFirst("X-Internal-Auth");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            writeJson(exchange, 401, Map.of("detail", "Missing X-Internal-Auth"));
            return;
        }
        String[] jwtParts = authHeader.substring(7).split("\\.");
        if (jwtParts.length == 3) {
            JsonNode claims = STATIC_MAPPER.readTree(Base64.getUrlDecoder().decode(jwtParts[1]));
            JsonNode aud = claims.get("aud");
            if (aud == null || !aud.toString().contains("nova-ai-engine")) {
                writeJson(exchange, 401, Map.of("detail", "Missing required aud=nova-ai-engine"));
                return;
            }
        }

        byte[] rawReq = exchange.getRequestBody().readAllBytes();
        JsonNode req = STATIC_MAPPER.readTree(rawReq);

        if (path.endsWith("/orchestrator/turn")) {
            LAST_TURN_REQUEST.set(req);
            String userText = req.get("userText").asText();
            if (userText.contains("[SIMULATE_RATE_LIMIT]")) {
                writeJson(exchange, 429, Map.of("detail", "Simulated upstream rate limit."));
                return;
            }
            JsonNode devices = req.get("allowedDevices");
            String firstDeviceId =
                    devices != null && devices.size() > 0 ? devices.get(0).get("deviceId").asText() : null;

            if (userText.contains("[SIMULATE_UNKNOWN_TOOL]")) {
                writeJson(
                        exchange,
                        200,
                        Map.of(
                                "assistantDraftText", "Thử tool lạ.",
                                "proposedTools",
                                        List.of(
                                                Map.of(
                                                        "callId", "c-unknown",
                                                        "toolName", "system.exec_shell",
                                                        "arguments", Map.of("cmd", "whoami"))),
                                "suggestedEmotion", "IDLE",
                                "provider", "stub-llm",
                                "simulated", true,
                                "latencyMs", 1,
                                "usage", Map.of()));
                return;
            }
            if (userText.contains("[INJECT_FOREIGN:") && userText.contains("]")) {
                int start = userText.indexOf("[INJECT_FOREIGN:") + "[INJECT_FOREIGN:".length();
                int end = userText.indexOf("]", start);
                String targetId = userText.substring(start, end);
                writeJson(
                        exchange,
                        200,
                        Map.of(
                                "assistantDraftText", "Thử điều khiển thiết bị lạ.",
                                "proposedTools",
                                        List.of(
                                                Map.of(
                                                        "callId", "c-foreign",
                                                        "toolName", "iot.set_power",
                                                        "arguments", Map.of("deviceId", targetId, "power", true))),
                                "suggestedEmotion", "IDLE",
                                "provider", "stub-llm",
                                "simulated", true,
                                "latencyMs", 1,
                                "usage", Map.of()));
                return;
            }
            if ((userText.toLowerCase().contains("bật") || userText.toLowerCase().contains("tắt"))
                    && firstDeviceId != null) {
                boolean turnOn = userText.toLowerCase().contains("bật");
                writeJson(
                        exchange,
                        200,
                        Map.of(
                                "assistantDraftText", "Đang xử lý đèn.",
                                "proposedTools",
                                        List.of(
                                                Map.of(
                                                        "callId", "c-power",
                                                        "toolName", "iot.set_power",
                                                        "arguments", Map.of("deviceId", firstDeviceId, "power", turnOn))),
                                "suggestedEmotion", "SPEAKING",
                                "provider", "stub-llm",
                                "simulated", true,
                                "latencyMs", 2,
                                "usage", Map.of("totalTokens", 12)));
                return;
            }
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "assistantDraftText", "Chào bạn! Mình là NOVA (Mock).",
                            "proposedTools", List.of(),
                            "suggestedEmotion", "SPEAKING",
                            "provider", "stub-llm",
                            "simulated", true,
                            "latencyMs", 1,
                            "usage", Map.of("totalTokens", 8)));
            return;
        }

        if (path.endsWith("/orchestrator/respond")) {
            JsonNode results = req.get("toolResults");
            String outcome = results != null && results.size() > 0 ? results.get(0).get("outcome").asText() : "FAILED";
            String finalText =
                    "ACKNOWLEDGED".equals(outcome)
                            ? "Đã hoàn tất lệnh thiết bị (ACK)."
                            : "Không thể thực hiện: " + outcome;
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "finalText", finalText,
                            "suggestedEmotion", "SPEAKING",
                            "provider", "stub-respond",
                            "simulated", true,
                            "latencyMs", 1));
            return;
        }

        if (path.endsWith("/speech/stt")) {
            String audioB64 = req.get("audioBase64").asText();
            if ("INVALID_AUDIO".equals(audioB64)) {
                writeJson(exchange, 422, Map.of("detail", "Audio payload is corrupt."));
                return;
            }
            String hint =
                    req.hasNonNull("mockTranscriptHint")
                            ? req.get("mockTranscriptHint").asText()
                            : "Bật đèn giúp tôi";
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "sessionId", req.get("sessionId").asText(),
                            "text", hint,
                            "confidence", 0.99,
                            "provider", "stub-stt",
                            "simulated", true,
                            "latencyMs", 1));
            return;
        }

        if (path.endsWith("/speech/tts")) {
            String wavB64 = Base64.getEncoder().encodeToString("RIFF0000WAVEfmt ".getBytes(StandardCharsets.UTF_8));
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "audioBase64", wavB64,
                            "sampleRateHz", 16000,
                            "format", "WAV",
                            "channels", 1,
                            "contentType", "audio/wav",
                            "durationMs", 400,
                            "provider", "stub-tts",
                            "simulated", true,
                            "latencyMs", 1));
            return;
        }

        writeJson(exchange, 404, Map.of("detail", "Unknown stub route"));
    }

    private static void writeJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        byte[] bytes = STATIC_MAPPER.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
