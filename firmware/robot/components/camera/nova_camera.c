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

void nova_camera_free_buffer(uint8_t *jpg_buf) {
    if (jpg_buf) {
        free(jpg_buf);
    }
}

#ifdef CONFIG_NOVA_CAMERA_VERIFIED

#include "driver/i2c_master.h"
#include "esp_cam_ctlr.h"
#include "esp_cam_ctlr_dvp.h"

#define OV3660_SCCB_ADDR_7BIT   0x3C
#define OV3660_REG_CHIP_ID_H    0x300A
#define OV3660_REG_CHIP_ID_L    0x300B
#define OV3660_CHIP_ID_H        0x36
#define OV3660_CHIP_ID_L        0x60

static SemaphoreHandle_t s_cam_mutex = NULL;
static SemaphoreHandle_t s_frame_sem = NULL;
static i2c_master_bus_handle_t s_sccb_bus = NULL;
static i2c_master_dev_handle_t s_sccb_dev = NULL;
static esp_cam_ctlr_handle_t s_dvp_handle = NULL;
static bool s_initialized = false;

static uint8_t *s_rx_buf = NULL;
static size_t s_rx_buf_cap = 0;
static volatile size_t s_rx_done_len = 0;

static bool IRAM_ATTR cam_on_get_new_trans(esp_cam_ctlr_handle_t handle,
                                             esp_cam_ctlr_trans_t *trans,
                                             void *user_data) {
    (void)handle;
    (void)user_data;
    if (s_rx_buf && s_rx_buf_cap > 0) {
        trans->buffer = s_rx_buf;
        trans->buflen = s_rx_buf_cap;
    } else {
        trans->buffer = NULL;
        trans->buflen = 0;
    }
    return false;
}

static bool IRAM_ATTR cam_on_trans_finished(esp_cam_ctlr_handle_t handle,
                                            esp_cam_ctlr_trans_t *trans,
                                            void *user_data) {
    (void)handle;
    (void)user_data;
    BaseType_t hp_woken = pdFALSE;
    s_rx_done_len = trans ? trans->received_size : 0;
    if (s_frame_sem) {
        xSemaphoreGiveFromISR(s_frame_sem, &hp_woken);
    }
    return hp_woken == pdTRUE;
}

static esp_err_t sccb_read_reg16(uint16_t reg, uint8_t *out_val) {
    uint8_t addr_buf[2] = {(uint8_t)(reg >> 8), (uint8_t)(reg & 0xFF)};
    return i2c_master_transmit_receive(s_sccb_dev, addr_buf, sizeof(addr_buf), out_val, 1, 200);
}

