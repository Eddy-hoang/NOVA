/**
 * @file app_main.c
 * @brief NOVA AIoT Environmental Sensor Node (ESP-IDF Low-Voltage 3.3V BME280 / DHT22 Template).
 *
 * ============================================================================
 * HARDWARE SAFETY NOTICE (LOW-VOLTAGE 3.3V DC ONLY):
 *   Power BME280 (I2C) or DHT22 (1-Wire GPIO) strictly from the regulated 3.3V
 *   rail with common GND and appropriate pull-up resistors (4.7k-10k Ohm to 3.3V).
 *   DO NOT exceed 3.3V on any ESP32/ESP32-S3 GPIO pin and DO NOT connect to mains.
 * ============================================================================
 *
 * Protocol conformance:
 *  - Environmental readings require a calibrated sensor driver. No synthetic values are sent.
 *  - State:     nova/{tenantId}/devices/{deviceId}/state (QoS 1, retained)
 *  - Commands:  nova/{tenantId}/devices/{deviceId}/command (QoS 1, non-retained)
 *               Supports SYNC_STATE; rejects actuator actions (UNSUPPORTED_FOR_SENSOR).
 *  - ACK:       nova/{tenantId}/devices/{deviceId}/ack (QoS 1, non-retained)
 *  - LWT:       nova/{tenantId}/devices/{deviceId}/lwt (QoS 1, retained)
 *               Payload: {"status":"OFFLINE"}.
 */

#include <stdio.h>
#include <string.h>

#include "esp_err.h"
#include "esp_log.h"
#include "nvs_flash.h"

#include "nova_iot_mqtt.h"

static const char *TAG = "nova_env_sensor";

static nova_iot_mqtt_ctx_t s_mqtt_ctx;

static esp_err_t env_sensor_build_state_json(char *out_json, size_t out_len, void *user_ctx) {
    (void)user_ctx;
    int n = snprintf(out_json, out_len, "{\"connectivity\":\"ONLINE\",\"sensorReady\":false}");
    return (n > 0 && (size_t)n < out_len) ? ESP_OK : ESP_ERR_NO_MEM;
}

static void env_sensor_handle_command(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
) {
    if (strcmp(cmd->action, "SYNC_STATE") == 0) {
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else {
        result->status = NOVA_IOT_ACK_REJECTED;
        snprintf(result->error_code, sizeof(result->error_code), "UNSUPPORTED_FOR_SENSOR");
        snprintf(result->error_message, sizeof(result->error_message),
                 "Sensor node is read-only and supports only SYNC_STATE.");
    }

    (void)env_sensor_build_state_json(result->resulting_state_json, sizeof(result->resulting_state_json), user_ctx);
}

void app_main(void) {
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    ESP_ERROR_CHECK(err);

    ESP_LOGI(TAG, "Environmental telemetry disabled pending pin verification and a calibrated driver");

    /*
     * Load broker URI, tenantId, deviceId, and MQTT username/password strictly from NVS.
     * Provision these keys via NVS partition generator before flashing (see firmware/iot-nodes/README.md).
     * Wi-Fi station + SNTP UTC time sync must be established prior to nova_iot_mqtt_start().
     */
    nova_iot_config_t cfg;
    err = nova_iot_config_load_nvs(&cfg);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "Device not provisioned in NVS namespace '%s'. Halting MQTT startup.", NOVA_IOT_NVS_NAMESPACE);
        return;
    }

    ESP_ERROR_CHECK(nova_iot_mqtt_init(&s_mqtt_ctx, &cfg, env_sensor_handle_command, env_sensor_build_state_json, NULL));
    ESP_ERROR_CHECK(nova_iot_mqtt_start(&s_mqtt_ctx));
}
