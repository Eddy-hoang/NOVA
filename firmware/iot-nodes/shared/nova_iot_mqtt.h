/**
 * @file nova_iot_mqtt.h
 * @brief Shared MQTT client & protocol helper for NOVA AIoT low-voltage ESP-IDF nodes.
 *
 * Conforms strictly to:
 *  - packages/protocol-specs/mqtt-command.schema.json
 *  - packages/protocol-specs/mqtt-ack.schema.json
 *  - packages/protocol-specs/mqtt-telemetry.schema.json
 *  - docs/03-contracts/websocket-mqtt-protocol.md
 *
 * Security invariants:
 *  - Credentials (broker URI, tenantId, deviceId, MQTT username/password) are loaded
 *    at runtime from NVS namespace "nova_iot" — ZERO hardcoded secrets.
 *  - Topics are scoped strictly to nova/{tenantId}/devices/{deviceId}/... (no '+' wildcards).
 *  - Command messages are validated for version, deviceId, UUID format, idempotency cache,
 *    and expiration (issuedAt + ttlSeconds, plus optional expiresAt) before invocation.
 *  - LWT publishes {"status":"OFFLINE"} (QoS 1, retained) on unexpected disconnect.
 */

#ifndef NOVA_IOT_MQTT_H
#define NOVA_IOT_MQTT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef NOVA_IOT_HOST_TEST
#include "esp_err.h"
#else
#include "esp_err.h"
#include "mqtt_client.h"
#endif