esp_err_t nova_camera_init(void) {
    if (s_initialized) {
        return ESP_OK;
    }
    if (!s_cam_mutex) {
        s_cam_mutex = xSemaphoreCreateMutex();
    }
    if (!s_frame_sem) {
        s_frame_sem = xSemaphoreCreateBinary();
    }
    if (!s_cam_mutex || !s_frame_sem) {
        return ESP_ERR_NO_MEM;
    }

    esp_cam_ctlr_dvp_pin_config_t pin_cfg = {
        .data_width = CAM_CTLR_DATA_WIDTH_8,
        .data_io = {
            NOVA_PIN_CAM_D0, NOVA_PIN_CAM_D1, NOVA_PIN_CAM_D2, NOVA_PIN_CAM_D3,
            NOVA_PIN_CAM_D4, NOVA_PIN_CAM_D5, NOVA_PIN_CAM_D6, NOVA_PIN_CAM_D7,
        },
        .vsync_io = NOVA_PIN_CAM_VSYNC,
        .de_io = NOVA_PIN_CAM_HREF,
        .pclk_io = NOVA_PIN_CAM_PCLK,
        .xclk_io = NOVA_PIN_CAM_XCLK,
    };

    esp_cam_ctlr_dvp_config_t dvp_cfg = {
        .ctlr_id = 0,
        .clk_src = CAM_CLK_SRC_DEFAULT,
        .h_res = NOVA_CAMERA_DEFAULT_WIDTH,
        .v_res = NOVA_CAMERA_DEFAULT_HEIGHT,
        .pic_format_jpeg = 1,
        .bk_buffer_dis = 1,
        .external_xtal = 0,
        .xclk_freq = 20000000,
        .dma_burst_size = 64,
        .pin = &pin_cfg,
    };

    esp_err_t err = esp_cam_new_dvp_ctlr(&dvp_cfg, &s_dvp_handle);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_cam_new_dvp_ctlr failed: %s", esp_err_to_name(err));
        return err;
    }

    esp_cam_ctlr_evt_cbs_t cbs = {
        .on_get_new_trans = cam_on_get_new_trans,
        .on_trans_finished = cam_on_trans_finished,
    };
    err = esp_cam_ctlr_register_event_callbacks(s_dvp_handle, &cbs, NULL);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_cam_ctlr_register_event_callbacks failed: %s", esp_err_to_name(err));
        nova_camera_deinit();
        return err;
    }

    err = esp_cam_ctlr_enable(s_dvp_handle);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_cam_ctlr_enable failed: %s", esp_err_to_name(err));
        nova_camera_deinit();
        return err;
    }

    i2c_master_bus_config_t bus_cfg = {
        .i2c_port = -1,
        .sda_io_num = NOVA_PIN_CAM_SIOD,
        .scl_io_num = NOVA_PIN_CAM_SIOC,
        .clk_source = I2C_CLK_SRC_DEFAULT,
        .glitch_ignore_cnt = 7,
        .flags.enable_internal_pullup = true,
    };
    err = i2c_new_master_bus(&bus_cfg, &s_sccb_bus);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "SCCB I2C bus init failed (SIOD=%d SIOC=%d): %s",
                 NOVA_PIN_CAM_SIOD, NOVA_PIN_CAM_SIOC, esp_err_to_name(err));
        nova_camera_deinit();
        return err;
    }

    i2c_device_config_t dev_cfg = {
        .dev_addr_length = I2C_ADDR_BIT_LEN_7,
        .device_address = OV3660_SCCB_ADDR_7BIT,
        .scl_speed_hz = 100000,
    };
    err = i2c_master_bus_add_device(s_sccb_bus, &dev_cfg, &s_sccb_dev);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "SCCB device add failed: %s", esp_err_to_name(err));
        nova_camera_deinit();
        return err;
    }

    uint8_t pid_h = 0, pid_l = 0;
    if (sccb_read_reg16(OV3660_REG_CHIP_ID_H, &pid_h) == ESP_OK &&
        sccb_read_reg16(OV3660_REG_CHIP_ID_L, &pid_l) == ESP_OK) {
        ESP_LOGI(TAG, "SCCB sensor probe chip_id=0x%02X%02X (expected OV3660=0x%02X%02X)",
                 pid_h, pid_l, OV3660_CHIP_ID_H, OV3660_CHIP_ID_L);
    } else {
        ESP_LOGW(TAG, "SCCB probe did not ACK at 0x%02X; DVP HAL armed for on-demand capture",
                 OV3660_SCCB_ADDR_7BIT);
    }

    s_initialized = true;
    notify_privacy(false);
    ESP_LOGI(TAG, "Camera DVP HAL initialized (on-demand only; no continuous streaming)");
    return ESP_OK;
}

