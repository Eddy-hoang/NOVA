#include "nova_config.h"

#include <string.h>
#include "esp_log.h"
#include "nvs.h"
#include "nvs_flash.h"
#include "sdkconfig.h"

static const char *TAG = "nova_cfg";
static const char *NVS_NS = "nova_cfg";

static void read_nvs_str(nvs_handle_t h, const char *key, char *dst, size_t max_len, const char *fallback) {
    size_t len = max_len;
    if (nvs_get_str(h, key, dst, &len) != ESP_OK) {
        strncpy(dst, fallback ? fallback : "", max_len - 1);
        dst[max_len - 1] = '\0';
    }
}

esp_err_t nova_config_init(void) {
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_LOGW(TAG, "NVS partition truncated, re-initializing");
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    return err;
}

esp_err_t nova_config_load(nova_runtime_config_t *out_cfg) {
    if (!out_cfg) {
        return ESP_ERR_INVALID_ARG;
    }
    memset(out_cfg, 0, sizeof(*out_cfg));
    out_cfg->volume = 70;
    out_cfg->brightness = 80;

    nvs_handle_t h;
    esp_err_t err = nvs_open(NVS_NS, NVS_READONLY, &h);
    if (err == ESP_OK) {
        read_nvs_str(h, "wifi_ssid", out_cfg->wifi_ssid, sizeof(out_cfg->wifi_ssid), "");
        read_nvs_str(h, "wifi_pass", out_cfg->wifi_password, sizeof(out_cfg->wifi_password), "");
        read_nvs_str(h, "backend_url", out_cfg->backend_base_url, sizeof(out_cfg->backend_base_url), CONFIG_NOVA_DEFAULT_BACKEND_URL);
        read_nvs_str(h, "robot_id", out_cfg->robot_id, sizeof(out_cfg->robot_id), "");
        read_nvs_str(h, "tenant_id", out_cfg->tenant_id, sizeof(out_cfg->tenant_id), "");
        read_nvs_str(h, "dev_token", out_cfg->device_token, sizeof(out_cfg->device_token), "");
        read_nvs_str(h, "conv_id", out_cfg->conversation_id, sizeof(out_cfg->conversation_id), "");
        int32_t v = 70, b = 80;
        if (nvs_get_i32(h, "volume", &v) == ESP_OK) out_cfg->volume = (int)v;
        if (nvs_get_i32(h, "brightness", &b) == ESP_OK) out_cfg->brightness = (int)b;
        nvs_close(h);
    } else {
        strncpy(out_cfg->backend_base_url, CONFIG_NOVA_DEFAULT_BACKEND_URL, sizeof(out_cfg->backend_base_url) - 1);
    }
    return ESP_OK;
}

esp_err_t nova_config_save_wifi(const char *ssid, const char *password, const char *backend_base_url) {
    if (!ssid || ssid[0] == '\0') {
        return ESP_ERR_INVALID_ARG;
    }
    nvs_handle_t h;
    esp_err_t err = nvs_open(NVS_NS, NVS_READWRITE, &h);
    if (err != ESP_OK) return err;
    nvs_set_str(h, "wifi_ssid", ssid);
    nvs_set_str(h, "wifi_pass", password ? password : "");
    if (backend_base_url && backend_base_url[0] != '\0') {
        nvs_set_str(h, "backend_url", backend_base_url);
    }
    err = nvs_commit(h);
    nvs_close(h);
    ESP_LOGI(TAG, "Saved Wi-Fi configuration to NVS (ssid=%s, password redacted)", ssid);
    return err;
}

esp_err_t nova_config_save_credentials(const char *robot_id,
                                       const char *tenant_id,
                                       const char *device_token) {
    nvs_handle_t h;
    esp_err_t err = nvs_open(NVS_NS, NVS_READWRITE, &h);
    if (err != ESP_OK) return err;
    if (robot_id) nvs_set_str(h, "robot_id", robot_id);
    if (tenant_id) nvs_set_str(h, "tenant_id", tenant_id);
    if (device_token) nvs_set_str(h, "dev_token", device_token);
    err = nvs_commit(h);
    nvs_close(h);
    ESP_LOGI(TAG, "Saved provisioned robot credentials to NVS (token redacted)");
    return err;
}

esp_err_t nova_config_save_settings(int volume, int brightness) {
    nvs_handle_t h;
    esp_err_t err = nvs_open(NVS_NS, NVS_READWRITE, &h);
    if (err != ESP_OK) return err;
    nvs_set_i32(h, "volume", (int32_t)volume);
    nvs_set_i32(h, "brightness", (int32_t)brightness);
    err = nvs_commit(h);
    nvs_close(h);
    return err;
}

esp_err_t nova_config_factory_reset(void) {
    nvs_handle_t h;
    esp_err_t err = nvs_open(NVS_NS, NVS_READWRITE, &h);
    if (err != ESP_OK) return err;
    err = nvs_erase_all(h);
    if (err == ESP_OK) {
        err = nvs_commit(h);
    }
    nvs_close(h);
    ESP_LOGW(TAG, "NOVA NVS namespace cleared (factory reset)");
    return err;
}