#ifdef __cplusplus
extern "C" {
#endif

#define NOVA_IOT_PROTOCOL_VERSION       "1.0"
#define NOVA_IOT_NVS_NAMESPACE          "nova_iot"

#define NOVA_IOT_DEFAULT_TTL_SECONDS    15
#define NOVA_IOT_MIN_TTL_SECONDS        1
#define NOVA_IOT_MAX_TTL_SECONDS        300

#define NOVA_IOT_IDEMPOTENCY_CACHE_SIZE 32
#define NOVA_IOT_UUID_LEN               36
#define NOVA_IOT_UUID_BUF_SIZE          40
#define NOVA_IOT_TOPIC_BUF_SIZE         160
#define NOVA_IOT_ACTION_BUF_SIZE        32
#define NOVA_IOT_TIMESTAMP_BUF_SIZE     40
#define NOVA_IOT_PARAMS_BUF_SIZE        512
#define NOVA_IOT_STATE_BUF_SIZE         384
#define NOVA_IOT_ACK_BUF_SIZE           768
#define NOVA_IOT_TELEMETRY_BUF_SIZE     768
#define NOVA_IOT_ERROR_CODE_BUF_SIZE    48
#define NOVA_IOT_ERROR_MSG_BUF_SIZE     160

/** Compact LWT JSON payload published by Mosquitto on ungraceful disconnect. */
#define NOVA_IOT_LWT_PAYLOAD            "{\"status\":\"OFFLINE\"}"

/** Wire-level ACK statuses strictly matching packages/protocol-specs/mqtt-ack.schema.json. */
typedef enum {
    NOVA_IOT_ACK_SUCCESS = 0,
    NOVA_IOT_ACK_REJECTED = 1,
    NOVA_IOT_ACK_ERROR = 2
} nova_iot_ack_status_t;

typedef enum {
    NOVA_IOT_METRIC_DOUBLE = 0,
    NOVA_IOT_METRIC_INT = 1,
    NOVA_IOT_METRIC_BOOL = 2,
    NOVA_IOT_METRIC_STRING = 3
} nova_iot_metric_type_t;

typedef struct {
    const char *key;
    nova_iot_metric_type_t type;
    union {
        double d;
        int64_t i;
        bool b;
        const char *s;
    } value;
} nova_iot_metric_t;

/**
 * Runtime MQTT node configuration.
 * Must be populated via nova_iot_config_load_nvs() on target hardware (never hardcoded).
 */
typedef struct {
    char broker_uri[128];
    char tenant_id[NOVA_IOT_UUID_BUF_SIZE];
    char device_id[NOVA_IOT_UUID_BUF_SIZE];
    char username[64];
    char password[96];
    const char *ca_cert_pem;   /**< Optional PEM root CA certificate for mqtts:// TLS verification */
    uint16_t keepalive_sec;    /**< Defaults to 30 seconds if 0 */
} nova_iot_config_t;

typedef struct {
    char version[16];
    char command_id[NOVA_IOT_UUID_BUF_SIZE];
    char correlation_id[NOVA_IOT_UUID_BUF_SIZE];
    char device_id[NOVA_IOT_UUID_BUF_SIZE];
    char action[NOVA_IOT_ACTION_BUF_SIZE];
    char issued_at[NOVA_IOT_TIMESTAMP_BUF_SIZE];
    char expires_at[NOVA_IOT_TIMESTAMP_BUF_SIZE];
    char parameters_json[NOVA_IOT_PARAMS_BUF_SIZE];
    int ttl_seconds;
    bool has_correlation_id;
    bool has_expires_at;
    bool has_parameters;
} nova_iot_command_t;

typedef struct {
    nova_iot_ack_status_t status;
    char resulting_state_json[NOVA_IOT_STATE_BUF_SIZE];
    char error_code[NOVA_IOT_ERROR_CODE_BUF_SIZE];
    char error_message[NOVA_IOT_ERROR_MSG_BUF_SIZE];
} nova_iot_command_result_t;

typedef void (*nova_iot_command_handler_t)(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
);

typedef esp_err_t (*nova_iot_state_builder_t)(
    char *out_json,
    size_t out_len,
    void *user_ctx
);

/** Injectable publish function for ESP-IDF MQTT client or deterministic host tests. */
typedef esp_err_t (*nova_iot_publish_fn_t)(
    const char *topic,
    const char *payload,
    int qos,
    int retain,
    void *transport_ctx
);

/** Injectable UTC epoch seconds clock for SNTP runtime or deterministic host tests. */
typedef int64_t (*nova_iot_clock_fn_t)(void *clock_ctx);

typedef struct {
    bool used;
    char command_id[NOVA_IOT_UUID_BUF_SIZE];
    char ack_json[NOVA_IOT_ACK_BUF_SIZE];
} nova_iot_idem_entry_t;

typedef struct {
    nova_iot_config_t config;
    char topic_command[NOVA_IOT_TOPIC_BUF_SIZE];
    char topic_ack[NOVA_IOT_TOPIC_BUF_SIZE];
    char topic_state[NOVA_IOT_TOPIC_BUF_SIZE];
    char topic_telemetry[NOVA_IOT_TOPIC_BUF_SIZE];
    char topic_lwt[NOVA_IOT_TOPIC_BUF_SIZE];

    nova_iot_command_handler_t command_handler;
    nova_iot_state_builder_t state_builder;
    void *user_ctx;

    nova_iot_publish_fn_t publish_fn;
    void *transport_ctx;

    nova_iot_clock_fn_t clock_fn;
    void *clock_ctx;

    nova_iot_idem_entry_t idem_cache[NOVA_IOT_IDEMPOTENCY_CACHE_SIZE];
    size_t idem_next_slot;

    bool initialized;
    bool connected;

#ifndef NOVA_IOT_HOST_TEST
    esp_mqtt_client_handle_t mqtt_client;
#endif
} nova_iot_mqtt_ctx_t;

/**
 * Load MQTT broker URI, tenantId, deviceId, username, and password from NVS ("nova_iot").
 * Returns ESP_ERR_NVS_NOT_FOUND / ESP_ERR_INVALID_STATE if required keys are not provisioned.
 */
esp_err_t nova_iot_config_load_nvs(nova_iot_config_t *out_cfg);

/**
 * Initialize context, validate UUIDs/credentials, and construct canonical MQTT topic strings.
 */
esp_err_t nova_iot_mqtt_init(
    nova_iot_mqtt_ctx_t *ctx,
    const nova_iot_config_t *cfg,
    nova_iot_command_handler_t command_handler,
    nova_iot_state_builder_t state_builder,
    void *user_ctx
);

/** Override outbound publish transport (used by host tests or custom transports). */
void nova_iot_mqtt_set_transport(
    nova_iot_mqtt_ctx_t *ctx,
    nova_iot_publish_fn_t publish_fn,
    void *transport_ctx
);

/** Override UTC epoch clock (used by deterministic host tests). */
void nova_iot_mqtt_set_clock(
    nova_iot_mqtt_ctx_t *ctx,
    nova_iot_clock_fn_t clock_fn,
    void *clock_ctx
);

/** Start ESP-IDF MQTT client with TLS CA verification, NVS auth, and LWT configuration. */
esp_err_t nova_iot_mqtt_start(nova_iot_mqtt_ctx_t *ctx);

/** Stop and destroy ESP-IDF MQTT client. */
esp_err_t nova_iot_mqtt_stop(nova_iot_mqtt_ctx_t *ctx);

/**
 * Process an incoming MQTT command payload received on nova/{tenantId}/devices/{deviceId}/command.
 * Performs JSON parsing, identity check, idempotency lookup, expiration check, handler dispatch,
 * ACK publishing (QoS 1, non-retained), and retained state reconciliation on SUCCESS.
 */
esp_err_t nova_iot_mqtt_handle_command_payload(
    nova_iot_mqtt_ctx_t *ctx,
    const char *payload,
    size_t payload_len
);

/** Publish current device state JSON on .../state (QoS 1, retain=1). */
esp_err_t nova_iot_mqtt_publish_state(nova_iot_mqtt_ctx_t *ctx, const char *state_json);

/**
 * Build and publish telemetry JSON conforming to packages/protocol-specs/mqtt-telemetry.schema.json
 * on nova/{tenantId}/devices/{deviceId}/telemetry (QoS 0, retain=0).
 *
 * @param rssi_dbm       Wi-Fi RSSI in dBm (-120..0). Pass > 0 to omit optional rssiDbm field.
 * @param uptime_seconds Monotonic device uptime in seconds.
 * @param metrics        Non-empty array of metrics (number/string/boolean values).
 * @param metric_count   Number of elements in metrics (must be >= 1).
 */
esp_err_t nova_iot_mqtt_publish_telemetry(
    nova_iot_mqtt_ctx_t *ctx,
    int rssi_dbm,
    uint64_t uptime_seconds,
    const nova_iot_metric_t *metrics,
    size_t metric_count
);

/** Convert wire ACK status enum to schema-compliant string ("SUCCESS" | "REJECTED" | "ERROR"). */
const char *nova_iot_ack_status_str(nova_iot_ack_status_t status);

/** Validate canonical lowercase/uppercase 36-char hyphenated UUID string. */
bool nova_iot_is_valid_uuid(const char *uuid);

/** Parse ISO-8601 UTC timestamp (YYYY-MM-DDTHH:MM:SS[.fff]Z or +00:00) into Unix epoch seconds. */
bool nova_iot_parse_iso8601_utc(const char *iso, int64_t *out_epoch_sec);

/** Format Unix epoch seconds into ISO-8601 UTC timestamp (YYYY-MM-DDTHH:MM:SSZ). */
bool nova_iot_format_iso8601_utc(int64_t epoch_sec, char *buf, size_t buf_len);

/** Extract an integer property from a flat JSON object (e.g. command parameters). */
bool nova_iot_json_get_int(const char *json_obj, const char *key, int *out_val);

/** Extract a string property from a flat JSON object (e.g. command parameters). */
bool nova_iot_json_get_string(const char *json_obj, const char *key, char *out_buf, size_t out_len);

#ifdef __cplusplus
}
#endif

#endif /* NOVA_IOT_MQTT_H */
