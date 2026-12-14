#include "nova_display.h"
#include "nova_board_config.h"

#include <string.h>

#include "driver/ledc.h"
#include "esp_attr.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "sdkconfig.h"

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
#include "driver/spi_master.h"
#include "esp_lcd_panel_io.h"
#include "esp_lcd_panel_ops.h"
#include "esp_lcd_panel_vendor.h"

/*
 * Xiaozhi backup (`CompactWifiBoardS3Cam::InitializeLcdDisplay`) used ST7789 + SPI3_HOST.
 * Allow switching between SPI3_HOST (default) and SPI2_HOST via Kconfig
 * (`CONFIG_NOVA_LCD_USE_SPI2_HOST`).
 */
#ifdef CONFIG_NOVA_LCD_USE_SPI2_HOST
#define NOVA_LCD_SPI_HOST  SPI2_HOST
#else
#define NOVA_LCD_SPI_HOST  SPI3_HOST
#endif

#ifdef CONFIG_NOVA_LCD_BGR_ORDER
#define NOVA_LCD_COLOR_ORDER  LCD_RGB_ELEMENT_ORDER_BGR
#else
#define NOVA_LCD_COLOR_ORDER  LCD_RGB_ELEMENT_ORDER_RGB
#endif

#ifdef CONFIG_NOVA_LCD_GAP_X
#define NOVA_LCD_GAP_X  CONFIG_NOVA_LCD_GAP_X
#else
#define NOVA_LCD_GAP_X  0
#endif

#ifdef CONFIG_NOVA_LCD_GAP_Y
#define NOVA_LCD_GAP_Y  CONFIG_NOVA_LCD_GAP_Y
#else
#define NOVA_LCD_GAP_Y  0
#endif

#define NOVA_LCD_STRIP_LINES  40

static esp_lcd_panel_handle_t s_panel = NULL;
static uint16_t *s_frame_buf = NULL;
static uint16_t *s_dma_strip = NULL;
static SemaphoreHandle_t s_trans_done_sem = NULL;
#endif

static const char *TAG = "nova_display";
static bool s_bl_ready = false;
static bool s_panel_ready = false;
static SemaphoreHandle_t s_disp_mutex = NULL;

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
static bool IRAM_ATTR on_lcd_trans_done(esp_lcd_panel_io_handle_t panel_io,
                                        esp_lcd_panel_io_event_data_t *edata,
                                        void *user_ctx) {
    (void)panel_io;
    (void)edata;
    BaseType_t hp_woken = pdFALSE;
    SemaphoreHandle_t sem = (SemaphoreHandle_t)user_ctx;
    if (sem) {
        xSemaphoreGiveFromISR(sem, &hp_woken);
    }
    return hp_woken == pdTRUE;
}
#endif

