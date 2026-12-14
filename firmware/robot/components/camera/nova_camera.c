#include "nova_camera.h"

#include <string.h>

#include "esp_heap_caps.h"
#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "nova_board_config.h"
#include "nova_emotion.h"

static const char *TAG = "nova_camera";
static nova_camera_privacy_cb_t s_privacy_cb = NULL;
static void *s_privacy_ctx = NULL;
static bool s_privacy_hold = false;

static void notify_privacy(bool cam_active) {
    nova_emotion_set_cam_active(cam_active);
    if (s_privacy_cb) {
        s_privacy_cb(cam_active, s_privacy_ctx);
    }
}

void nova_camera_set_privacy_cb(nova_camera_privacy_cb_t cb, void *user_ctx) {
    s_privacy_cb = cb;
    s_privacy_ctx = user_ctx;
}

void nova_camera_set_privacy_hold(bool hold) {
    s_privacy_hold = hold;
    notify_privacy(hold);
}

void nova_camera_free_buffer(void *buf) {
    if (buf) {
        free(buf);
    }
}

#ifdef CONFIG_NOVA_CAMERA_VERIFIED

#include "driver/ledc.h"
#include "esp_camera.h"
#include "img_converters.h"

static SemaphoreHandle_t s_cam_mutex = NULL;
static bool s_initialized = false;
static nova_camera_mode_t s_active_mode = NOVA_CAMERA_MODE_JPEG;
static bool s_sw_jpeg_fallback = false;
static char s_sensor_name[24] = "UNKNOWN";

static const char *pid_to_sensor_name(uint16_t pid) {
    switch (pid) {
        case OV3660_PID: return "OV3660";
        case OV2640_PID: return "OV2640";
        case OV5640_PID: return "OV5640";
        case GC2145_PID: return "GC2145";
        case GC032A_PID: return "GC032A";
        case GC0308_PID: return "GC0308";
        case BF3005_PID: return "BF3005";
        default:         return "OTHER";
    }
}

static camera_config_t build_camera_config(pixformat_t pixfmt, framesize_t framesize, int jpeg_quality) {
    camera_config_t cfg = {
        .pin_pwdn = -1,
        .pin_reset = -1,
        .pin_xclk = NOVA_PIN_CAM_XCLK,
        .pin_sccb_sda = NOVA_PIN_CAM_SIOD,
        .pin_sccb_scl = NOVA_PIN_CAM_SIOC,
        .pin_d7 = NOVA_PIN_CAM_D7,
        .pin_d6 = NOVA_PIN_CAM_D6,
        .pin_d5 = NOVA_PIN_CAM_D5,
        .pin_d4 = NOVA_PIN_CAM_D4,
        .pin_d3 = NOVA_PIN_CAM_D3,
        .pin_d2 = NOVA_PIN_CAM_D2,
        .pin_d1 = NOVA_PIN_CAM_D1,
        .pin_d0 = NOVA_PIN_CAM_D0,
        .pin_vsync = NOVA_PIN_CAM_VSYNC,
        .pin_href = NOVA_PIN_CAM_HREF,
        .pin_pclk = NOVA_PIN_CAM_PCLK,
        .xclk_freq_hz = 20000000,
        /* LEDC_TIMER_0 / LEDC_CHANNEL_0 are reserved by nova_display.c backlight PWM */
        .ledc_timer = LEDC_TIMER_1,
        .ledc_channel = LEDC_CHANNEL_1,
        .pixel_format = pixfmt,
        .frame_size = framesize,
        .jpeg_quality = jpeg_quality,
        .fb_count = 1,
        .fb_location = CAMERA_FB_IN_PSRAM,
        .grab_mode = CAMERA_GRAB_LATEST,
        .sccb_i2c_port = 0,
    };
    return cfg;
}

