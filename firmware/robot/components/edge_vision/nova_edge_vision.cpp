#include "nova_edge_vision.h"

#include <string.h>
#include "sdkconfig.h"

#ifdef CONFIG_NOVA_EDGE_VISION_ENABLE
#include "esp_log.h"
#include "esp_timer.h"
#include "human_face_detect.hpp"
#include "dl_image_define.hpp"

static const char *TAG = "nova_edge_vision";
static HumanFaceDetect *s_detector = nullptr;

esp_err_t nova_edge_vision_init(void) {
    if (s_detector) {
        return ESP_OK;
    }
    s_detector = new HumanFaceDetect();
    if (!s_detector) {
        return ESP_ERR_NO_MEM;
    }
    ESP_LOGI(TAG, "HumanFaceDetect (ESP-DL) initialized");
    return ESP_OK;
}

esp_err_t nova_edge_vision_detect_rgb565(const uint16_t *rgb565,
                                         int width,
                                         int height,
                                         nova_face_result_t *out_res) {
    if (!rgb565 || width <= 0 || height <= 0 || !out_res) {
        return ESP_ERR_INVALID_ARG;
    }
    memset(out_res, 0, sizeof(*out_res));
    out_res->frame_w = width;
    out_res->frame_h = height;

    if (!s_detector) {
        return ESP_ERR_INVALID_STATE;
    }

    int64_t t0 = esp_timer_get_time();
    dl::image::img_t img = {
        .data = (void *)rgb565,
        .width = (uint16_t)width,
        .height = (uint16_t)height,
        .pix_type = dl::image::DL_IMAGE_PIX_TYPE_RGB565BE,
    };

    auto &results = s_detector->run(img);
    int64_t t1 = esp_timer_get_time();
    out_res->infer_ms = (t1 - t0) / 1000;

    float best_score = -1.0f;
    for (const auto &res : results) {
        if (res.score > best_score) {
            best_score = res.score;
            out_res->detected = true;
            out_res->score = res.score;
            out_res->x1 = res.box[0];
            out_res->y1 = res.box[1];
            out_res->x2 = res.box[2];
            out_res->y2 = res.box[3];
        }
    }

    if (out_res->detected) {
        int cx = (out_res->x1 + out_res->x2) / 2;
        int cy = (out_res->y1 + out_res->y2) / 2;
        int half_w = width / 2 > 0 ? width / 2 : 1;
        int half_h = height / 2 > 0 ? height / 2 : 1;
        int gx = ((half_w - cx) * 100) / half_w;
        int gy = ((cy - half_h) * 100) / half_h;
        if (gx < -100) gx = -100;
        if (gx > 100) gx = 100;
        if (gy < -100) gy = -100;
        if (gy > 100) gy = 100;
        out_res->gaze_x = (int8_t)gx;
        out_res->gaze_y = (int8_t)gy;
    }
    return ESP_OK;
}

esp_err_t nova_edge_vision_deinit(void) {
    if (s_detector) {
        delete s_detector;
        s_detector = nullptr;
    }
    return ESP_OK;
}

bool nova_edge_vision_is_ready(void) {
    return s_detector != nullptr;
}

#else /* !CONFIG_NOVA_EDGE_VISION_ENABLE */

esp_err_t nova_edge_vision_init(void) {
    return ESP_ERR_NOT_SUPPORTED;
}

esp_err_t nova_edge_vision_detect_rgb565(const uint16_t *rgb565,
                                         int width,
                                         int height,
                                         nova_face_result_t *out_res) {
    (void)rgb565;
    (void)width;
    (void)height;
    if (out_res) {
        memset(out_res, 0, sizeof(*out_res));
    }
    return ESP_ERR_NOT_SUPPORTED;
}

esp_err_t nova_edge_vision_deinit(void) {
    return ESP_ERR_NOT_SUPPORTED;
}

bool nova_edge_vision_is_ready(void) {
    return false;
}

#endif /* CONFIG_NOVA_EDGE_VISION_ENABLE */