esp_err_t nova_display_init(void) {
    nova_emotion_init();
    if (!s_disp_mutex) {
        s_disp_mutex = xSemaphoreCreateMutex();
    }

    ledc_timer_config_t timer_cfg = {
        .speed_mode = LEDC_LOW_SPEED_MODE,
        .duty_resolution = LEDC_TIMER_8_BIT,
        .timer_num = LEDC_TIMER_0,
        .freq_hz = 5000,
        .clk_cfg = LEDC_AUTO_CLK,
    };
    esp_err_t err = ledc_timer_config(&timer_cfg);
    if (err == ESP_OK) {
        ledc_channel_config_t ch_cfg = {
            .gpio_num = NOVA_PIN_LCD_BLK,
            .speed_mode = LEDC_LOW_SPEED_MODE,
            .channel = LEDC_CHANNEL_0,
            .intr_type = LEDC_INTR_DISABLE,
            .timer_sel = LEDC_TIMER_0,
            .duty = 200,
            .hpoint = 0,
        };
        err = ledc_channel_config(&ch_cfg);
        s_bl_ready = (err == ESP_OK);
    } else {
        s_bl_ready = false;
    }

    if (!s_bl_ready) {
        ESP_LOGE(TAG, "LCD backlight LEDC PWM init failed on GPIO%d: %s",
                 NOVA_PIN_LCD_BLK, esp_err_to_name(err));
        return err;
    }

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
    /*
     * Xiaozhi factory backup matched `CompactWifiBoardS3Cam::InitializeLcdDisplay`
     * with ST7789 on SPI3_HOST; resolution/orientation/invert remain configurable
     * via Kconfig until physically confirmed on board.
     */
    const size_t strip_bytes = (size_t)NOVA_LCD_WIDTH * NOVA_LCD_STRIP_LINES * sizeof(uint16_t);
    spi_bus_config_t buscfg = {
        .sclk_io_num = NOVA_PIN_LCD_SCLK,
        .mosi_io_num = NOVA_PIN_LCD_MOSI,
        .miso_io_num = -1,
        .quadwp_io_num = -1,
        .quadhd_io_num = -1,
        .max_transfer_sz = (int)strip_bytes,
    };
    err = spi_bus_initialize(NOVA_LCD_SPI_HOST, &buscfg, SPI_DMA_CH_AUTO);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "SPI bus init failed (host=%d): %s", (int)NOVA_LCD_SPI_HOST, esp_err_to_name(err));
        return err;
    }

    if (!s_trans_done_sem) {
        s_trans_done_sem = xSemaphoreCreateBinary();
    }

    esp_lcd_panel_io_handle_t io_handle = NULL;
    esp_lcd_panel_io_spi_config_t io_config = {
        .dc_gpio_num = NOVA_PIN_LCD_DC,
        .cs_gpio_num = NOVA_PIN_LCD_CS,
        .pclk_hz = 26 * 1000 * 1000,
        .lcd_cmd_bits = 8,
        .lcd_param_bits = 8,
        .spi_mode = 0,
        .trans_queue_depth = 4,
        .on_color_trans_done = on_lcd_trans_done,
        .user_ctx = s_trans_done_sem,
    };
    err = esp_lcd_new_panel_io_spi((esp_lcd_spi_bus_handle_t)NOVA_LCD_SPI_HOST, &io_config, &io_handle);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_lcd_new_panel_io_spi failed: %s", esp_err_to_name(err));
        return err;
    }

    esp_lcd_panel_dev_config_t panel_config = {
        .reset_gpio_num = NOVA_PIN_LCD_RST,
        .rgb_ele_order = NOVA_LCD_COLOR_ORDER,
        .bits_per_pixel = 16,
    };
    err = esp_lcd_new_panel_st7789(io_handle, &panel_config, &s_panel);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_lcd_new_panel_st7789 failed: %s", esp_err_to_name(err));
        return err;
    }

    ESP_ERROR_CHECK(esp_lcd_panel_reset(s_panel));
    ESP_ERROR_CHECK(esp_lcd_panel_init(s_panel));
    esp_lcd_panel_set_gap(s_panel, NOVA_LCD_GAP_X, NOVA_LCD_GAP_Y);

#ifdef CONFIG_NOVA_LCD_INVERT_COLOR
    esp_lcd_panel_invert_color(s_panel, true);
#else
    esp_lcd_panel_invert_color(s_panel, false);
#endif

#ifdef CONFIG_NOVA_LCD_SWAP_XY
    esp_lcd_panel_swap_xy(s_panel, true);
#endif
#if defined(CONFIG_NOVA_LCD_MIRROR_X) || defined(CONFIG_NOVA_LCD_MIRROR_Y)
    esp_lcd_panel_mirror(
        s_panel,
#ifdef CONFIG_NOVA_LCD_MIRROR_X
        true,
#else
        false,
#endif
#ifdef CONFIG_NOVA_LCD_MIRROR_Y
        true
#else
        false
#endif
    );
#endif

    esp_lcd_panel_disp_on_off(s_panel, true);

    const size_t fb_bytes = (size_t)NOVA_LCD_WIDTH * NOVA_LCD_HEIGHT * sizeof(uint16_t);
    s_frame_buf = heap_caps_malloc(fb_bytes, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!s_frame_buf) {
        s_frame_buf = heap_caps_malloc(fb_bytes, MALLOC_CAP_8BIT);
    }
    s_dma_strip = heap_caps_malloc(strip_bytes, MALLOC_CAP_DMA | MALLOC_CAP_INTERNAL);
    if (!s_frame_buf) {
        ESP_LOGW(TAG, "Could not allocate %u-byte LCD framebuffer; panel draw will be skipped", (unsigned)fb_bytes);
    }

    s_panel_ready = true;
    ESP_LOGI(TAG, "ST7789 SPI LCD initialized (%dx%d host=%d SCLK=%d MOSI=%d CS=%d DC=%d RST=%d BLK=%d)",
             NOVA_LCD_WIDTH, NOVA_LCD_HEIGHT, (int)NOVA_LCD_SPI_HOST,
             NOVA_PIN_LCD_SCLK, NOVA_PIN_LCD_MOSI, NOVA_PIN_LCD_CS,
             NOVA_PIN_LCD_DC, NOVA_PIN_LCD_RST, NOVA_PIN_LCD_BLK);
#else
    s_panel_ready = false;
    ESP_LOGW(TAG, "ST7789 LCD driver disabled in Kconfig (Xiaozhi clue: ST7789+SPI3_HOST; resolution %dx%d pending physical verification)",
             NOVA_LCD_WIDTH, NOVA_LCD_HEIGHT);
#endif
    return ESP_OK;
}

