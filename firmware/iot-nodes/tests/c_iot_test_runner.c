/**
 * @file c_iot_test_runner.c
 * @brief Host-side native C test harness compiling and executing shared/nova_iot_mqtt.c.
 *
 * Emits captured MQTT publications as JSON lines prefixed with "PUB " so pytest
 * can validate every emitted ACK and telemetry payload against the official
 * packages/protocol-specs/mqtt-*.schema.json schemas.
 */

#include "nova_iot_mqtt.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_PUBS 64

typedef struct {
    char topic[NOVA_IOT_TOPIC_BUF_SIZE];
    char payload[NOVA_IOT_ACK_BUF_SIZE];
    int qos;
    int retain;
} captured_pub_t;

typedef struct {
    captured_pub_t items[MAX_PUBS];
    size_t count;
} capture_bus_t;

typedef struct {
    int64_t now_epoch;
} fake_clock_t;

typedef struct {
    bool power_on;
    int brightness;
    bool inject_hw_error;
    int exec_count;
} mock_light_t;

typedef struct {
    double temperature_c;
    double humidity_pct;
    int exec_count;
} mock_sensor_t;

static int64_t fake_clock_now(void *ctx) {
    return ((fake_clock_t *)ctx)->now_epoch;
}

static esp_err_t capture_publish(
    const char *topic,
    const char *payload,
    int qos,
    int retain,
    void *transport_ctx
) {
    capture_bus_t *bus = (capture_bus_t *)transport_ctx;
    assert(bus->count < MAX_PUBS);
    captured_pub_t *slot = &bus->items[bus->count++];
    snprintf(slot->topic, sizeof(slot->topic), "%s", topic);
    snprintf(slot->payload, sizeof(slot->payload), "%s", payload);
    slot->qos = qos;
    slot->retain = retain;
    return ESP_OK;
}

static esp_err_t mock_light_state(char *out_json, size_t out_len, void *user_ctx) {
    const mock_light_t *st = (const mock_light_t *)user_ctx;
    int n = snprintf(out_json, out_len,
                     "{\"connectivity\":\"ONLINE\",\"power\":\"%s\",\"brightness\":%d}",
                     st->power_on ? "ON" : "OFF", st->brightness);
    return (n > 0 && (size_t)n < out_len) ? ESP_OK : ESP_ERR_NO_MEM;
}

