package com.nova.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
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
class AuthIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16")
                    .withDatabaseName("nova_test")
                    .withUsername("nova_test_user")
                    .withPassword("nova_test_pass");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String b64Secret =
                Base64.getEncoder()
                        .encodeToString(
                                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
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

    @Test
    void corsPreflightPermitsViteDevOrigin() throws Exception {
        mockMvc.perform(
                        options("/api/v1/health")
                                .header("Origin", "http://localhost:5173")
                                .header("Access-Control-Request-Method", "GET")
                                .header(
                                        "Access-Control-Request-Headers",
                                        "Authorization, Content-Type, X-Idempotency-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }

    @Test
    void registerLoginRefreshRotationReuseDetectionAndMeFlow() throws Exception {
        // 1. Health public endpoint
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        // 2. Unauthenticated /users/me returns RFC 9457 401
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("AUTH_UNAUTHORIZED"));

        // 3. Register succeeds (201)
        MvcResult regRes =
                mockMvc.perform(
                                post("/api/v1/auth/register")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"email":"student@nova.local","password":"StrongPassword123!","displayName":"Minh"}
                                                """))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.accessToken").isNotEmpty())
                        .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                        .andReturn();
        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        String refresh1 = regJson.get("refreshToken").asText();

        // 4. Duplicate email rejected (409 Conflict RFC 9457)
        mockMvc.perform(
                        post("/api/v1/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"email":"student@nova.local","password":"StrongPassword123!","displayName":"Minh 2"}
                                        """))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("AUTH_EMAIL_EXISTS"));

        // 5. Wrong password returns 401
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"email":"student@nova.local","password":"WrongPassword123!"}
                                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("AUTH_INVALID_CREDENTIALS"));

        // 6. Valid login returns tokens & /users/me works
        MvcResult loginRes =
                mockMvc.perform(
                                post("/api/v1/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"email":"student@nova.local","password":"StrongPassword123!"}
                                                """))
                        .andExpect(status().isOk())
                        .andReturn();
        String access =
                objectMapper
                        .readTree(loginRes.getResponse().getContentAsString())
                        .get("accessToken")
                        .asText();

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("student@nova.local"))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_USER"));

        // 7. Refresh token rotation succeeds
        MvcResult refRes =
                mockMvc.perform(
                                post("/api/v1/auth/refresh")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"refreshToken\":\"" + refresh1 + "\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String refresh2 =
                objectMapper
                        .readTree(refRes.getResponse().getContentAsString())
                        .get("refreshToken")
                        .asText();
        assertThat(refresh2).isNotEqualTo(refresh1);

        // 8. Reusing old refresh1 triggers reuse detection (401) and revokes refresh2!
        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\":\"" + refresh1 + "\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\":\"" + refresh2 + "\"}"))
                .andExpect(status().isUnauthorized());
    }
}
