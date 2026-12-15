package com.nova.vision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
class VisionGalleryAndFaceMonitorIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_vision_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    @TempDir static Path tempStorageDir;

    private static final ObjectMapper STATIC_MAPPER = new ObjectMapper();
    private static final HttpServer AI_STUB;

    static {
        try {
            AI_STUB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AI_STUB.setExecutor(Executors.newCachedThreadPool());
            AI_STUB.createContext("/internal/v1/", VisionGalleryAndFaceMonitorIntegrationTest::handleAiStub);
            AI_STUB.start();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start local AI stub server", ex);
        }
    }

    @AfterAll
    static void shutdownStub() {
        AI_STUB.stop(0);
    }

    private static void handleAiStub(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String rawBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode body = rawBody.isBlank() ? STATIC_MAPPER.createObjectNode() : STATIC_MAPPER.readTree(rawBody);

        if ("POST".equals(method) && "/internal/v1/vision/analyze".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "mode", body.get("mode").asText(),
                            "extractedText", "Sample text",
                            "summary", "Ảnh bàn học có đèn",
                            "provider", "mock",
                            "model", "mock-vision-v1",
                            "simulated", true,
                            "latencyMs", 12));
            return;
        }
        if ("POST".equals(method) && "/internal/v1/vision/face-analyze".equals(path)) {
            JsonNode enrolled = body.get("enrolledFaces");
            String matchedId = null;
            String matchedName = "Unknown";
            Double conf = null;
            if (enrolled != null && enrolled.isArray() && !enrolled.isEmpty()) {
                matchedId = enrolled.get(0).get("profileId").asText();
                matchedName = enrolled.get(0).get("name").asText();
                conf = 0.94;
            }
            Map<String, Object> faceMap =
                    new java.util.LinkedHashMap<>(
                            Map.of(
                                    "x", 0.25,
                                    "y", 0.20,
                                    "w", 0.40,
                                    "h", 0.50,
                                    "score", 0.96,
                                    "matchedName", matchedName));
            if (matchedId != null) {
                faceMap.put("matchedProfileId", matchedId);
                faceMap.put("confidence", conf);
            }
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "faceCount", 1,
                            "faces", List.of(faceMap),
                            "summary", "Phát hiện 1 khuôn mặt: " + matchedName,
                            "provider", "mock",
                            "model", "mock-vision-v1",
                            "simulated", true,
                            "latencyMs", 15));
            return;
        }
        writeJson(exchange, 404, Map.of("detail", "Not found"));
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

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String b64Secret =
                Base64.getEncoder()
                        .encodeToString(
                                "abcdef0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8));
        String aiSecret =
                Base64.getEncoder()
                        .encodeToString(
                                "internal-secret-0123456789abcdef".getBytes(StandardCharsets.UTF_8));
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "?currentSchema=core");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("nova.security.jwt.secret-base64", () -> b64Secret);
        registry.add("nova.mqtt.enabled", () -> "false");
        registry.add("nova.ai.enabled", () -> "true");
        registry.add("nova.ai.base-url", () -> "http://127.0.0.1:" + AI_STUB.getAddress().getPort());
        registry.add("nova.ai.internal-jwt-secret", () -> aiSecret);
        registry.add("nova.vision.storage-dir", () -> tempStorageDir.toAbsolutePath().toString());
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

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
    void savedGalleryImagesAndFaceMonitorEnforceConsentAndTenantIsolation() throws Exception {
        String ownerToken = registerAndToken("vision-owner@nova.local");
        String otherToken = registerAndToken("vision-other@nova.local");

        byte[] samplePng = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        String sampleB64 = Base64.getEncoder().encodeToString(samplePng);

        // 1. Vision analyze stores image and serves it only to owner
        MvcResult analyzeRes =
                mockMvc.perform(
                                post("/api/v1/vision/analyze")
                                        .header("Authorization", "Bearer " + ownerToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"mode\":\"describe\",\"prompt\":\"Xem ban\",\"imageBase64\":\""
                                                        + sampleB64
                                                        + "\",\"mimeType\":\"image/png\",\"source\":\"WEBCAM\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.hasImage").value(true))
                        .andExpect(jsonPath("$.source").value("WEBCAM"))
                        .andExpect(jsonPath("$.imageUrl").isNotEmpty())
                        .andReturn();
        String analysisId =
                objectMapper.readTree(analyzeRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(
                        get("/api/v1/vision/" + analysisId + "/image")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(samplePng));

        mockMvc.perform(
                        get("/api/v1/vision/" + analysisId + "/image")
                                .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        delete("/api/v1/vision/" + analysisId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        get("/api/v1/vision/" + analysisId + "/image")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());

        // 2. Face enroll requires consentGranted=true
        mockMvc.perform(
                        post("/api/v1/vision/faces")
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"name\":\"Hoang\",\"consentGranted\":false,\"imageBase64\":\""
                                                + sampleB64
                                                + "\",\"mimeType\":\"image/png\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FACE_CONSENT_REQUIRED"));

        MvcResult enrollRes =
                mockMvc.perform(
                                post("/api/v1/vision/faces")
                                        .header("Authorization", "Bearer " + ownerToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Hoang\",\"roleTag\":\"Owner\",\"consentGranted\":true,\"imageBase64\":\""
                                                        + sampleB64
                                                        + "\",\"mimeType\":\"image/png\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.name").value("Hoang"))
                        .andExpect(jsonPath("$.consentGranted").value(true))
                        .andReturn();
        String profileId =
                objectMapper.readTree(enrollRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(
                        get("/api/v1/vision/faces/" + profileId + "/image")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().bytes(samplePng));

        mockMvc.perform(
                        get("/api/v1/vision/faces/" + profileId + "/image")
                                .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        // 3. Face Monitor scan detects & recognizes enrolled face, stores snapshot & event
        MvcResult scanRes =
                mockMvc.perform(
                                post("/api/v1/vision/face-monitor/scan")
                                        .header("Authorization", "Bearer " + ownerToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"imageBase64\":\""
                                                        + sampleB64
                                                        + "\",\"mimeType\":\"image/png\",\"source\":\"WEBCAM_MONITOR\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.faceCount").value(1))
                        .andExpect(jsonPath("$.recognizedNames[0]").value("Hoang"))
                        .andExpect(jsonPath("$.detections[0].matchedProfileId").value(profileId))
                        .andExpect(jsonPath("$.hasImage").value(true))
                        .andReturn();
        String eventId =
                objectMapper.readTree(scanRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(
                        get("/api/v1/vision/face-monitor/events")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(eventId));

        mockMvc.perform(
                        get("/api/v1/vision/face-monitor/events/" + eventId + "/image")
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().bytes(samplePng));

        // 4. Delete event & face profile cleans up cleanly
        mockMvc.perform(
                        delete("/api/v1/vision/face-monitor/events/" + eventId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        delete("/api/v1/vision/faces/" + profileId)
                                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
    }
}
