#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "esp_err.h"
#include "sdkconfig.h"

#ifdef __cplusplus
extern "C" {
#endif

#define NOVA_CAMERA_DEFAULT_WIDTH          640
#define NOVA_CAMERA_DEFAULT_HEIGHT         480
#define NOVA_CAMERA_DEFAULT_TIMEOUT_MS     3000

/** Optional privacy state callback invoked before/after on-demand capture. */
typedef void (*nova_camera_privacy_cb_t)(bool cam_active, void *user_ctx);

/** Register a privacy indicator callback (in addition to nova_emotion cam_active state). */
void nova_camera_set_privacy_cb(nova_camera_privacy_cb_t cb, void *user_ctx);

/**
 * Initialize OV3660 + ESP32-S3 DVP camera subsystem (no streaming started).
 * Returns ESP_ERR_NOT_SUPPORTED when CONFIG_NOVA_CAMERA_VERIFIED is disabled.
 */
esp_err_t nova_camera_init(void);

/**
 * Capture a single on-demand JPEG frame into a PSRAM-allocated buffer using
 * the default timeout (NOVA_CAMERA_DEFAULT_TIMEOUT_MS).
 * Caller must free *out_jpg via `nova_camera_free_buffer(*out_jpg)` (or `free()`).
 * Returns ESP_ERR_NOT_SUPPORTED when CONFIG_NOVA_CAMERA_VERIFIED is disabled.
 */
esp_err_t nova_camera_capture_jpeg(uint8_t **out_jpg, size_t *out_len);

/** Capture a single on-demand JPEG frame with an explicit timeout in ms. */
esp_err_t nova_camera_capture_jpeg_timeout(uint8_t **out_jpg, size_t *out_len, uint32_t timeout_ms);

/** Free a JPEG buffer returned by `nova_camera_capture_jpeg*()`. */
void nova_camera_free_buffer(uint8_t *jpg_buf);

/** Deinitialize camera hardware and release I2C/DVP resources. */
esp_err_t nova_camera_deinit(void);

/** Return true if camera hardware is initialized and ready for on-demand capture. */
bool nova_camera_is_initialized(void);

#ifdef __cplusplus
}
#endif
