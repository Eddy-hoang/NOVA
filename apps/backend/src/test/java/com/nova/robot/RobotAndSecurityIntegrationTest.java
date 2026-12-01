package com.nova.robot;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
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
}
