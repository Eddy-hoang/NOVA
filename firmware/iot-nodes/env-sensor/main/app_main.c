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
 *  - Telemetry: nova/{tenantId}/devices/{deviceId}/telemetry (QoS 0, non-retained)
 *               Publishes periodic JSON matching packages/protocol-specs/mqtt-telemetry.schema.json
 *               with temperatureC, humidityPct, rssiDbm, and uptimeSeconds.
 *  - State:     nova/{tenantId}/devices/{deviceId}/state (QoS 1, retained)
 *  - Commands:  nova/{tenantId}/devices/{deviceId}/command (QoS 1, non-retained)
 *               Supports SYNC_STATE; rejects actuator actions (UNSUPPORTED_FOR_SENSOR).
 *  - ACK:       nova/{tenantId}/devices/{deviceId}/ack (QoS 1, non-retained)
 *  - LWT:       nova/{tenantId}/devices/{deviceId}/lwt (QoS 1, retained)
 *               Payload: {"status":"OFFLINE"}.
 */

#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#include "driver/i2c_master.h"
#include "esp_err.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "nvs_flash.h"

#include "nova_iot_mqtt.h"

static const char *TAG = "nova_env_sensor";

/*
 * Sensor bus pins (3.3V logic ONLY).
 * TBD (Verification Required): Confirm exact non-strapping GPIOs on your target
 * ESP32/ESP32-S3 board schematic before flashing. Avoids Flash (26-32),
 * PSRAM (33-37), UART0 (43-44), USB OTG (19-20), and strapping pins (0, 45, 46).
 */
#ifndef NOVA_ENV_I2C_SDA_GPIO
#define NOVA_ENV_I2C_SDA_GPIO       8
#endif
#ifndef NOVA_ENV_I2C_SCL_GPIO
#define NOVA_ENV_I2C_SCL_GPIO       9
#endif
#ifndef NOVA_ENV_DHT22_GPIO
#define NOVA_ENV_DHT22_GPIO         4
#endif

#define NOVA_ENV_BME280_I2C_ADDR    0x76
#define NOVA_ENV_I2C_FREQ_HZ        100000U
#define NOVA_ENV_TELEMETRY_MS       15000U

typedef struct {
    double temperature_c;
    double humidity_pct;
    bool sensor_ready;
    uint32_t sample_count;
} env_sensor_state_t;

static env_sensor_state_t s_sensor = {
    .temperature_c = 25.0,
    .humidity_pct = 55.0,
    .sensor_ready = false,
    .sample_count = 0
};

static nova_iot_mqtt_ctx_t s_mqtt_ctx;
static i2c_master_bus_handle_t s_i2c_bus = NULL;

static esp_err_t env_sensor_hw_init(void) {
    i2c_master_bus_config_t bus_cfg = {
        .clk_source = I2C_CLK_SRC_DEFAULT,
        .i2c_port = I2C_NUM_0,
        .scl_io_num = NOVA_ENV_I2C_SCL_GPIO,
        .sda_io_num = NOVA_ENV_I2C_SDA_GPIO,
        .glitch_ignore_cnt = 7,
        .flags.enable_internal_pullup = true
    };
    esp_err_t err = i2c_new_master_bus(&bus_cfg, &s_i2c_bus);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "I2C bus init failed (err=0x%x); sensor_ready=false", err);
        return err;
    }

    /* Probe BME280 on 0x76 (3.3V I2C). Hardware driver compensation coefficients TBD on target board. */
    esp_err_t probe = i2c_master_probe(s_i2c_bus, NOVA_ENV_BME280_I2C_ADDR, 100);
    if (probe == ESP_OK) {
        s_sensor.sensor_ready = true;
        ESP_LOGI(TAG, "Detected 3.3V BME280 at I2C 0x%02x (SDA=GPIO%d, SCL=GPIO%d)",
                 NOVA_ENV_BME280_I2C_ADDR, NOVA_ENV_I2C_SDA_GPIO, NOVA_ENV_I2C_SCL_GPIO);
    } else {
        s_sensor.sensor_ready = false;
        ESP_LOGW(TAG, "BME280 not detected on 0x%02x; attach BME280 or enable DHT22 on GPIO%d",
                 NOVA_ENV_BME280_I2C_ADDR, NOVA_ENV_DHT22_GPIO);
    }
    return ESP_OK;
}

