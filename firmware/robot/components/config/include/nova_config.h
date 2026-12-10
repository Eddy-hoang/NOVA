#pragma once

#include <stdbool.h>
#include "esp_err.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    char wifi_ssid[33];
    char wifi_password[65];
    char backend_base_url[128];   /* e.g. http://192.168.1.10:8080/api/v1 */
    char robot_id[40];
    char tenant_id[40];
    char device_token[128];
    char conversation_id[40];
    int  volume;
    int  brightness;
} nova_runtime_config_t;

esp_err_t nova_config_init(void);
esp_err_t nova_config_load(nova_runtime_config_t *out_cfg);
esp_err_t nova_config_save_wifi(const char *ssid, const char *password, const char *backend_base_url);
esp_err_t nova_config_save_credentials(const char *robot_id,
                                       const char *tenant_id,
                                       const char *device_token);
esp_err_t nova_config_save_settings(int volume, int brightness);
esp_err_t nova_config_factory_reset(void);

#ifdef __cplusplus
}
#endif