static void mock_light_handler(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
) {
    mock_light_t *st = (mock_light_t *)user_ctx;
    st->exec_count++;

    if (st->inject_hw_error) {
        result->status = NOVA_IOT_ACK_ERROR;
        snprintf(result->error_code, sizeof(result->error_code), "PWM_HARDWARE_ERROR");
        snprintf(result->error_message, sizeof(result->error_message), "Simulated LEDC failure.");
        (void)mock_light_state(result->resulting_state_json, sizeof(result->resulting_state_json), st);
        return;
    }

    if (strcmp(cmd->action, "TURN_ON") == 0) {
        st->power_on = true;
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else if (strcmp(cmd->action, "TURN_OFF") == 0) {
        st->power_on = false;
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else if (strcmp(cmd->action, "SET_BRIGHTNESS") == 0) {
        int bri = -1;
        if (!cmd->has_parameters ||
            !nova_iot_json_get_int(cmd->parameters_json, "brightness", &bri) ||
            bri < 0 || bri > 100) {
            result->status = NOVA_IOT_ACK_REJECTED;
            snprintf(result->error_code, sizeof(result->error_code), "INVALID_BRIGHTNESS");
            snprintf(result->error_message, sizeof(result->error_message), "brightness must be 0..100.");
        } else {
            st->brightness = bri;
            st->power_on = (bri > 0);
            result->status = NOVA_IOT_ACK_SUCCESS;
        }
    } else if (strcmp(cmd->action, "SYNC_STATE") == 0) {
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else {
        result->status = NOVA_IOT_ACK_REJECTED;
        snprintf(result->error_code, sizeof(result->error_code), "UNSUPPORTED_ACTION");
        snprintf(result->error_message, sizeof(result->error_message), "Unsupported action.");
    }

    (void)mock_light_state(result->resulting_state_json, sizeof(result->resulting_state_json), st);
}

static esp_err_t mock_sensor_state(char *out_json, size_t out_len, void *user_ctx) {
    const mock_sensor_t *st = (const mock_sensor_t *)user_ctx;
    int n = snprintf(out_json, out_len,
                     "{\"connectivity\":\"ONLINE\",\"temperatureC\":%.2f,\"humidityPct\":%.2f}",
                     st->temperature_c, st->humidity_pct);
    return (n > 0 && (size_t)n < out_len) ? ESP_OK : ESP_ERR_NO_MEM;
}

static void mock_sensor_handler(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
) {
    mock_sensor_t *st = (mock_sensor_t *)user_ctx;
    st->exec_count++;
    if (strcmp(cmd->action, "SYNC_STATE") == 0) {
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else {
        result->status = NOVA_IOT_ACK_REJECTED;
        snprintf(result->error_code, sizeof(result->error_code), "UNSUPPORTED_FOR_SENSOR");
        snprintf(result->error_message, sizeof(result->error_message), "Sensor is read-only.");
    }
    (void)mock_sensor_state(result->resulting_state_json, sizeof(result->resulting_state_json), st);
}

static void dump_pubs(const capture_bus_t *bus) {
    for (size_t i = 0; i < bus->count; ++i) {
        const captured_pub_t *p = &bus->items[i];
        printf("PUB %s|%d|%d|%s\n", p->topic, p->qos, p->retain, p->payload);
    }
}

int main(void) {
    const char *tenant_id = "44444444-4444-4444-8444-444444444444";
    const char *light_id  = "22222222-2222-4222-8222-222222222222";
    const char *sensor_id = "33333333-3333-4333-8333-333333333333";

    /* 1. Test UUID and ISO-8601 helpers */
    assert(nova_iot_is_valid_uuid(tenant_id));
    assert(!nova_iot_is_valid_uuid("not-a-uuid"));
    int64_t parsed_epoch = 0;
    assert(nova_iot_parse_iso8601_utc("2026-12-10T18:00:00Z", &parsed_epoch));
    assert(nova_iot_parse_iso8601_utc("2026-12-10T18:00:00.250+00:00", &parsed_epoch));
    assert(!nova_iot_parse_iso8601_utc("2026-12-10T18:00:00", &parsed_epoch));
    char ts_buf[40];
    assert(nova_iot_format_iso8601_utc(parsed_epoch, ts_buf, sizeof(ts_buf)));
    assert(strcmp(ts_buf, "2026-12-10T18:00:00Z") == 0);

    /* 2. Init validation: reject invalid UUID or empty credentials */
    nova_iot_mqtt_ctx_t bad_ctx;
    nova_iot_config_t bad_cfg;
    memset(&bad_cfg, 0, sizeof(bad_cfg));
    snprintf(bad_cfg.broker_uri, sizeof(bad_cfg.broker_uri), "mqtts://broker.local:8883");
    snprintf(bad_cfg.tenant_id, sizeof(bad_cfg.tenant_id), "bad-tenant");
    snprintf(bad_cfg.device_id, sizeof(bad_cfg.device_id), "%s", light_id);
    snprintf(bad_cfg.username, sizeof(bad_cfg.username), "user");
    snprintf(bad_cfg.password, sizeof(bad_cfg.password), "pass");
    assert(nova_iot_mqtt_init(&bad_ctx, &bad_cfg, mock_light_handler, mock_light_state, NULL) == ESP_ERR_INVALID_ARG);

    /* 3. Smart Light node test suite */
    nova_iot_config_t light_cfg;
    memset(&light_cfg, 0, sizeof(light_cfg));
    snprintf(light_cfg.broker_uri, sizeof(light_cfg.broker_uri), "mqtts://broker.local:8883");
    snprintf(light_cfg.tenant_id, sizeof(light_cfg.tenant_id), "%s", tenant_id);
    snprintf(light_cfg.device_id, sizeof(light_cfg.device_id), "%s", light_id);
    snprintf(light_cfg.username, sizeof(light_cfg.username), "%s", light_id);
    snprintf(light_cfg.password, sizeof(light_cfg.password), "unit-test-only-ephemeral");

    mock_light_t light = { .power_on = false, .brightness = 80, .inject_hw_error = false, .exec_count = 0 };
    capture_bus_t bus;
    memset(&bus, 0, sizeof(bus));
    fake_clock_t clk = { .now_epoch = parsed_epoch + 5 };

    nova_iot_mqtt_ctx_t light_ctx;
    assert(nova_iot_mqtt_init(&light_ctx, &light_cfg, mock_light_handler, mock_light_state, &light) == ESP_OK);
    nova_iot_mqtt_set_transport(&light_ctx, capture_publish, &bus);
    nova_iot_mqtt_set_clock(&light_ctx, fake_clock_now, &clk);

    /* Verify exact canonical topic paths */
    assert(strcmp(light_ctx.topic_command,   "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/command") == 0);
    assert(strcmp(light_ctx.topic_ack,       "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/ack") == 0);
    assert(strcmp(light_ctx.topic_state,     "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/state") == 0);
    assert(strcmp(light_ctx.topic_telemetry, "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/telemetry") == 0);
    assert(strcmp(light_ctx.topic_lwt,       "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/lwt") == 0);
    assert(strcmp(NOVA_IOT_LWT_PAYLOAD, "{\"status\":\"OFFLINE\"}") == 0);

    /* 3a. Valid TURN_ON */
    const char *cmd_turn_on =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111111\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"TURN_ON\","
        "\"parameters\":{},\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_turn_on, strlen(cmd_turn_on)) == ESP_OK);
    assert(light.power_on == true);
    assert(light.exec_count == 1);
    size_t ack_idx_first = 0;

    /* 3b. Duplicate TURN_ON (same commandId): must NOT re-execute and must republish identical ACK */
    clk.now_epoch = parsed_epoch + 9;
    size_t count_before_dup = bus.count;
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_turn_on, strlen(cmd_turn_on)) == ESP_OK);
    assert(light.exec_count == 1);
    assert(bus.count == count_before_dup + 1);
    assert(strcmp(bus.items[count_before_dup].payload, bus.items[ack_idx_first].payload) == 0);

    /* 3c. Valid SET_BRIGHTNESS */
    const char *cmd_bri_ok =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111112\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"SET_BRIGHTNESS\","
        "\"parameters\":{\"brightness\":45},\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_bri_ok, strlen(cmd_bri_ok)) == ESP_OK);
    assert(light.brightness == 45 && light.power_on == true);
    assert(light.exec_count == 2);

    /* 3d. Invalid SET_BRIGHTNESS (> 100) -> REJECTED */
    const char *cmd_bri_bad =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111113\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"SET_BRIGHTNESS\","
        "\"parameters\":{\"brightness\":150},\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_bri_bad, strlen(cmd_bri_bad)) == ESP_OK);
    assert(light.brightness == 45); /* unchanged */

    /* 3e. Expired command via issuedAt + ttlSeconds -> REJECTED (COMMAND_EXPIRED), handler NOT invoked */
    clk.now_epoch = parsed_epoch + 20; /* > 15s TTL */
    int exec_before_exp = light.exec_count;
    const char *cmd_expired_ttl =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111114\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"TURN_OFF\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_expired_ttl, strlen(cmd_expired_ttl)) == ESP_OK);
    assert(light.exec_count == exec_before_exp);
    assert(strstr(bus.items[bus.count - 1].payload, "\"COMMAND_EXPIRED\"") != NULL);

    /* 3f. Expired command via explicit expiresAt -> REJECTED (COMMAND_EXPIRED), handler NOT invoked */
    const char *cmd_expired_explicit =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111115\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"TURN_OFF\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":120,\"expiresAt\":\"2026-12-10T18:00:10Z\"}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_expired_explicit, strlen(cmd_expired_explicit)) == ESP_OK);
    assert(light.exec_count == exec_before_exp);
    assert(strstr(bus.items[bus.count - 1].payload, "\"COMMAND_EXPIRED\"") != NULL);

    /* 3g. Hardware error -> ERROR ACK */
    clk.now_epoch = parsed_epoch + 5;
    light.inject_hw_error = true;
    const char *cmd_hw_err =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111116\","
        "\"deviceId\":\"22222222-2222-4222-8222-222222222222\",\"action\":\"TURN_OFF\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_hw_err, strlen(cmd_hw_err)) == ESP_OK);
    assert(strstr(bus.items[bus.count - 1].payload, "\"status\":\"ERROR\"") != NULL);
    light.inject_hw_error = false;

    /* 3h. Wrong deviceId -> REJECTED without invoking handler */
    exec_before_exp = light.exec_count;
    const char *cmd_wrong_dev =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111117\","
        "\"deviceId\":\"99999999-9999-4999-8999-999999999999\",\"action\":\"TURN_OFF\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_wrong_dev, strlen(cmd_wrong_dev)) == ESP_OK);
    assert(light.exec_count == exec_before_exp);

    /* 3i. Malformed JSON -> REJECTED with valid fallback UUID */
    const char *cmd_malformed = "{broken json";
    assert(nova_iot_mqtt_handle_command_payload(&light_ctx, cmd_malformed, strlen(cmd_malformed)) == ESP_OK);
    assert(strstr(bus.items[bus.count - 1].payload, "\"status\":\"REJECTED\"") != NULL);

    /* 3j. Light telemetry */
    nova_iot_metric_t light_metrics[2] = {
        { .key = "power", .type = NOVA_IOT_METRIC_STRING, .value.s = "ON" },
        { .key = "brightness", .type = NOVA_IOT_METRIC_INT, .value.i = 45 }
    };
    assert(nova_iot_mqtt_publish_telemetry(&light_ctx, -58, 120, light_metrics, 2) == ESP_OK);

    /* 4. Env Sensor node test suite */
    nova_iot_config_t sensor_cfg;
    memset(&sensor_cfg, 0, sizeof(sensor_cfg));
    snprintf(sensor_cfg.broker_uri, sizeof(sensor_cfg.broker_uri), "mqtts://broker.local:8883");
    snprintf(sensor_cfg.tenant_id, sizeof(sensor_cfg.tenant_id), "%s", tenant_id);
    snprintf(sensor_cfg.device_id, sizeof(sensor_cfg.device_id), "%s", sensor_id);
    snprintf(sensor_cfg.username, sizeof(sensor_cfg.username), "%s", sensor_id);
    snprintf(sensor_cfg.password, sizeof(sensor_cfg.password), "unit-test-only-ephemeral");

    mock_sensor_t sensor = { .temperature_c = 26.40, .humidity_pct = 61.50, .exec_count = 0 };
    nova_iot_mqtt_ctx_t sensor_ctx;
    assert(nova_iot_mqtt_init(&sensor_ctx, &sensor_cfg, mock_sensor_handler, mock_sensor_state, &sensor) == ESP_OK);
    nova_iot_mqtt_set_transport(&sensor_ctx, capture_publish, &bus);
    nova_iot_mqtt_set_clock(&sensor_ctx, fake_clock_now, &clk);

    const char *cmd_sensor_reject =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111118\","
        "\"deviceId\":\"33333333-3333-4333-8333-333333333333\",\"action\":\"TURN_ON\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&sensor_ctx, cmd_sensor_reject, strlen(cmd_sensor_reject)) == ESP_OK);
    assert(strstr(bus.items[bus.count - 1].payload, "\"UNSUPPORTED_FOR_SENSOR\"") != NULL);

    const char *cmd_sensor_sync =
        "{\"version\":\"1.0\",\"commandId\":\"11111111-1111-4111-8111-111111111119\","
        "\"deviceId\":\"33333333-3333-4333-8333-333333333333\",\"action\":\"SYNC_STATE\","
        "\"issuedAt\":\"2026-12-10T18:00:00Z\",\"ttlSeconds\":15}";
    assert(nova_iot_mqtt_handle_command_payload(&sensor_ctx, cmd_sensor_sync, strlen(cmd_sensor_sync)) == ESP_OK);

    nova_iot_metric_t env_metrics[2] = {
        { .key = "temperatureC", .type = NOVA_IOT_METRIC_DOUBLE, .value.d = 26.40 },
        { .key = "humidityPct", .type = NOVA_IOT_METRIC_DOUBLE, .value.d = 61.50 }
    };
    assert(nova_iot_mqtt_publish_telemetry(&sensor_ctx, -64, 300, env_metrics, 2) == ESP_OK);

    dump_pubs(&bus);
    printf("SUMMARY ok=1 total_pubs=%lu light_execs=%d sensor_execs=%d\n",
           (unsigned long)bus.count, light.exec_count, sensor.exec_count);
    return 0;
}