static bool env_sensor_read_sample(env_sensor_state_t *st) {
    /*
     * Template hook: replace with calibrated BME280 register read (I2C) or
     * DHT22 40-bit timing read (GPIO) once hardware sensor module is attached.
     */
    st->sample_count++;
    if (!st->sensor_ready) {
        /* Deterministic bench-test reading while hardware probe is offline */
        st->temperature_c = 25.0 + (double)(st->sample_count % 5) * 0.1;
        st->humidity_pct = 55.0 + (double)(st->sample_count % 5) * 0.2;
        return true;
    }
    return true;
}

static esp_err_t env_sensor_build_state_json(char *out_json, size_t out_len, void *user_ctx) {
    const env_sensor_state_t *st = (const env_sensor_state_t *)user_ctx;
    int n = snprintf(
        out_json,
        out_len,
        "{\"connectivity\":\"ONLINE\",\"temperatureC\":%.2f,\"humidityPct\":%.2f,\"sensorReady\":%s}",
        st->temperature_c,
        st->humidity_pct,
        st->sensor_ready ? "true" : "false"
    );
    return (n > 0 && (size_t)n < out_len) ? ESP_OK : ESP_ERR_NO_MEM;
}

static void env_sensor_handle_command(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
) {
    env_sensor_state_t *st = (env_sensor_state_t *)user_ctx;

    if (strcmp(cmd->action, "SYNC_STATE") == 0) {
        (void)env_sensor_read_sample(st);
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else {
        result->status = NOVA_IOT_ACK_REJECTED;
        snprintf(result->error_code, sizeof(result->error_code), "UNSUPPORTED_FOR_SENSOR");
        snprintf(result->error_message, sizeof(result->error_message),
                 "Sensor node is read-only and supports only SYNC_STATE.");
    }

    (void)env_sensor_build_state_json(result->resulting_state_json, sizeof(result->resulting_state_json), st);
}

static int read_wifi_rssi_dbm(void) {
    wifi_ap_record_t ap_info;
    if (esp_wifi_sta_get_ap_info(&ap_info) == ESP_OK) {
        return (int)ap_info.rssi;
    }
    return 1; /* >0 omits optional rssiDbm when Wi-Fi info is unavailable */
}

static void telemetry_task(void *arg) {
    (void)arg;
    for (;;) {
        vTaskDelay(pdMS_TO_TICKS(NOVA_ENV_TELEMETRY_MS));
        if (!s_mqtt_ctx.connected) {
            continue;
        }
        if (!env_sensor_read_sample(&s_sensor)) {
            ESP_LOGW(TAG, "Skipping telemetry cycle due to sensor read error");
            continue;
        }
        uint64_t uptime_sec = (uint64_t)(esp_timer_get_time() / 1000000LL);
        nova_iot_metric_t metrics[2] = {
            {
                .key = "temperatureC",
                .type = NOVA_IOT_METRIC_DOUBLE,
                .value.d = s_sensor.temperature_c
            },
            {
                .key = "humidityPct",
                .type = NOVA_IOT_METRIC_DOUBLE,
                .value.d = s_sensor.humidity_pct
            }
        };
        (void)nova_iot_mqtt_publish_telemetry(&s_mqtt_ctx, read_wifi_rssi_dbm(), uptime_sec, metrics, 2);
    }
}

void app_main(void) {
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    ESP_ERROR_CHECK(err);

    ESP_LOGI(TAG, "Initializing 3.3V environmental sensor template (I2C SDA=GPIO%d SCL=GPIO%d, DHT22=GPIO%d)",
             NOVA_ENV_I2C_SDA_GPIO, NOVA_ENV_I2C_SCL_GPIO, NOVA_ENV_DHT22_GPIO);
    (void)env_sensor_hw_init();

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

    ESP_ERROR_CHECK(nova_iot_mqtt_init(&s_mqtt_ctx, &cfg, env_sensor_handle_command, env_sensor_build_state_json, &s_sensor));
    ESP_ERROR_CHECK(nova_iot_mqtt_start(&s_mqtt_ctx));

    xTaskCreate(telemetry_task, "env_telemetry", 4096, NULL, 5, NULL);
}
