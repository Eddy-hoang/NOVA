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

typedef enum {
    NOVA_CAMERA_MODE_JPEG = 0,
    NOVA_CAMERA_MODE_RGB565 = 1,
} nova_camera_mode_t;

/** Optional privacy state callback invoked before/after on-demand capture. */
typedef void (*nova_camera_privacy_cb_t)(bool cam_active, void *user_ctx);

/** Register a privacy indicator callback (in addition to nova_emotion cam_active state). */
void nova_camera_set_privacy_cb(nova_camera_privacy_cb_t cb, void *user_ctx);

/** Hold cam_active privacy indicator solidly ON across rapid face-track frames. */
void nova_camera_set_privacy_hold(bool hold);

/**
 * Initialize DVP camera subsystem in the requested pixel mode (no background stream).
 * Supports OV3660, GC2145, OV2640 via espressif/esp32-camera.
 * Returns ESP_ERR_NOT_SUPPORTED when CONFIG_NOVA_CAMERA_VERIFIED is disabled.
 */
esp_err_t nova_camera_init_mode(nova_camera_mode_t mode);

/** Initialize DVP camera in default JPEG snapshot mode (no streaming started). */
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

/**
 * Capture a single RGB565 frame (QVGA 320x240) into a PSRAM-allocated buffer for Edge AI.
 * Caller must free *out_rgb565 via `nova_camera_free_buffer(*out_rgb565)` (or `free()`).
 * Returns ESP_ERR_NOT_SUPPORTED when CONFIG_NOVA_CAMERA_VERIFIED is disabled.
 */
esp_err_t nova_camera_capture_rgb565(uint16_t **out_rgb565, int *out_w, int *out_h, uint32_t timeout_ms);

/** Return human-readable name of detected sensor (e.g. "OV3660", "GC2145", "OV2640", or "NONE"). */
const char *nova_camera_sensor_name(void);

/** Free a JPEG or RGB565 buffer returned by `nova_camera_capture_*()`. */
void nova_camera_free_buffer(void *buf);

/** Deinitialize camera hardware and release SCCB/DVP resources. */
esp_err_t nova_camera_deinit(void);

/** Return true if camera hardware is initialized and ready for capture. */
bool nova_camera_is_initialized(void);

#ifdef __cplusplus
}
#endif