esp_err_t nova_camera_init_mode(nova_camera_mode_t mode) {
    if (!s_cam_mutex) {
        s_cam_mutex = xSemaphoreCreateMutex();
        if (!s_cam_mutex) {
            return ESP_ERR_NO_MEM;
        }
    }

    if (s_initialized) {
        if (s_active_mode == mode) {
            return ESP_OK;
        }
        (void)nova_camera_deinit();
    }

    if (xSemaphoreTake(s_cam_mutex, pdMS_TO_TICKS(3000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    s_sw_jpeg_fallback = false;
    pixformat_t req_fmt = (mode == NOVA_CAMERA_MODE_RGB565) ? PIXFORMAT_RGB565 : PIXFORMAT_JPEG;
    framesize_t req_size = (mode == NOVA_CAMERA_MODE_RGB565) ? FRAMESIZE_QVGA : FRAMESIZE_VGA;

    camera_config_t cfg = build_camera_config(req_fmt, req_size, 12);
    esp_err_t err = esp_camera_init(&cfg);
    if (err != ESP_OK && mode == NOVA_CAMERA_MODE_JPEG) {
        ESP_LOGW(TAG, "Hardware JPEG init failed (%s); falling back to RGB565 + software JPEG",
                 esp_err_to_name(err));
        (void)esp_camera_deinit();
        cfg = build_camera_config(PIXFORMAT_RGB565, FRAMESIZE_QVGA, 12);
        err = esp_camera_init(&cfg);
        if (err == ESP_OK) {
            s_sw_jpeg_fallback = true;
        }
    }

    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_camera_init failed: %s (XCLK=%d PCLK=%d VSYNC=%d HREF=%d SIOD=%d SIOC=%d)",
                 esp_err_to_name(err),
                 NOVA_PIN_CAM_XCLK, NOVA_PIN_CAM_PCLK, NOVA_PIN_CAM_VSYNC,
                 NOVA_PIN_CAM_HREF, NOVA_PIN_CAM_SIOD, NOVA_PIN_CAM_SIOC);
        xSemaphoreGive(s_cam_mutex);
        return err;
    }

    sensor_t *sensor = esp_camera_sensor_get();
    if (sensor) {
        uint16_t pid = sensor->id.PID;
        const char *label = pid_to_sensor_name(pid);
        snprintf(s_sensor_name, sizeof(s_sensor_name), "%s", label);
        ESP_LOGI(TAG, "Camera sensor detected: %s (PID=0x%04X, MIDH=0x%02X, MIDL=0x%02X, VER=0x%02X)",
                 s_sensor_name, pid, sensor->id.MIDH, sensor->id.MIDL, sensor->id.VER);

        /* Sensors like GC2145 output RGB565/YUV rather than hardware JPEG */
        if (mode == NOVA_CAMERA_MODE_JPEG && !s_sw_jpeg_fallback && pid == GC2145_PID) {
            ESP_LOGI(TAG, "GC2145 detected; switching to RGB565 + fmt2jpg software JPEG");
            (void)esp_camera_deinit();
            cfg = build_camera_config(PIXFORMAT_RGB565, FRAMESIZE_VGA, 12);
            err = esp_camera_init(&cfg);
            if (err != ESP_OK) {
                cfg = build_camera_config(PIXFORMAT_RGB565, FRAMESIZE_QVGA, 12);
                err = esp_camera_init(&cfg);
            }
            if (err != ESP_OK) {
                ESP_LOGE(TAG, "GC2145 RGB565 fallback init failed: %s", esp_err_to_name(err));
                xSemaphoreGive(s_cam_mutex);
                return err;
            }
            s_sw_jpeg_fallback = true;
        }

        if (pid == OV3660_PID) {
            sensor->set_vflip(sensor, 1);
            sensor->set_brightness(sensor, 1);
            sensor->set_saturation(sensor, 0);
        }
    } else {
        snprintf(s_sensor_name, sizeof(s_sensor_name), "GENERIC");
    }

    s_active_mode = mode;
    s_initialized = true;
    notify_privacy(s_privacy_hold);
    ESP_LOGI(TAG, "Camera ready (mode=%s, sw_jpeg=%d, sensor=%s)",
             mode == NOVA_CAMERA_MODE_RGB565 ? "RGB565" : "JPEG",
             s_sw_jpeg_fallback ? 1 : 0,
             s_sensor_name);
    xSemaphoreGive(s_cam_mutex);
    return ESP_OK;
}

esp_err_t nova_camera_init(void) {
    return nova_camera_init_mode(NOVA_CAMERA_MODE_JPEG);
}

esp_err_t nova_camera_capture_jpeg_timeout(uint8_t **out_jpg, size_t *out_len, uint32_t timeout_ms) {
    (void)timeout_ms;
    if (!out_jpg || !out_len) return ESP_ERR_INVALID_ARG;
    *out_jpg = NULL;
    *out_len = 0;

    if (!s_initialized || !s_cam_mutex) {
        return ESP_ERR_INVALID_STATE;
    }

    if (xSemaphoreTake(s_cam_mutex, pdMS_TO_TICKS(3000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    notify_privacy(true);
    camera_fb_t *fb = esp_camera_fb_get();
    /* Grab once more when stale buffer is queued so captured frame reflects current scene */
    if (fb) {
        esp_camera_fb_return(fb);
        fb = esp_camera_fb_get();
    }
    notify_privacy(s_privacy_hold);

    if (!fb) {
        xSemaphoreGive(s_cam_mutex);
        ESP_LOGW(TAG, "esp_camera_fb_get returned NULL");
        return ESP_ERR_TIMEOUT;
    }

    if (fb->format == PIXFORMAT_JPEG) {
        if (fb->len < 4 || fb->buf[0] != 0xFF || fb->buf[1] != 0xD8) {
            size_t bad_len = fb->len;
            esp_camera_fb_return(fb);
            xSemaphoreGive(s_cam_mutex);
            ESP_LOGW(TAG, "Invalid JPEG SOI marker (bytes=%u)", (unsigned)bad_len);
            return ESP_ERR_INVALID_RESPONSE;
        }
        uint8_t *copy = heap_caps_malloc(fb->len, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
        if (!copy) {
            copy = malloc(fb->len);
        }
        if (!copy) {
            esp_camera_fb_return(fb);
            xSemaphoreGive(s_cam_mutex);
            return ESP_ERR_NO_MEM;
        }
        memcpy(copy, fb->buf, fb->len);
        *out_len = fb->len;
        *out_jpg = copy;
        esp_camera_fb_return(fb);
        xSemaphoreGive(s_cam_mutex);
        return ESP_OK;
    }

    uint8_t *jpg_buf = NULL;
    size_t jpg_len = 0;
    bool converted = frame2jpg(fb, 80, &jpg_buf, &jpg_len);
    esp_camera_fb_return(fb);
    xSemaphoreGive(s_cam_mutex);

    if (!converted || !jpg_buf || jpg_len < 4) {
        free(jpg_buf);
        ESP_LOGE(TAG, "frame2jpg conversion failed");
        return ESP_FAIL;
    }

    *out_jpg = jpg_buf;
    *out_len = jpg_len;
    return ESP_OK;
}

esp_err_t nova_camera_capture_jpeg(uint8_t **out_jpg, size_t *out_len) {
    return nova_camera_capture_jpeg_timeout(out_jpg, out_len, NOVA_CAMERA_DEFAULT_TIMEOUT_MS);
}

esp_err_t nova_camera_capture_rgb565(uint16_t **out_rgb565, int *out_w, int *out_h, uint32_t timeout_ms) {
    (void)timeout_ms;
    if (!out_rgb565 || !out_w || !out_h) return ESP_ERR_INVALID_ARG;
    *out_rgb565 = NULL;
    *out_w = 0;
    *out_h = 0;

    if (!s_initialized || !s_cam_mutex) {
        return ESP_ERR_INVALID_STATE;
    }

    if (xSemaphoreTake(s_cam_mutex, pdMS_TO_TICKS(3000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    notify_privacy(true);
    camera_fb_t *fb = esp_camera_fb_get();
    notify_privacy(s_privacy_hold);

    if (!fb) {
        xSemaphoreGive(s_cam_mutex);
        return ESP_ERR_TIMEOUT;
    }
    if (fb->format != PIXFORMAT_RGB565 || fb->len == 0) {
        esp_camera_fb_return(fb);
        xSemaphoreGive(s_cam_mutex);
        return ESP_ERR_INVALID_STATE;
    }

    uint16_t *copy = heap_caps_malloc(fb->len, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!copy) {
        copy = malloc(fb->len);
    }
    if (!copy) {
        esp_camera_fb_return(fb);
        xSemaphoreGive(s_cam_mutex);
        return ESP_ERR_NO_MEM;
    }

    memcpy(copy, fb->buf, fb->len);
    *out_w = (int)fb->width;
    *out_h = (int)fb->height;
    *out_rgb565 = copy;
    esp_camera_fb_return(fb);
    xSemaphoreGive(s_cam_mutex);
    return ESP_OK;
}

const char *nova_camera_sensor_name(void) {
    return (s_sensor_name[0] != '\0') ? s_sensor_name : "NONE";
}

esp_err_t nova_camera_deinit(void) {
    s_privacy_hold = false;
    notify_privacy(false);
    if (s_cam_mutex) {
        (void)xSemaphoreTake(s_cam_mutex, pdMS_TO_TICKS(2000));
    }
    if (s_initialized) {
        (void)esp_camera_deinit();
        s_initialized = false;
    }
    if (s_cam_mutex) {
        xSemaphoreGive(s_cam_mutex);
    }
    return ESP_OK;
}

bool nova_camera_is_initialized(void) {
    return s_initialized;
}

#else /* !CONFIG_NOVA_CAMERA_VERIFIED */

esp_err_t nova_camera_init_mode(nova_camera_mode_t mode) {
    (void)mode;
    s_privacy_hold = false;
    notify_privacy(false);
    ESP_LOGW(TAG, "Camera driver disabled (CONFIG_NOVA_CAMERA_VERIFIED=n; DVP pinout pending physical verification)");
    return ESP_ERR_NOT_SUPPORTED;
}

esp_err_t nova_camera_init(void) {
    return nova_camera_init_mode(NOVA_CAMERA_MODE_JPEG);
}

esp_err_t nova_camera_capture_jpeg_timeout(uint8_t **out_jpg, size_t *out_len, uint32_t timeout_ms) {
    (void)timeout_ms;
    if (out_jpg) *out_jpg = NULL;
    if (out_len) *out_len = 0;
    notify_privacy(false);
    return ESP_ERR_NOT_SUPPORTED;
}

esp_err_t nova_camera_capture_jpeg(uint8_t **out_jpg, size_t *out_len) {
    return nova_camera_capture_jpeg_timeout(out_jpg, out_len, NOVA_CAMERA_DEFAULT_TIMEOUT_MS);
}

esp_err_t nova_camera_capture_rgb565(uint16_t **out_rgb565, int *out_w, int *out_h, uint32_t timeout_ms) {
    (void)timeout_ms;
    if (out_rgb565) *out_rgb565 = NULL;
    if (out_w) *out_w = 0;
    if (out_h) *out_h = 0;
    notify_privacy(false);
    return ESP_ERR_NOT_SUPPORTED;
}

const char *nova_camera_sensor_name(void) {
    return "NONE";
}

esp_err_t nova_camera_deinit(void) {
    s_privacy_hold = false;
    notify_privacy(false);
    return ESP_ERR_NOT_SUPPORTED;
}

bool nova_camera_is_initialized(void) {
    return false;
}

#endif /* CONFIG_NOVA_CAMERA_VERIFIED */
