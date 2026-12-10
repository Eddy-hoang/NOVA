#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "esp_err.h"
#include "nova_emotion.h"
#include "nova_state_machine.h"
#include "sdkconfig.h"

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Display resolution & SPI defaults.
 *
 * NOTE: Read-only analysis of Xiaozhi factory backup
 * (backups/esp32-xiaozhi/xiaozhi-backup-20261201-224419.bin) matched
 * `CompactWifiBoardS3Cam::InitializeLcdDisplay` using `ST7789` on `SPI3_HOST`,
 * with resolution stored as compiled-in integers rather than ASCII strings.
 * Therefore physical panel width/height (240x240 vs 240x280 vs 240x320) and
 * color order/inversion remain unverified until board testing, and
 * `CONFIG_NOVA_LCD_ENABLE_ST7789` stays disabled (`n`) by default.
 */
#ifdef CONFIG_NOVA_LCD_WIDTH
#define NOVA_LCD_WIDTH   CONFIG_NOVA_LCD_WIDTH
#else
#define NOVA_LCD_WIDTH   240
#endif

#ifdef CONFIG_NOVA_LCD_HEIGHT
#define NOVA_LCD_HEIGHT  CONFIG_NOVA_LCD_HEIGHT
#else
#define NOVA_LCD_HEIGHT  240
#endif

/** Initialize backlight PWM (GPIO38) and SPI LCD panel only if enabled via Kconfig. */
esp_err_t nova_display_init(void);

/**
 * Set LCD backlight brightness [0..100] via LEDC PWM on GPIO38.
 * Returns ESP_OK only when backlight LEDC PWM is initialized and ready.
 */
esp_err_t nova_display_set_brightness(int brightness_percent);

/** Return true if backlight LEDC PWM is initialized and ready. */
bool nova_display_is_backlight_ready(void);

/** Return true if ST7789 SPI LCD panel is enabled and initialized. */
bool nova_display_is_panel_ready(void);

/**
 * Draw emotion expression + privacy badges + animation step.
 * Renders via `nova_emotion_render_rgb565_frame()` onto ST7789 when
 * `CONFIG_NOVA_LCD_ENABLE_ST7789` is enabled, or logs structured UI state
 * + privacy flags when disabled.
 */
esp_err_t nova_display_draw_emotion(nova_emotion_t emotion,
                                    bool mic_active,
                                    bool cam_active,
                                    uint32_t anim_step);

/**
 * Backward-compatible helper mapping `nova_robot_state_t` to default emotion
 * and calling `nova_display_draw_emotion()`.
 */
void nova_emotion_render_state(nova_robot_state_t state, bool mic_active, bool cam_active);

#ifdef __cplusplus
}
#endif
