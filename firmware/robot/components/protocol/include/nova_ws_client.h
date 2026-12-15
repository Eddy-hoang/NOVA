#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include "esp_err.h"
#include "freertos/FreeRTOS.h"

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Callback invoked for incoming backend push commands:
 *   {"commandId":"<uuid>","action":"SET_VOLUME|SET_BRIGHTNESS","parameters":{...}}
 *
 * Implementations MUST return true only when the real hardware action succeeded.
 * Returning false sends {"commandId":"...","status":"FAILED"} back to the server.
 */
typedef bool (*nova_ws_command_cb_t)(const char *command_id,
                                     const char *action,
                                     int value,
                                     void *user_ctx);

/**
 * Optional callback invoked for structured JSON push commands such as
 * SHOW_POMODORO and NOTIFY with serialized parameters JSON object.
 */
typedef bool (*nova_ws_rich_command_cb_t)(const char *command_id,
                                          const char *action,
                                          const char *params_json,
                                          void *user_ctx);

/** Callback invoked when WebSocket online/offline state changes. */
typedef void (*nova_ws_conn_cb_t)(bool connected, void *user_ctx);

/** Optional callback returning current robot state string (e.g. "IDLE") for periodic heartbeats. */
typedef const char *(*nova_ws_state_provider_cb_t)(void *user_ctx);

/** Optional callback returning true when underlying network (Wi-Fi) is ready. */
typedef bool (*nova_ws_network_ready_cb_t)(void *user_ctx);

typedef struct {
    const char *url;                         /* ws://, wss://, or backend_base_url (http://.../api/v1 -> /ws/robot) */
    const char *device_token;                /* Provisioned device token sent in X-Device-Token header */
    const char *ca_cert_pem;                 /* Optional PEM root CA certificate for wss:// */
    bool skip_tls_cert_verify;               /* Explicit opt-in for insecure wss:// if ca_cert_pem is NULL */
    uint32_t heartbeat_interval_ms;          /* Periodic HEARTBEAT interval in ms (0 => 15000 ms default) */
    uint32_t connect_timeout_ms;             /* Socket/TLS connect & handshake timeout in ms (0 => 5000 ms default) */
    uint32_t task_stack_size;                /* FreeRTOS RX/heartbeat task stack size in bytes (0 => 6144 default) */
    UBaseType_t task_priority;               /* FreeRTOS task priority (0 => 4 default) */
    nova_ws_command_cb_t command_cb;         /* Handler for SET_VOLUME / SET_BRIGHTNESS commands */
    nova_ws_rich_command_cb_t rich_command_cb; /* Handler for SHOW_POMODORO / NOTIFY commands */
    nova_ws_conn_cb_t conn_cb;               /* Optional online/offline state callback */
    nova_ws_state_provider_cb_t state_cb;    /* Optional state provider for periodic heartbeats */
    nova_ws_network_ready_cb_t net_ready_cb; /* Optional network check (defaults to nova_wifi_is_connected) */
    void *user_ctx;
} nova_ws_client_config_t;

/**
 * Parse a WebSocket or backend HTTP base URL into host, port, WebSocket path, and TLS flag.
 * Example: "http://192.168.1.102:8080/api/v1" -> host="192.168.1.102", port=8080, path="/ws/robot", tls=false.
 */
esp_err_t nova_ws_parse_url(const char *input_url,
                            char *out_host,
                            size_t host_cap,
                            uint16_t *out_port,
                            char *out_path,
                            size_t path_cap,
                            bool *out_use_tls);

/** Start (or cleanly restart) the background WebSocket RX/heartbeat FreeRTOS task. */
esp_err_t nova_ws_client_start(const nova_ws_client_config_t *config);

/** Stop the WebSocket task cleanly, send CLOSE frame if connected, and free resources. */
esp_err_t nova_ws_client_stop(void);

/** Return true when WebSocket handshake succeeded and the session is currently open. */
bool nova_ws_is_connected(void);

/** Immediately push {"type":"HEARTBEAT","state":"<STATE>"} and remember state for periodic heartbeats. */
esp_err_t nova_ws_send_heartbeat(const char *state);

/** Send {"commandId":"<uuid>","status":"<SUCCESS|FAILED|REJECTED>"} ACK message to backend. */
esp_err_t nova_ws_send_ack(const char *command_id, const char *status);

/** Thread-safe send of a UTF-8 text frame over the active WebSocket connection. */
esp_err_t nova_ws_send_text(const char *text);

#ifdef __cplusplus
}
#endif