esp_err_t nova_camera_capture_jpeg_timeout(uint8_t **out_jpg, size_t *out_len, uint32_t timeout_ms) {
    if (!out_jpg || !out_len) return ESP_ERR_INVALID_ARG;
    *out_jpg = NULL;
    *out_len = 0;

    if (!s_initialized || !s_dvp_handle) {
        return ESP_ERR_INVALID_STATE;
    }
    if (timeout_ms == 0) {
        timeout_ms = NOVA_CAMERA_DEFAULT_TIMEOUT_MS;
    }

    if (xSemaphoreTake(s_cam_mutex, pdMS_TO_TICKS(timeout_ms)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    esp_err_t err = ESP_OK;
    size_t fb_len = 0;
    err = esp_cam_ctlr_get_frame_buffer_len(s_dvp_handle, &fb_len);
    if (err != ESP_OK || fb_len == 0) {
        xSemaphoreGive(s_cam_mutex);
        return (err != ESP_OK) ? err : ESP_ERR_INVALID_SIZE;
    }

    uint8_t *raw_buf = esp_cam_ctlr_alloc_buffer(s_dvp_handle, fb_len, MALLOC_CAP_SPIRAM | MALLOC_CAP_DMA);
    if (!raw_buf) {
        xSemaphoreGive(s_cam_mutex);
        return ESP_ERR_NO_MEM;
    }

    /* Drain stale semaphore signal */
    (void)xSemaphoreTake(s_frame_sem, 0);

    s_rx_buf = raw_buf;
    s_rx_buf_cap = fb_len;
    s_rx_done_len = 0;

    notify_privacy(true);
    err = esp_cam_ctlr_start(s_dvp_handle);
    if (err != ESP_OK) {
        notify_privacy(false);
        s_rx_buf = NULL;
        s_rx_buf_cap = 0;
        free(raw_buf);
        xSemaphoreGive(s_cam_mutex);
        return err;
    }

    BaseType_t got = xSemaphoreTake(s_frame_sem, pdMS_TO_TICKS(timeout_ms));
    (void)esp_cam_ctlr_stop(s_dvp_handle);
    notify_privacy(false);

    size_t captured = s_rx_done_len;
    s_rx_buf = NULL;
    s_rx_buf_cap = 0;

    if (got != pdTRUE) {
        free(raw_buf);
        xSemaphoreGive(s_cam_mutex);
        ESP_LOGW(TAG, "On-demand JPEG capture timed out after %lu ms", (unsigned long)timeout_ms);
        return ESP_ERR_TIMEOUT;
    }

    if (captured < 4 || raw_buf[0] != 0xFF || raw_buf[1] != 0xD8) {
        free(raw_buf);
        xSemaphoreGive(s_cam_mutex);
        ESP_LOGW(TAG, "Captured frame is not a valid JPEG (bytes=%u)", (unsigned)captured);
        return ESP_ERR_INVALID_RESPONSE;
    }

    uint8_t *jpg_copy = heap_caps_malloc(captured, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!jpg_copy) {
        /* Fallback: hand ownership of raw_buf directly */
        *out_jpg = raw_buf;
        *out_len = captured;
        xSemaphoreGive(s_cam_mutex);
        return ESP_OK;
    }

    memcpy(jpg_copy, raw_buf, captured);
    free(raw_buf);
    *out_jpg = jpg_copy;
    *out_len = captured;
    xSemaphoreGive(s_cam_mutex);
    return ESP_OK;
}

esp_err_t nova_camera_capture_jpeg(uint8_t **out_jpg, size_t *out_len) {
    return nova_camera_capture_jpeg_timeout(out_jpg, out_len, NOVA_CAMERA_DEFAULT_TIMEOUT_MS);
}

esp_err_t nova_camera_deinit(void) {
    notify_privacy(false);
    if (s_dvp_handle) {
        (void)esp_cam_ctlr_stop(s_dvp_handle);
        (void)esp_cam_ctlr_disable(s_dvp_handle);
        (void)esp_cam_ctlr_del(s_dvp_handle);
        s_dvp_handle = NULL;
    }
    if (s_sccb_dev) {
        (void)i2c_master_bus_rm_device(s_sccb_dev);
        s_sccb_dev = NULL;
    }
    if (s_sccb_bus) {
        (void)i2c_del_master_bus(s_sccb_bus);
        s_sccb_bus = NULL;
    }
    s_initialized = false;
    return ESP_OK;
}

bool nova_camera_is_initialized(void) {
    return s_initialized;
}

#else /* !CONFIG_NOVA_CAMERA_VERIFIED */

esp_err_t nova_camera_init(void) {
    notify_privacy(false);
    ESP_LOGW(TAG, "Camera driver disabled (CONFIG_NOVA_CAMERA_VERIFIED=n; OV3660 DVP pinout pending physical verification)");
    return ESP_ERR_NOT_SUPPORTED;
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

esp_err_t nova_camera_deinit(void) {
    notify_privacy(false);
    return ESP_ERR_NOT_SUPPORTED;
}

bool nova_camera_is_initialized(void) {
    return false;
}

#endif /* CONFIG_NOVA_CAMERA_VERIFIED */