esp_err_t nova_display_set_brightness(int brightness_percent) {
    if (!s_bl_ready) return ESP_ERR_INVALID_STATE;
    if (brightness_percent < 0) brightness_percent = 0;
    if (brightness_percent > 100) brightness_percent = 100;
    uint32_t duty = (uint32_t)((brightness_percent * 255) / 100);
    esp_err_t err = ledc_set_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0, duty);
    if (err != ESP_OK) return err;
    return ledc_update_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0);
}

bool nova_display_is_backlight_ready(void) {
    return s_bl_ready;
}

bool nova_display_is_panel_ready(void) {
    return s_panel_ready;
}

esp_err_t nova_display_draw_emotion(nova_emotion_t emotion,
                                    bool mic_active,
                                    bool cam_active,
                                    uint32_t anim_step) {
    nova_emotion_state_t cur;
    nova_emotion_get_state(&cur);
    nova_emotion_state_t st = {
        .emotion = emotion < NOVA_EMOTION_COUNT ? emotion : NOVA_EMOTION_IDLE,
        .mic_active = mic_active,
        .cam_active = cam_active,
        .anim_step = anim_step,
        .gaze_x = cur.gaze_x,
        .gaze_y = cur.gaze_y,
    };
    nova_emotion_set_state(&st);

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
    if (!s_panel_ready || !s_panel) {
        ESP_LOGW(TAG, "UI Emotion=%s | mic=%s | cam=%s | step=%lu (panel not ready)",
                 nova_emotion_name(st.emotion),
                 st.mic_active ? "ON" : "OFF",
                 st.cam_active ? "ON" : "OFF",
                 (unsigned long)st.anim_step);
        return ESP_ERR_INVALID_STATE;
    }
    if (!s_frame_buf) {
        return ESP_ERR_NO_MEM;
    }

    if (s_disp_mutex && xSemaphoreTake(s_disp_mutex, pdMS_TO_TICKS(150)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    esp_err_t err = nova_emotion_render_rgb565_frame(
        s_frame_buf, (uint16_t)NOVA_LCD_WIDTH, (uint16_t)NOVA_LCD_HEIGHT, &st, true);
    if (err != ESP_OK) {
        if (s_disp_mutex) xSemaphoreGive(s_disp_mutex);
        return err;
    }

    if (s_dma_strip) {
        for (int y = 0; y < NOVA_LCD_HEIGHT; y += NOVA_LCD_STRIP_LINES) {
            int lines = NOVA_LCD_HEIGHT - y;
            if (lines > NOVA_LCD_STRIP_LINES) {
                lines = NOVA_LCD_STRIP_LINES;
            }
            size_t copy_bytes = (size_t)NOVA_LCD_WIDTH * (size_t)lines * sizeof(uint16_t);
            memcpy(s_dma_strip, &s_frame_buf[(size_t)y * NOVA_LCD_WIDTH], copy_bytes);
            if (s_trans_done_sem) {
                (void)xSemaphoreTake(s_trans_done_sem, 0);
            }
            err = esp_lcd_panel_draw_bitmap(s_panel, 0, y, NOVA_LCD_WIDTH, y + lines, s_dma_strip);
            if (err != ESP_OK) {
                if (s_disp_mutex) xSemaphoreGive(s_disp_mutex);
                return err;
            }
            if (s_trans_done_sem && xSemaphoreTake(s_trans_done_sem, pdMS_TO_TICKS(200)) != pdTRUE) {
                ESP_LOGW(TAG, "ST7789 DMA strip transfer timeout at y=%d", y);
                if (s_disp_mutex) xSemaphoreGive(s_disp_mutex);
                return ESP_ERR_TIMEOUT;
            }
        }
        if (s_disp_mutex) xSemaphoreGive(s_disp_mutex);
        return ESP_OK;
    }

    err = esp_lcd_panel_draw_bitmap(s_panel, 0, 0, NOVA_LCD_WIDTH, NOVA_LCD_HEIGHT, s_frame_buf);
    if (err == ESP_OK && s_trans_done_sem) {
        (void)xSemaphoreTake(s_trans_done_sem, pdMS_TO_TICKS(500));
    }
    if (s_disp_mutex) xSemaphoreGive(s_disp_mutex);
    return err;
#else
    ESP_LOGI(TAG, "UI Emotion=%s | mic=%s | cam=%s | step=%lu",
             nova_emotion_name(st.emotion),
             st.mic_active ? "ON" : "OFF",
             st.cam_active ? "ON" : "OFF",
             (unsigned long)st.anim_step);
    return ESP_OK;
#endif
}

void nova_emotion_render_state(nova_robot_state_t state, bool mic_active, bool cam_active) {
    nova_emotion_t emotion = nova_emotion_from_robot_state(state);
    uint32_t step = nova_emotion_tick();
    (void)nova_display_draw_emotion(emotion, mic_active, cam_active, step);
}
