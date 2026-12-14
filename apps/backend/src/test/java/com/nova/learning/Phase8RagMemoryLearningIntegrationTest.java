package com.nova.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nova.audit.AuditLogRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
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
class Phase8RagMemoryLearningIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_phase8_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    private static final ObjectMapper STATIC_MAPPER = new ObjectMapper();
    private static final HttpServer AI_STUB;
    private static final List<String> AI_CALLS = new CopyOnWriteArrayList<>();

    static {
        try {
            AI_STUB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AI_STUB.setExecutor(Executors.newCachedThreadPool());
            AI_STUB.createContext("/internal/v1/", Phase8RagMemoryLearningIntegrationTest::handleAiStub);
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
        String query = exchange.getRequestURI().getQuery();
        String auth = exchange.getRequestHeaders().getFirst("X-Internal-Auth");
        if (auth == null || !auth.startsWith("Bearer ")) {
            writeJson(exchange, 401, Map.of("detail", "Missing internal JWT"));
            return;
        }
        String rawBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode body = rawBody.isBlank() ? STATIC_MAPPER.createObjectNode() : STATIC_MAPPER.readTree(rawBody);
        AI_CALLS.add(method + " " + path + (query != null ? "?" + query : ""));

        if ("POST".equals(method) && "/internal/v1/rag/index".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "documentId", body.get("documentId").asText(),
                            "tenantId", body.get("tenantId").asText(),
                            "chunkCount", 3,
                            "embeddingModel", "mock-embed-v1",
                            "embeddingDim", 384,
                            "storage", "pgvector"));
            return;
        }

        if ("DELETE".equals(method) && path.startsWith("/internal/v1/rag/documents/")) {
            String docId = path.substring("/internal/v1/rag/documents/".length());
            writeJson(exchange, 200, Map.of("documentId", docId, "deletedChunks", 3));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/rag/query".equals(path)) {
            String docId =
                    body.has("documentIds") && body.get("documentIds").isArray() && !body.get("documentIds").isEmpty()
                            ? body.get("documentIds").get(0).asText()
                            : UUID.randomUUID().toString();
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "answer", "ESP32-S3 uses dual-core Xtensa LX7 with 16MB flash and 8MB PSRAM.",
                            "grounded", true,
                            "citations",
                                    List.of(
                                            Map.of(
                                                    "chunkId", "chunk-0",
                                                    "documentId", docId,
                                                    "title", "ESP32-S3 Notes",
                                                    "chunkIndex", 0,
                                                    "excerpt", "Dual-core Xtensa LX7 with 16MB flash",
                                                    "score", 0.94)),
                            "provider", "mock",
                            "model", "mock-rag-v1",
                            "simulated", true));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/vision/analyze".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "mode", body.get("mode").asText(),
                            "extractedText", "2x + 5 = 15 => x = 5",
                            "summary", "Linear equation solved step-by-step: subtract 5 then divide by 2.",
                            "provider", "mock",
                            "model", "mock-vision-v1",
                            "simulated", true,
                            "latencyMs", 42));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/speech/tts".equals(path)) {
            String fakeWavB64 = Base64.getEncoder().encodeToString(new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0});
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "audioBase64", fakeWavB64,
                            "sampleRateHz", 16000,
                            "format", "WAV",
                            "channels", 1,
                            "contentType", "audio/wav",
                            "durationMs", 150,
                            "provider", "mock-tts",
                            "simulated", true,
                            "latencyMs", 5));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/learning/tutor".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "reply", "Gradient descent iteratively updates weights in the opposite direction of the loss gradient.",
                            "keyConcepts", List.of("Learning rate", "Partial derivatives", "Convergence"),
                            "followUpQuestions", List.of("What happens if the learning rate is too high?"),
                            "citations", List.of(),
                            "provider", "mock",
                            "model", "mock-tutor-v1",
                            "simulated", true));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/learning/quiz/generate".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "title", "MQTT & IoT Fundamentals",
                            "topic", body.get("topic").asText(),
                            "difficulty", body.get("difficulty").asText(),
                            "questions",
                                    List.of(
                                            Map.of(
                                                    "question", "Which protocol uses pub/sub topics for lightweight IoT messaging?",
                                                    "options", List.of("FTP", "MQTT", "SMTP", "POP3"),
                                                    "correctIndex", 1,
                                                    "explanation", "MQTT is a lightweight publish/subscribe protocol."),
                                            Map.of(
                                                    "question", "What does QoS 1 guarantee in MQTT?",
                                                    "options", List.of("At most once", "At least once", "Exactly once", "Never"),
                                                    "correctIndex", 1,
                                                    "explanation", "QoS 1 guarantees at-least-once delivery with PUBACK.")),
                            "provider", "mock",
                            "model", "mock-quiz-v1",
                            "simulated", true));
            return;
        }

        if ("POST".equals(method) && "/internal/v1/learning/flashcards/generate".equals(path)) {
            writeJson(
                    exchange,
                    200,
                    Map.of(
                            "deckTitle", "Spaced Repetition Deck",
                            "topic", body.get("topic").asText(),
                            "cards",
                                    List.of(
                                            Map.of(
                                                    "front", "What is pgvector?",
                                                    "back", "A PostgreSQL extension for vector similarity search.",
                                                    "hint", "Embeddings in Postgres"),
                                            Map.of(
                                                    "front", "What is RFC 9457?",
                                                    "back", "Problem Details for HTTP APIs (application/problem+json).",
                                                    "hint", "Standard HTTP error format")),
                            "provider", "mock",
                            "model", "mock-cards-v1",
                            "simulated", true));
            return;
        }

        writeJson(exchange, 404, Map.of("detail", "Unknown stub endpoint: " + method + " " + path));
    }

    private static void writeJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        byte[] bytes = STATIC_MAPPER.writeValueAsBytes(payload);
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
                                                        + "\",\"password\":\"StrongPass123!\",\"displayName\":\"Phase8 User\"}"))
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
                UUID.fromString(meJson.get("id").asText()));
    }

    @Test
    void knowledgeBaseMemoryVisionTutorQuizFlashcardsAndAnalytics_shouldWorkEndToEnd()
            throws Exception {
        AI_CALLS.clear();
        UserSession tenantA = registerUser("p8-user-a@nova.local");
        UserSession tenantB = registerUser("p8-user-b@nova.local");

        // 1. Knowledge Base: upload, list, RAG query, cross-tenant isolation, delete
        MvcResult docRes =
                mockMvc.perform(
                                post("/api/v1/knowledge/documents")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title": "ESP32-S3 Notes",
                                                  "content": "ESP32-S3 uses dual-core Xtensa LX7 with 16MB flash and 8MB PSRAM.",
                                                  "sourceType": "MARKDOWN"
                                                }
                                                """))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("INDEXED"))
                        .andExpect(jsonPath("$.chunkCount").value(3))
                        .andExpect(jsonPath("$.sourceType").value("MARKDOWN"))
                        .andReturn();
        UUID docId =
                UUID.fromString(
                        objectMapper
                                .readTree(docRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // Upload a second doc so we can delete one and still have 1 indexed doc in analytics
        MvcResult doc2Res =
                mockMvc.perform(
                                post("/api/v1/knowledge/documents")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title": "Temporary Note",
                                                  "content": "To be deleted after cross-tenant verification."
                                                }
                                                """))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID doc2Id =
                UUID.fromString(
                        objectMapper
                                .readTree(doc2Res.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // Tenant A sees 2 documents; Tenant B sees 0 documents
        mockMvc.perform(
                        get("/api/v1/knowledge/documents")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(
                        get("/api/v1/knowledge/documents")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        // Tenant B cannot delete Tenant A's document -> 403
        mockMvc.perform(
                        delete("/api/v1/knowledge/documents/" + doc2Id)
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("KNOWLEDGE_DOCUMENT_FORBIDDEN"));

        // Tenant B cannot query using Tenant A's documentId filter -> 403
        mockMvc.perform(
                        post("/api/v1/knowledge/query")
                                .header("Authorization", "Bearer " + tenantB.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"query\":\"What is ESP32-S3?\",\"documentIds\":[\""
                                                + docId
                                                + "\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("KNOWLEDGE_DOCUMENT_FORBIDDEN"));

        // Tenant A RAG query succeeds with grounded citations
        mockMvc.perform(
                        post("/api/v1/knowledge/query")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"query\":\"Specs of ESP32-S3\",\"topK\":3,\"documentIds\":[\""
                                                + docId
                                                + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(docId.toString()));

        // Tenant A deletes temporary doc -> 204
        mockMvc.perform(
                        delete("/api/v1/knowledge/documents/" + doc2Id)
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isNoContent());

        // 2. Consented Memory: reject without consent, allow with consent, cross-tenant isolation, delete
        mockMvc.perform(
                        post("/api/v1/memory")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"category\":\"PREFERENCE\",\"content\":\"I study at 8pm\",\"consentGranted\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MEMORY_CONSENT_REQUIRED"));

        MvcResult mem1Res =
                mockMvc.perform(
                                post("/api/v1/memory")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"category\":\"GOAL\",\"content\":\"Finish NOVA Phase 8\",\"consentGranted\":true}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.consentGranted").value(true))
                        .andExpect(jsonPath("$.consentedAt").isNotEmpty())
                        .andReturn();
        UUID mem1Id =
                UUID.fromString(
                        objectMapper
                                .readTree(mem1Res.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        MvcResult mem2Res =
                mockMvc.perform(
                                post("/api/v1/memory")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"category\":\"PREFERENCE\",\"content\":\"Forget me\",\"consentGranted\":true}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID mem2Id =
                UUID.fromString(
                        objectMapper
                                .readTree(mem2Res.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        // Tenant B cannot see or delete Tenant A's memory
        mockMvc.perform(get("/api/v1/memory").header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mockMvc.perform(
                        delete("/api/v1/memory/" + mem1Id)
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("MEMORY_FORBIDDEN"));

        // Tenant A deletes mem2 (right to forget), leaving 1 item
        mockMvc.perform(
                        delete("/api/v1/memory/" + mem2Id)
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isNoContent());

        // 3. Vision & OCR: reject invalid mimeType, analyze valid PNG, check history
        String tinyPngB64 = Base64.getEncoder().encodeToString("fake-png-bytes".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(
                        post("/api/v1/vision/analyze")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"mode\":\"ocr\",\"imageBase64\":\""
                                                + tinyPngB64
                                                + "\",\"mimeType\":\"application/pdf\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(
                        post("/api/v1/vision/analyze")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"mode\":\"solve\",\"prompt\":\"Solve for x\",\"imageBase64\":\""
                                                + tinyPngB64
                                                + "\",\"mimeType\":\"image/png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractedText").value("2x + 5 = 15 => x = 5"))
                .andExpect(jsonPath("$.provider").value("mock"));

        mockMvc.perform(
                        get("/api/v1/vision/history")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // 4. AI Tutor: ask turn 1 (creates session) + ask turn 2 (appends to session)
        MvcResult tutor1 =
                mockMvc.perform(
                                post("/api/v1/learning/tutor/ask")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"topic\":\"Machine Learning\",\"question\":\"Explain gradient descent\",\"level\":\"beginner\",\"useRag\":true}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.session.messages.length()").value(2))
                        .andExpect(jsonPath("$.keyConcepts.length()").value(3))
                        .andReturn();
        UUID tutorSessionId =
                UUID.fromString(
                        objectMapper
                                .readTree(tutor1.getResponse().getContentAsString())
                                .get("session")
                                .get("id")
                                .asText());

        mockMvc.perform(
                        post("/api/v1/learning/tutor/ask")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"sessionId\":\""
                                                + tutorSessionId
                                                + "\",\"topic\":\"Machine Learning\",\"question\":\"Give an example\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.id").value(tutorSessionId.toString()))
                .andExpect(jsonPath("$.session.messages.length()").value(4));

        mockMvc.perform(
                        get("/api/v1/learning/tutor/sessions")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // 5. Quizzes: generate + server-side grading submit (1 right, 1 wrong -> 50%)
        MvcResult quizRes =
                mockMvc.perform(
                                post("/api/v1/learning/quizzes/generate")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"topic\":\"MQTT\",\"difficulty\":\"easy\",\"questionCount\":2,\"useRag\":false}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.questions.length()").value(2))
                        .andReturn();
        UUID quizId =
                UUID.fromString(
                        objectMapper
                                .readTree(quizRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());

        mockMvc.perform(
                        post("/api/v1/learning/quizzes/" + quizId + "/submit")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"answers\":[1, 0]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(1))
                .andExpect(jsonPath("$.totalQuestions").value(2))
                .andExpect(jsonPath("$.accuracyPct").value(50.0))
                .andExpect(jsonPath("$.results[0].correct").value(true))
                .andExpect(jsonPath("$.results[1].correct").value(false))
                .andExpect(jsonPath("$.results[1].correctIndex").value(1));

        // 6. Flashcards: generate deck + review SM-2 update
        MvcResult deckRes =
                mockMvc.perform(
                                post("/api/v1/learning/flashcards/decks/generate")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"topic\":\"Backend Architecture\",\"cardCount\":2}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.cards.length()").value(2))
                        .andReturn();
        JsonNode deckJson = objectMapper.readTree(deckRes.getResponse().getContentAsString());
        UUID deckId = UUID.fromString(deckJson.get("id").asText());
        UUID cardId = UUID.fromString(deckJson.get("cards").get(0).get("id").asText());

        // First review with quality 5 -> reviewCount=1, easeFactor=2.6, intervalDays=1
        mockMvc.perform(
                        post("/api/v1/learning/flashcards/" + cardId + "/review")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"quality\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.easeFactor").value(2.6))
                .andExpect(jsonPath("$.intervalDays").value(1))
                .andExpect(jsonPath("$.lastReviewedAt").isNotEmpty());

        // Second review with quality 4 -> reviewCount=2, intervalDays=6
        mockMvc.perform(
                        post("/api/v1/learning/flashcards/" + cardId + "/review")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"quality\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(2))
                .andExpect(jsonPath("$.intervalDays").value(6));

        // Tenant B cannot delete Tenant A's deck -> 403
        mockMvc.perform(
                        delete("/api/v1/learning/flashcards/decks/" + deckId)
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FLASHCARD_DECK_FORBIDDEN"));

        // Also start & complete 1 Pomodoro session to verify analytics joins Pomodoro table too
        MvcResult pomoRes =
                mockMvc.perform(
                                post("/api/v1/pomodoro/sessions")
                                        .header("Authorization", "Bearer " + tenantA.token())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"topic\":\"Phase 8 Study\",\"focusMinutes\":25,\"breakMinutes\":5}"))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID pomoId =
                UUID.fromString(
                        objectMapper
                                .readTree(pomoRes.getResponse().getContentAsString())
                                .get("id")
                                .asText());
        mockMvc.perform(
                        post("/api/v1/pomodoro/sessions/" + pomoId + "/stop")
                                .header("Authorization", "Bearer " + tenantA.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"completed\":true}"))
                .andExpect(status().isOk());

        // 7. Real Learning Analytics: exact DB counts for Tenant A (and zeros for Tenant B)
        mockMvc.perform(
                        get("/api/v1/learning/analytics")
                                .header("Authorization", "Bearer " + tenantA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDocuments").value(1))
                .andExpect(jsonPath("$.totalIndexedChunks").value(3))
                .andExpect(jsonPath("$.totalMemoryItems").value(1))
                .andExpect(jsonPath("$.totalQuizzes").value(1))
                .andExpect(jsonPath("$.totalQuizAttempts").value(1))
                .andExpect(jsonPath("$.averageQuizScorePct").value(50.0))
                .andExpect(jsonPath("$.totalFlashcardDecks").value(1))
                .andExpect(jsonPath("$.totalFlashcards").value(2))
                .andExpect(jsonPath("$.totalFlashcardReviews").value(2))
                .andExpect(jsonPath("$.totalTutorSessions").value(1))
                .andExpect(jsonPath("$.totalPomodoroSessions").value(1))
                .andExpect(jsonPath("$.completedPomodoroSessions").value(1));

        mockMvc.perform(
                        get("/api/v1/learning/analytics")
                                .header("Authorization", "Bearer " + tenantB.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDocuments").value(0))
                .andExpect(jsonPath("$.totalQuizzes").value(0))
                .andExpect(jsonPath("$.totalFlashcardDecks").value(0))
                .andExpect(jsonPath("$.totalTutorSessions").value(0));

        // Verify audit logs recorded for Knowledge, Memory, Vision, and Learning actions
        var logs = auditLogRepository.findAll();
        assertThat(logs).anyMatch(l -> "KNOWLEDGE_DOCUMENT_INDEXED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "KNOWLEDGE_DOCUMENT_DELETED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "MEMORY_CREATED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "MEMORY_DELETED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "VISION_ANALYZED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "QUIZ_SUBMITTED".equals(l.getAction()));
        assertThat(logs).anyMatch(l -> "FLASHCARD_REVIEWED".equals(l.getAction()));
        assertThat(AI_CALLS).anyMatch(c -> c.startsWith("DELETE /internal/v1/rag/documents/"));
    }

    @Test
    void robotVisionAnalyzeRequiresDeviceTokenAndReturnsTts() throws Exception {
        String tinyImgB64 = Base64.getEncoder().encodeToString(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9});
        String payload =
                objectMapper.writeValueAsString(
                        Map.of(
                                "imageBase64", tinyImgB64,
                                "mimeType", "image/jpeg",
                                "mode", "describe",
                                "speakReply", true));

        mockMvc.perform(
                        post("/api/v1/robots/vision-analyze")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ROBOT_UNAUTHORIZED"));

        UserSession owner = registerUser("robot-vision-owner@nova.local");
        MvcResult pairRes =
                mockMvc.perform(
                                post("/api/v1/robots/pairing-tokens")
                                        .header("Authorization", "Bearer " + owner.token()))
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
                                                "{\"hardwareUid\":\"vision-bot-001\",\"pairingCode\":\""
                                                        + code
                                                        + "\",\"firmwareVersion\":\"0.1.0\",\"name\":\"Vision Bot\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String deviceToken =
                objectMapper
                        .readTree(provRes.getResponse().getContentAsString())
                        .get("deviceToken")
                        .asText();

        mockMvc.perform(
                        post("/api/v1/robots/vision-analyze")
                                .header("X-Device-Token", deviceToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("describe"))
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.audioBase64").isNotEmpty())
                .andExpect(jsonPath("$.audioFormat").value("WAV"))
                .andExpect(jsonPath("$.sampleRateHz").value(16000));

        assertThat(auditLogRepository.findAll())
                .anyMatch(l -> "ROBOT_VISION_ANALYZED".equals(l.getAction()));
    }
}
