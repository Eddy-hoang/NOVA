/**
 * @file app_main.c
 * @brief NOVA AIoT Smart Light Node (ESP-IDF Low-Voltage 3.3V/5V LED PWM Template).
 *
 * ============================================================================
 * HARDWARE SAFETY NOTICE (LOW-VOLTAGE DC ONLY):
 *   This firmware drives ONLY a low-voltage 3.3V GPIO LED (with a 220-330 Ohm
 *   current-limiting resistor) or a 5V logic-level DC LED/MOSFET dimmer module.
 *   DO NOT connect this board or GPIO output to mains electricity.
 * ============================================================================
 *
 * Protocol conformance:
 *  - Commands:  nova/{tenantId}/devices/{deviceId}/command (QoS 1, non-retained)
 *               Handles TURN_ON, TURN_OFF, SET_BRIGHTNESS (0..100), SYNC_STATE.
 *  - ACK:       nova/{tenantId}/devices/{deviceId}/ack (QoS 1, non-retained)
 *               Structured JSON conforming to packages/protocol-specs/mqtt-ack.schema.json.
 *  - State:     nova/{tenantId}/devices/{deviceId}/state (QoS 1, retained)
 *               Reconciled state published on connect and after each successful command.
 *  - Telemetry: nova/{tenantId}/devices/{deviceId}/telemetry (QoS 0, non-retained)
 *               Periodic JSON conforming to packages/protocol-specs/mqtt-telemetry.schema.json.
 *  - LWT:       nova/{tenantId}/devices/{deviceId}/lwt (QoS 1, retained)
 *               Payload: {"status":"OFFLINE"}.
 */

#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#include "driver/ledc.h"
#include "esp_err.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "nvs_flash.h"

#include "nova_iot_mqtt.h"

static const char *TAG = "nova_smart_light";

/*
 * Low-voltage LED PWM GPIO pin.
 * TBD (Verification Required): Confirm exact non-strapping GPIO on your target
 * ESP32/ESP32-S3 devkit before flashing. Avoids Flash (26-32), PSRAM (33-37),
 * UART0 (43-44), USB OTG (19-20), and strapping pins (0, 45, 46).
 */
#ifndef NOVA_LIGHT_PWM_GPIO
#define NOVA_LIGHT_PWM_GPIO         5
#endif

#define NOVA_LIGHT_LEDC_TIMER       LEDC_TIMER_0
#define NOVA_LIGHT_LEDC_MODE        LEDC_LOW_SPEED_MODE
#define NOVA_LIGHT_LEDC_CHANNEL     LEDC_CHANNEL_0
#define NOVA_LIGHT_LEDC_DUTY_RES    LEDC_TIMER_10_BIT
#define NOVA_LIGHT_LEDC_MAX_DUTY    ((1U << 10) - 1U)
#define NOVA_LIGHT_LEDC_FREQ_HZ     5000U
#define NOVA_LIGHT_TELEMETRY_MS     30000U

typedef struct {
    bool power_on;
    int brightness_pct;
    bool pwm_initialized;
} smart_light_state_t;

static smart_light_state_t s_light = {
    .power_on = false,
    .brightness_pct = 80,
    .pwm_initialized = false
};

static nova_iot_mqtt_ctx_t s_mqtt_ctx;

static esp_err_t smart_light_pwm_init(void) {
    ledc_timer_config_t timer_cfg = {
        .speed_mode = NOVA_LIGHT_LEDC_MODE,
        .duty_resolution = NOVA_LIGHT_LEDC_DUTY_RES,
        .timer_num = NOVA_LIGHT_LEDC_TIMER,
        .freq_hz = NOVA_LIGHT_LEDC_FREQ_HZ,
        .clk_cfg = LEDC_AUTO_CLK
    };
    esp_err_t err = ledc_timer_config(&timer_cfg);
    if (err != ESP_OK) {
        return err;
    }

    ledc_channel_config_t ch_cfg = {
        .gpio_num = NOVA_LIGHT_PWM_GPIO,
        .speed_mode = NOVA_LIGHT_LEDC_MODE,
        .channel = NOVA_LIGHT_LEDC_CHANNEL,
        .intr_type = LEDC_INTR_DISABLE,
        .timer_sel = NOVA_LIGHT_LEDC_TIMER,
        .duty = 0,
        .hpoint = 0
    };
    err = ledc_channel_config(&ch_cfg);
    if (err == ESP_OK) {
        s_light.pwm_initialized = true;
    }
    return err;
}

static esp_err_t smart_light_apply_pwm(const smart_light_state_t *st) {
    if (!st->pwm_initialized) {
        return ESP_ERR_INVALID_STATE;
    }
    uint32_t duty = 0;
    if (st->power_on && st->brightness_pct > 0) {
        duty = (uint32_t)((st->brightness_pct * (int)NOVA_LIGHT_LEDC_MAX_DUTY) / 100);
    }
    esp_err_t err = ledc_set_duty(NOVA_LIGHT_LEDC_MODE, NOVA_LIGHT_LEDC_CHANNEL, duty);
    if (err != ESP_OK) {
        return err;
    }
    return ledc_update_duty(NOVA_LIGHT_LEDC_MODE, NOVA_LIGHT_LEDC_CHANNEL);
}

