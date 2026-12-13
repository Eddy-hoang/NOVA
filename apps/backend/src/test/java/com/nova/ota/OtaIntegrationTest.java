package com.nova.ota;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "JWT_SECRET_BASE64=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
            "MQTT_BACKEND_PASSWORD=test",
            "nova.mqtt.enabled=false"
        })
class OtaIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("pgvector/pgvector:pg16");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
    }

    @LocalServerPort int port;

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    private String registerAndGetToken(String email) {
        var res = client().post()
                .uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "email", email,
                        "password", "SecurePass123!",
                        "displayName", "OTA Tester"))
                .retrieve()
                .body(Map.class);
        assertNotNull(res);
        return (String) res.get("accessToken");
    }

    @Test
    void otaReleaseLifecycleValidationRollbackAndTenantIsolation() {
        String tokenA = registerAndGetToken("ota-a@nova.local");
        String tokenB = registerAndGetToken("ota-b@nova.local");
        String validSha = "38eb5693dfb8b1422984ba616c8d9ee3097c18d313e5db4129f23386c8011867";

        // 1. Reject invalid SHA-256
        var invalidStatus = client().post()
                .uri("/api/v1/ota/releases")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "version", "0.2.0",
                        "sha256", "not-a-sha256",
                        "binarySizeBytes", 987696,
                        "downloadUrl", "https://ota.nova.local/nova_robot-0.2.0.bin"))
                .exchange((req, resp) -> resp.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, invalidStatus);

        var insecureStatus = client().post().uri("/api/v1/ota/releases")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("version", "0.2.0", "sha256", validSha, "binarySizeBytes", 42,
                        "downloadUrl", "http://localhost.example.invalid/robot.bin"))
                .exchange((req, resp) -> resp.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, insecureStatus);

        // 2. Stage valid release
        Map<?, ?> created = client().post()
                .uri("/api/v1/ota/releases")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "version", "0.2.0",
                        "channel", "STABLE",
                        "sha256", validSha,
                        "binarySizeBytes", 987696,
                        "downloadUrl", "https://ota.nova.local/nova_robot-0.2.0.bin",
                        "releaseNotes", "Pre-flash OTA manifest verification"))
                .retrieve()
                .body(Map.class);
        assertNotNull(created);
        assertEquals("STAGED", created.get("status"));
        String releaseId = (String) created.get("id");

        // 3. Cross-tenant rollback denied (403)
        var forbiddenStatus = client().post()
                .uri("/api/v1/ota/releases/" + releaseId + "/rollback")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                .exchange((req, resp) -> resp.getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, forbiddenStatus);

        // 4. Owner rollback succeeds
        Map<?, ?> rolledBack = client().post()
                .uri("/api/v1/ota/releases/" + releaseId + "/rollback")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .retrieve()
                .body(Map.class);
        assertNotNull(rolledBack);
        assertEquals("ROLLED_BACK", rolledBack.get("status"));
    }
}
