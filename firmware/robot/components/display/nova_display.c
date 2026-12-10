#include "nova_display.h"
#include "nova_board_config.h"

#include "driver/ledc.h"
#include "esp_log.h"
#include "sdkconfig.h"

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
#include "driver/spi_master.h"
#include "esp_lcd_panel_io.h"
#include "esp_lcd_panel_ops.h"
#include "esp_lcd_panel_vendor.h"
static esp_lcd_panel_handle_t s_panel = NULL;
#endif

static const char *TAG = "nova_display";
static bool s_bl_ready = false;

esp_err_t nova_display_init(void) {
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
    }

#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
    spi_bus_config_t buscfg = {
        .sclk_io_num = NOVA_PIN_LCD_SCLK,
        .mosi_io_num = NOVA_PIN_LCD_MOSI,
        .miso_io_num = -1,
        .quadwp_io_num = -1,
        .quadhd_io_num = -1,
        .max_transfer_sz = 240 * 40 * sizeof(uint16_t),
    };
    err = spi_bus_initialize(SPI2_HOST, &buscfg, SPI_DMA_CH_AUTO);
    if (err != ESP_OK) return err;

    esp_lcd_panel_io_handle_t io_handle = NULL;
    esp_lcd_panel_io_spi_config_t io_config = {
        .dc_gpio_num = NOVA_PIN_LCD_DC,
        .cs_gpio_num = NOVA_PIN_LCD_CS,
        .pclk_hz = 20 * 1000 * 1000,
        .lcd_cmd_bits = 8,
        .lcd_param_bits = 8,
        .spi_mode = 0,
        .trans_queue_depth = 10,
    };
    err = esp_lcd_new_panel_io_spi((esp_lcd_spi_bus_handle_t)SPI2_HOST, &io_config, &io_handle);
    if (err != ESP_OK) return err;

    esp_lcd_panel_dev_config_t panel_config = {
        .reset_gpio_num = NOVA_PIN_LCD_RST,
        .rgb_ele_order = LCD_RGB_ELEMENT_ORDER_RGB,
        .bits_per_pixel = 16,
    };
    err = esp_lcd_new_panel_st7789(io_handle, &panel_config, &s_panel);
    if (err != ESP_OK) return err;
    esp_lcd_panel_reset(s_panel);
    esp_lcd_panel_init(s_panel);
    esp_lcd_panel_disp_on_off(s_panel, true);
    ESP_LOGI(TAG, "ST7789 SPI LCD initialized (SCLK=%d MOSI=%d CS=%d DC=%d RST=%d BLK=%d)",
             NOVA_PIN_LCD_SCLK, NOVA_PIN_LCD_MOSI, NOVA_PIN_LCD_CS,
             NOVA_PIN_LCD_DC, NOVA_PIN_LCD_RST, NOVA_PIN_LCD_BLK);
#else
    ESP_LOGW(TAG, "LCD controller driver disabled in Kconfig (controller/resolution pending physical verification)");
#endif
    return ESP_OK;
}

esp_err_t nova_display_set_brightness(int brightness_percent) {
    if (!s_bl_ready) return ESP_ERR_INVALID_STATE;
    if (brightness_percent < 0) brightness_percent = 0;
    if (brightness_percent > 100) brightness_percent = 100;
    uint32_t duty = (uint32_t)((brightness_percent * 255) / 100);
    ledc_set_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0, duty);
    return ledc_update_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0);
}

void nova_emotion_render_state(nova_robot_state_t state, bool mic_active, bool cam_active) {
    ESP_LOGI(TAG, "UI State=%s | mic=%s | cam=%s",
             nova_sm_name(state), mic_active ? "ON" : "OFF", cam_active ? "ON" : "OFF");
}
