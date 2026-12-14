package com.nova.robot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class RobotAndSecurityIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_robot_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String b64Secret =
                Base64.getEncoder()
                        .encodeToString(
                                "abcdef0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8));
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
    @Autowired private RobotService robotService;
    @Autowired private RobotRepository robotRepository;
    @LocalServerPort private int port;

    private String registerAndToken(String email) throws Exception {
        MvcResult res =
                mockMvc.perform(
                                post("/api/v1/auth/register")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"email\":\""
                                                        + email
                                                        + "\",\"password\":\"StrongPass123!\",\"displayName\":\"User\"}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        return objectMapper
                .readTree(res.getResponse().getContentAsString())
                .get("accessToken")
                .asText();
    }

    @Test
    void pairingProvisioningSettingsAndTenantIsolation() throws Exception {
        String tokenA = registerAndToken("owner-a@nova.local");
        String tokenB = registerAndToken("attacker-b@nova.local");

        // 1. Owner A creates pairing token
        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + tokenA))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.pairingCode").isNotEmpty())
                        .andReturn();
        String code =
                objectMapper
                        .readTree(pairRes.getResponse().getContentAsString())
                        .get("pairingCode")
                        .asText();

        // 2. Robot provisions using pairingCode
        MvcResult provRes =
                mockMvc.perform(
                                post("/api/v1/robots/provision")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"hardwareUid\":\"sim-robot-001\",\"pairingCode\":\""
                                                        + code
                                                        + "\",\"firmwareVersion\":\"sim-2.0.0\",\"name\":\"NOVA Sim\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.robotId").isNotEmpty())
                        .andExpect(jsonPath("$.deviceToken").isNotEmpty())
                        .andReturn();
        String robotId =
                objectMapper
                        .readTree(provRes.getResponse().getContentAsString())
                        .get("robotId")
                        .asText();

        // 3. Reusing same pairingCode is rejected
        mockMvc.perform(
                        post("/api/v1/robots/provision")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"hardwareUid\":\"sim-robot-002\",\"pairingCode\":\""
                                                + code
                                                + "\",\"firmwareVersion\":\"sim-2.0.0\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ROBOT_PAIRING_EXPIRED_OR_USED"));

        // 4. Owner A updates volume & brightness
        mockMvc.perform(
                        patch("/api/v1/robots/" + robotId + "/settings")
                                .header("Authorization", "Bearer " + tokenA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"volume\":72,\"brightness\":90}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.volume").value(72))
                .andExpect(jsonPath("$.brightness").value(90));

        // 5. Attacker B CANNOT read or modify Owner A's robot (IDOR isolation)
        mockMvc.perform(
                        get("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        patch("/api/v1/robots/" + robotId + "/settings")
                                .header("Authorization", "Bearer " + tokenB)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"volume\":10}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void robotWebSocketAuthHeartbeatAndCommandAckFlow() throws Exception {
        String ownerToken = registerAndToken("ws-owner@nova.local");

        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + ownerToken))
                        .andExpect(status().isCreated())
                        .andReturn();
        String code =
                objectMapper
                        .readTree(pairRes.getResponse().getContentAsString())
                        .get("pairingCode")
                        .asText();

        MvcResult provRes =
                mockMvc.perform(
                                post("/api/v1/robots/provision")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"hardwareUid\":\"sim-ws-001\",\"pairingCode\":\""
                                                        + code
                                                        + "\",\"firmwareVersion\":\"sim-2.0.0\",\"name\":\"NOVA WS\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        JsonNode provJson = objectMapper.readTree(provRes.getResponse().getContentAsString());
        String robotId = provJson.get("robotId").asText();
        String deviceToken = provJson.get("deviceToken").asText();

        StandardWebSocketClient wsClient = new StandardWebSocketClient();
        URI wsUri = URI.create("ws://localhost:" + port + "/ws/robot");

        // 1. Missing X-Device-Token -> server closes with POLICY_VIOLATION (1008)
        CompletableFuture<CloseStatus> missingTokenClosed = new CompletableFuture<>();
        wsClient.execute(
                        new TextWebSocketHandler() {
                            @Override
                            public void afterConnectionClosed(
                                    WebSocketSession session, CloseStatus status) {
                                missingTokenClosed.complete(status);
                            }
                        },
                        new WebSocketHttpHeaders(),
                        wsUri)
                .get(5, TimeUnit.SECONDS);
        assertThat(missingTokenClosed.get(5, TimeUnit.SECONDS).getCode())
                .isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());

        // 2. Invalid X-Device-Token -> server closes with POLICY_VIOLATION (1008)
        CompletableFuture<CloseStatus> invalidTokenClosed = new CompletableFuture<>();
        WebSocketHttpHeaders badHeaders = new WebSocketHttpHeaders();
        badHeaders.add("X-Device-Token", "nvr_invalid_device_token");
        wsClient.execute(
                        new TextWebSocketHandler() {
                            @Override
                            public void afterConnectionClosed(
                                    WebSocketSession session, CloseStatus status) {
                                invalidTokenClosed.complete(status);
                            }
                        },
                        badHeaders,
                        wsUri)
                .get(5, TimeUnit.SECONDS);
        assertThat(invalidTokenClosed.get(5, TimeUnit.SECONDS).getCode())
                .isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());

        // 3. Valid X-Device-Token handshake -> ONLINE + HEARTBEAT + SET_VOLUME/SET_BRIGHTNESS ACK
        BlockingQueue<String> inboundCommands = new LinkedBlockingQueue<>();
        CompletableFuture<CloseStatus> validClosed = new CompletableFuture<>();
        WebSocketHttpHeaders goodHeaders = new WebSocketHttpHeaders();
        goodHeaders.add("X-Device-Token", deviceToken);
        WebSocketSession session =
                wsClient.execute(
                                new TextWebSocketHandler() {
                                    @Override
                                    protected void handleTextMessage(
                                            WebSocketSession s, TextMessage message) {
                                        inboundCommands.add(message.getPayload());
                                    }

                                    @Override
                                    public void afterConnectionClosed(
                                            WebSocketSession s, CloseStatus status) {
                                        validClosed.complete(status);
                                    }
                                },
                                goodHeaders,
                                wsUri)
                        .get(5, TimeUnit.SECONDS);

        awaitRobotField(ownerToken, robotId, "status", "ONLINE");

        // 4. The Digital Twin receives a change event and can immediately refetch committed state.
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        WebSocketHttpHeaders clientHeaders = new WebSocketHttpHeaders();
        clientHeaders.setBearerAuth(ownerToken);
        try (WebSocketSession browser = wsClient.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession client, TextMessage message) {
                events.add(message.getPayload());
            }
        }, clientHeaders, wsUri.resolve("/ws/client")).get(5, TimeUnit.SECONDS)) {
            assertThat(browser.isOpen()).isTrue();
            session.sendMessage(new TextMessage("{\"type\":\"HEARTBEAT\",\"state\":\"LISTENING\"}"));
            String update = events.poll(5, TimeUnit.SECONDS);
            assertThat(update).isNotNull();
            JsonNode event = objectMapper.readTree(update);
            assertThat(event.get("eventType").asText()).isEqualTo("ROBOT_EMOTION_CHANGED");
            assertThat(event.get("payload").get("robotId").asText()).isEqualTo(robotId);
            assertThat(event.get("payload").get("state").asText()).isEqualTo("LISTENING");
            mockMvc.perform(get("/api/v1/robots/" + robotId).header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.emotionState").value("LISTENING"));
        }

        // 5. Backend pushes SET_VOLUME & SET_BRIGHTNESS; robot sends SUCCESS / FAILED ACK
        mockMvc.perform(
                        patch("/api/v1/robots/" + robotId + "/settings")
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"volume\":55,\"brightness\":85}"))
                .andExpect(status().isOk());

        String cmd1 = inboundCommands.poll(5, TimeUnit.SECONDS);
        String cmd2 = inboundCommands.poll(5, TimeUnit.SECONDS);
        assertThat(cmd1).isNotNull();
        assertThat(cmd2).isNotNull();

        List<JsonNode> cmds = List.of(objectMapper.readTree(cmd1), objectMapper.readTree(cmd2));
        String volCmdId = null;
        String brightCmdId = null;
        for (JsonNode c : cmds) {
            String action = c.get("action").asText();
            if ("SET_VOLUME".equals(action)) {
                assertThat(c.get("parameters").get("volume").asInt()).isEqualTo(55);
                volCmdId = c.get("commandId").asText();
            } else if ("SET_BRIGHTNESS".equals(action)) {
                assertThat(c.get("parameters").get("brightness").asInt()).isEqualTo(85);
                brightCmdId = c.get("commandId").asText();
            }
        }
        assertThat(volCmdId).isNotBlank();
        assertThat(brightCmdId).isNotBlank();

        session.sendMessage(
                new TextMessage(
                        "{\"commandId\":\"" + volCmdId + "\",\"status\":\"SUCCESS\"}"));
        session.sendMessage(
                new TextMessage(
                        "{\"commandId\":\"" + brightCmdId + "\",\"status\":\"FAILED\"}"));

        // Verify both ACK events are persisted
        long deadline = System.currentTimeMillis() + 5000;
        boolean foundVolAck = false;
        boolean foundBrightAck = false;
        while (System.currentTimeMillis() < deadline && !(foundVolAck && foundBrightAck)) {
            MvcResult evRes =
                    mockMvc.perform(
                                    get("/api/v1/robots/" + robotId + "/events")
                                            .header("Authorization", "Bearer " + ownerToken))
                            .andExpect(status().isOk())
                            .andReturn();
            JsonNode items = objectMapper.readTree(evRes.getResponse().getContentAsString()).get("items");
            for (JsonNode ev : items) {
                if ("ROBOT_COMMAND_ACK".equals(ev.get("eventType").asText())) {
                    String payload = ev.get("payload").asText();
                    if (payload.contains(volCmdId) && payload.contains("SUCCESS")) {
                        foundVolAck = true;
                    }
                    if (payload.contains(brightCmdId) && payload.contains("FAILED")) {
                        foundBrightAck = true;
                    }
                }
            }
            if (!(foundVolAck && foundBrightAck)) {
                Thread.sleep(50);
            }
        }
        assertThat(foundVolAck).isTrue();
        assertThat(foundBrightAck).isTrue();

        // 6. Close session -> OFFLINE
        session.close();
        assertThat(validClosed.get(5, TimeUnit.SECONDS)).isNotNull();
        awaitRobotField(ownerToken, robotId, "status", "OFFLINE");
    }

    @Test
    void staleOnlineRobotReportsOfflineAndWatchdogPersistsCleanupPreservingLastSeen()
            throws Exception {
        String ownerToken = registerAndToken("stale-owner@nova.local");
        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + ownerToken))
                        .andExpect(status().isCreated())
                        .andReturn();
        String code =
                objectMapper
                        .readTree(pairRes.getResponse().getContentAsString())
                        .get("pairingCode")
                        .asText();

        MvcResult provRes =
                mockMvc.perform(
                                post("/api/v1/robots/provision")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"hardwareUid\":\"stale-sim-001\",\"pairingCode\":\""
                                                        + code
                                                        + "\",\"firmwareVersion\":\"sim-2.0.0\",\"name\":\"NOVA Desk Robot Sim\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        UUID robotId =
                UUID.fromString(
                        objectMapper
                                .readTree(provRes.getResponse().getContentAsString())
                                .get("robotId")
                                .asText());

        // Simulate a robot left ONLINE 20 hours ago from a crashed/stopped session
        Instant twentyHoursAgo = Instant.now().minus(Duration.ofHours(20));
        Robot stale = robotRepository.findById(robotId).orElseThrow();
        stale.setStatus("ONLINE");
        stale.setLastSeenAt(twentyHoursAgo);
        robotRepository.save(stale);

        // Read-time guard immediately returns OFFLINE (never falsely claims ONLINE)
        mockMvc.perform(
                        get("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFLINE"));

        // Watchdog / startup cleanup persists OFFLINE in DB while preserving original lastSeenAt
        robotService.evictStaleOnlineRobots();
        Robot cleaned = robotRepository.findById(robotId).orElseThrow();
        assertThat(cleaned.getStatus()).isEqualTo("OFFLINE");
        assertThat(cleaned.getLastSeenAt()).isCloseTo(twentyHoursAgo, org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.SECONDS));

        // Freshly online robot stays ONLINE during watchdog sweep
        robotService.markOnline(cleaned.getTenantId(), robotId);
        robotService.evictStaleOnlineRobots();
        assertThat(robotRepository.findById(robotId).orElseThrow().getStatus()).isEqualTo("ONLINE");

        // Startup cleanup resets left-over ONLINE rows without an open WebSocket session
        robotService.resetStaleOnlineRobotsOnStartup();
        assertThat(robotRepository.findById(robotId).orElseThrow().getStatus()).isEqualTo("OFFLINE");
    }

    @Test
    void renameAndDeleteRobotEnforcesTenantIsolationAndRevokesToken() throws Exception {
        String ownerToken = registerAndToken("manage-owner@nova.local");
        String otherToken = registerAndToken("manage-other@nova.local");

        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + ownerToken))
                        .andExpect(status().isCreated())
                        .andReturn();
        String code =
                objectMapper
                        .readTree(pairRes.getResponse().getContentAsString())
                        .get("pairingCode")
                        .asText();

        MvcResult provRes =
                mockMvc.perform(
                                post("/api/v1/robots/provision")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"hardwareUid\":\"manage-esp32-001\",\"pairingCode\":\""
                                                        + code
                                                        + "\",\"firmwareVersion\":\"0.1.0\",\"name\":\"NOVA Desk Robot\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        JsonNode provJson = objectMapper.readTree(provRes.getResponse().getContentAsString());
        String robotId = provJson.get("robotId").asText();
        String deviceToken = provJson.get("deviceToken").asText();

        // Cross-tenant rename must be rejected with 404
        mockMvc.perform(
                        patch("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + otherToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Hijacked Bot\"}"))
                .andExpect(status().isNotFound());

        // Owner rename succeeds and records ROBOT_UPDATED event
        mockMvc.perform(
                        patch("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"  NOVA Study Buddy  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("NOVA Study Buddy"));

        mockMvc.perform(
                        get("/api/v1/robots/" + robotId + "/events")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].eventType").value("ROBOT_UPDATED"));

        // Cross-tenant delete must be rejected with 404
        mockMvc.perform(
                        delete("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        // Owner delete succeeds, removes robot, and revokes deviceToken
        mockMvc.perform(
                        delete("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        get("/api/v1/robots/" + robotId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());

        assertThat(robotService.authenticateDeviceToken(deviceToken)).isEmpty();

        // Hardware UID can be re-provisioned cleanly with a fresh pairing code
        MvcResult pair2 =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + otherToken))
                        .andExpect(status().isCreated())
                        .andReturn();
        String code2 =
                objectMapper
                        .readTree(pair2.getResponse().getContentAsString())
                        .get("pairingCode")
                        .asText();
        mockMvc.perform(
                        post("/api/v1/robots/provision")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"hardwareUid\":\"manage-esp32-001\",\"pairingCode\":\""
                                                + code2
                                                + "\",\"firmwareVersion\":\"0.1.0\",\"name\":\"NOVA Rebound\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robotId").isNotEmpty());
    }

    private void awaitRobotField(String ownerToken, String robotId, String field, String expected)
            throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        String lastVal = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult res =
                    mockMvc.perform(
                                    get("/api/v1/robots/" + robotId)
                                            .header("Authorization", "Bearer " + ownerToken))
                            .andExpect(status().isOk())
                            .andReturn();
            lastVal = objectMapper.readTree(res.getResponse().getContentAsString()).get(field).asText();
            if (expected.equals(lastVal)) {
                return;
            }
            Thread.sleep(50);
        }
        assertThat(lastVal).as("Robot field %s", field).isEqualTo(expected);
    }
}
