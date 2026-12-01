package com.nova;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "JWT_SECRET_BASE64=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "MQTT_BACKEND_PASSWORD=test",
    "nova.mqtt.enabled=false"
})
class TenantMigrationTest {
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

    @Autowired DataSource dataSource;
    @Autowired Flyway flyway;

    @Test
    void startupMigratesAndRejectsCrossTenantReferences() throws SQLException {
        assertEquals("3", flyway.info().current().getVersion().toString());
        try (Connection connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                statement.execute("INSERT INTO core.tenants (id, name) VALUES "
                        + "('11111111-1111-4111-8111-111111111111', 'A'), "
                        + "('22222222-2222-4222-8222-222222222222', 'B')");
                statement.execute("INSERT INTO core.iot_devices "
                        + "(id, tenant_id, device_code, name, device_type) VALUES "
                        + "('33333333-3333-4333-8333-333333333333', "
                        + "'11111111-1111-4111-8111-111111111111', 'light', 'Light', 'LIGHT')");
                for (String tenant : new String[] {
                        "11111111-1111-4111-8111-111111111111",
                        "22222222-2222-4222-8222-222222222222"}) {
                    String[] inserts = {
                        "INSERT INTO core.telemetry (id, tenant_id, device_id, metrics, recorded_at) "
                                + "VALUES (gen_random_uuid(), '%s', '33333333-3333-4333-8333-333333333333', '{}', now())",
                        "INSERT INTO core.device_commands (id, tenant_id, device_id, idempotency_key, action, expires_at) "
                                + "VALUES (gen_random_uuid(), '%s', '33333333-3333-4333-8333-333333333333', gen_random_uuid(), 'TURN_ON', now())"
                    };
                    for (String insert : inserts) {
                        var savepoint = connection.setSavepoint();
                        if (tenant.startsWith("1111")) {
                            assertEquals(1, statement.executeUpdate(insert.formatted(tenant)));
                        } else {
                            SQLException error = assertThrows(SQLException.class,
                                    () -> statement.executeUpdate(insert.formatted(tenant)));
                            assertEquals("23503", error.getSQLState());
                        }
                        connection.rollback(savepoint);
                    }
                }
            } finally {
                connection.rollback();
            }
        }
    }
}
