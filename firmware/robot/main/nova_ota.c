#include "nova_ota.h"
#include "nova_ota_policy.h"
#include <stdlib.h>
#include <string.h>
#include "esp_crt_bundle.h"
#include "esp_http_client.h"
#include "esp_log.h"
#include "esp_ota_ops.h"
#include "esp_timer.h"
#include "mbedtls/sha256.h"

/* Called only by the physical UART console, with metadata from a trusted staged manifest. */
esp_err_t nova_ota_install(const char *url, const char *size, const char *digest) {
    if (!url || strncmp(url, "https://", 8) || !size || !*size || !digest ||
        strlen(digest) != 64 || strspn(digest, "0123456789abcdefABCDEF") != 64 ||
        strspn(size, "0123456789") != strlen(size)) return ESP_ERR_INVALID_ARG;
#ifndef CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE
    return ESP_ERR_NOT_SUPPORTED;
#endif

    const esp_partition_t *slot = esp_ota_get_next_update_partition(NULL);
    unsigned long expected = strtoul(size, NULL, 10);
    if (!slot || expected == 0 || expected > slot->size) return ESP_ERR_INVALID_SIZE;
    esp_http_client_config_t config = {
        .url = url, .crt_bundle_attach = esp_crt_bundle_attach,
        .timeout_ms = 10000, .disable_auto_redirect = true,
    };
    esp_http_client_handle_t client = esp_http_client_init(&config);
    if (!client) return ESP_ERR_NO_MEM;
    esp_err_t err = esp_http_client_open(client, 0);
    if (err == ESP_OK && (esp_http_client_fetch_headers(client) != expected ||
                          esp_http_client_get_status_code(client) != 200)) err = ESP_FAIL;
    esp_ota_handle_t handle = 0;
    if (err == ESP_OK) err = esp_ota_begin(slot, expected, &handle);
    unsigned char buf[1024];
    size_t offset = 0;
    while (err == ESP_OK && offset < expected) {
        int n = esp_http_client_read(client, (char *)buf, sizeof(buf));
        if (n <= 0 || (unsigned)n > expected - offset) {
            err = ESP_ERR_INVALID_SIZE;
            break;
        }
        err = esp_ota_write(handle, buf, n);
        offset += n;
    }
    esp_http_client_cleanup(client);
    if (err != ESP_OK) {
        if (handle) esp_ota_abort(handle);
        return err;
    }
    err = esp_ota_end(handle);
    mbedtls_sha256_context hash;
    mbedtls_sha256_init(&hash);
    if (err == ESP_OK && mbedtls_sha256_starts(&hash, 0)) err = ESP_FAIL;
    for (offset = 0; err == ESP_OK && offset < expected;) {
        size_t len = expected - offset < sizeof(buf) ? expected - offset : sizeof(buf);
        err = esp_partition_read(slot, offset, buf, len);
        if (err == ESP_OK && mbedtls_sha256_update(&hash, buf, len)) err = ESP_FAIL;
        offset += len;
    }
    unsigned char actual[32];
    if (err == ESP_OK && mbedtls_sha256_finish(&hash, actual)) err = ESP_FAIL;
    mbedtls_sha256_free(&hash);
    for (size_t i = 0; err == ESP_OK && i < sizeof(actual); ++i) {
        char hex[] = {digest[2*i], digest[2*i+1], 0};
        if (actual[i] != strtoul(hex, NULL, 16)) err = ESP_ERR_INVALID_CRC;
    }
    return err == ESP_OK ? esp_ota_set_boot_partition(slot) : err;
}

void nova_ota_check_boot(bool healthy) {
    esp_ota_img_states_t state;
    if (esp_ota_get_state_partition(esp_ota_get_running_partition(), &state) != ESP_OK) return;
    nova_ota_decision_t decision = nova_ota_decide(
        state == ESP_OTA_IMG_PENDING_VERIFY, healthy, esp_timer_get_time());
    if (decision == NOVA_OTA_WAIT) return;
    esp_err_t err;
    if (decision == NOVA_OTA_ACCEPT) {
        err = esp_ota_mark_app_valid_cancel_rollback();
    } else {
        err = esp_ota_mark_app_invalid_rollback_and_reboot();
    }
    ESP_LOGI("nova_ota", "Boot verification: %s", esp_err_to_name(err));
}
