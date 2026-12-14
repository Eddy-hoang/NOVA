#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "esp_err.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    bool detected;
    float score;
    int x1;
    int y1;
    int x2;
    int y2;
    int frame_w;
    int frame_h;
    int8_t gaze_x;
    int8_t gaze_y;
    int64_t infer_ms;
} nova_face_result_t;

/**
 * Initialize on-device ESP-WHO / ESP-DL HumanFaceDetect engine.
 * Returns ESP_ERR_NOT_SUPPORTED when CONFIG_NOVA_EDGE_VISION_ENABLE is disabled.
 */
esp_err_t nova_edge_vision_init(void);

/** Run on-device face detection on a camera RGB565 frame. */
esp_err_t nova_edge_vision_detect_rgb565(const uint16_t *rgb565,
                                         int width,
                                         int height,
                                         nova_face_result_t *out_res);

/** Deinitialize ESP-DL face detector and release allocated model buffers. */
esp_err_t nova_edge_vision_deinit(void);

/** Return true if HumanFaceDetect model is loaded and ready. */
bool nova_edge_vision_is_ready(void);

#ifdef __cplusplus
}
#endif