static esp_err_t smart_light_build_state_json(char *out_json, size_t out_len, void *user_ctx) {
    const smart_light_state_t *st = (const smart_light_state_t *)user_ctx;
    int n = snprintf(
        out_json,
        out_len,
        "{\"connectivity\":\"ONLINE\",\"power\":\"%s\",\"brightness\":%d}",
        st->power_on ? "ON" : "OFF",
        st->brightness_pct
    );
    return (n > 0 && (size_t)n < out_len) ? ESP_OK : ESP_ERR_NO_MEM;
}

static void smart_light_handle_command(
    const nova_iot_command_t *cmd,
    nova_iot_command_result_t *result,
    void *user_ctx
) {
    smart_light_state_t *st = (smart_light_state_t *)user_ctx;

    if (strcmp(cmd->action, "TURN_ON") == 0) {
        st->power_on = true;
        if (st->brightness_pct <= 0) {
            st->brightness_pct = 100;
        }
        if (smart_light_apply_pwm(st) != ESP_OK) {
            result->status = NOVA_IOT_ACK_ERROR;
            snprintf(result->error_code, sizeof(result->error_code), "PWM_HARDWARE_ERROR");
            snprintf(result->error_message, sizeof(result->error_message), "Failed to update LEDC PWM duty.");
            return;
        }
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else if (strcmp(cmd->action, "TURN_OFF") == 0) {
        st->power_on = false;
        if (smart_light_apply_pwm(st) != ESP_OK) {
            result->status = NOVA_IOT_ACK_ERROR;
            snprintf(result->error_code, sizeof(result->error_code), "PWM_HARDWARE_ERROR");
            snprintf(result->error_message, sizeof(result->error_message), "Failed to set LEDC PWM duty to 0.");
            return;
        }
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else if (strcmp(cmd->action, "SET_BRIGHTNESS") == 0) {
        int brightness = -1;
        if (!cmd->has_parameters ||
            !nova_iot_json_get_int(cmd->parameters_json, "brightness", &brightness) ||
            brightness < 0 || brightness > 100) {
            result->status = NOVA_IOT_ACK_REJECTED;
            snprintf(result->error_code, sizeof(result->error_code), "INVALID_BRIGHTNESS");
            snprintf(result->error_message, sizeof(result->error_message), "brightness must be an integer in 0..100.");
            (void)smart_light_build_state_json(result->resulting_state_json, sizeof(result->resulting_state_json), st);
            return;
        }
        st->brightness_pct = brightness;
        st->power_on = (brightness > 0);
        if (smart_light_apply_pwm(st) != ESP_OK) {
            result->status = NOVA_IOT_ACK_ERROR;
            snprintf(result->error_code, sizeof(result->error_code), "PWM_HARDWARE_ERROR");
            snprintf(result->error_message, sizeof(result->error_message), "Failed to apply PWM brightness.");
            return;
        }
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else if (strcmp(cmd->action, "SYNC_STATE") == 0) {
        result->status = NOVA_IOT_ACK_SUCCESS;
    } else {
        result->status = NOVA_IOT_ACK_REJECTED;
        snprintf(result->error_code, sizeof(result->error_code), "UNSUPPORTED_ACTION");
        snprintf(result->error_message, sizeof(result->error_message), "Action is not supported by smart-light node.");
    }

    (void)smart_light_build_state_json(result->resulting_state_json, sizeof(result->resulting_state_json), st);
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
        vTaskDelay(pdMS_TO_TICKS(NOVA_LIGHT_TELEMETRY_MS));
        if (!s_mqtt_ctx.connected) {
            continue;
        }
        uint64_t uptime_sec = (uint64_t)(esp_timer_get_time() / 1000000LL);
        nova_iot_metric_t metrics[2] = {
            {
                .key = "power",
                .type = NOVA_IOT_METRIC_STRING,
                .value.s = s_light.power_on ? "ON" : "OFF"
            },
            {
                .key = "brightness",
                .type = NOVA_IOT_METRIC_INT,
                .value.i = (int64_t)s_light.brightness_pct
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

    ESP_LOGI(TAG, "Initializing low-voltage LEDC PWM on GPIO%d (3.3V/5V DC ONLY)", NOVA_LIGHT_PWM_GPIO);
    ESP_ERROR_CHECK(smart_light_pwm_init());
    ESP_ERROR_CHECK(smart_light_apply_pwm(&s_light));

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

    ESP_ERROR_CHECK(nova_iot_mqtt_init(&s_mqtt_ctx, &cfg, smart_light_handle_command, smart_light_build_state_json, &s_light));
    ESP_ERROR_CHECK(nova_iot_mqtt_start(&s_mqtt_ctx));

    xTaskCreate(telemetry_task, "light_telemetry", 4096, NULL, 5, NULL);
}
