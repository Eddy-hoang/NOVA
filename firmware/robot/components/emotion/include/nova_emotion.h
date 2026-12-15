#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "esp_err.h"
#include "nova_state_machine.h"

#ifdef CONFIG_NOVA_LVGL_ENABLE
#include "lvgl.h"
#endif

#ifdef __cplusplus
extern "C" {
#endif

/**
 * NOVA AIoT 9-Emotion Engine
 *
 * Emotion State is explicitly decoupled from `nova_robot_state_t` (FSM):
 *  - Robot State tracks connectivity / audio / execution lifecycle.
 *  - Emotion State tracks expressive face rendering (may be overridden by AI/backend
 *    with HAPPY / SAD / SURPRISED even while Robot State is IDLE or SPEAKING).
 */
typedef enum {
    NOVA_EMOTION_IDLE = 0,
    NOVA_EMOTION_LISTENING,
    NOVA_EMOTION_THINKING,
    NOVA_EMOTION_SPEAKING,
    NOVA_EMOTION_HAPPY,
    NOVA_EMOTION_SAD,
    NOVA_EMOTION_SURPRISED,
    NOVA_EMOTION_SLEEPING,
    NOVA_EMOTION_ERROR,
    NOVA_EMOTION_COUNT
} nova_emotion_t;

typedef struct {
    nova_emotion_t emotion;
    bool mic_active;
    bool cam_active;
    uint32_t anim_step;
    int8_t gaze_x;
    int8_t gaze_y;
} nova_emotion_state_t;

/* --- LVGL-Compatible 24-bit Color Tokens (RGB888) --- */
#define NOVA_COLOR_BG_HEX              0x050812U
#define NOVA_COLOR_SURFACE_HEX         0x0D1528U
#define NOVA_COLOR_BEZEL_HEX           0x18253EU
#define NOVA_COLOR_EYE_IDLE_HEX        0x38BDF8U
#define NOVA_COLOR_EYE_LISTEN_HEX      0x22D3EEU
#define NOVA_COLOR_EYE_THINK_HEX       0xA855F7U
#define NOVA_COLOR_EYE_SPEAK_HEX       0x38BDF8U
#define NOVA_COLOR_EYE_HAPPY_HEX       0x22C55EU
#define NOVA_COLOR_EYE_SAD_HEX         0x60A5FAU
#define NOVA_COLOR_EYE_SURPRISED_HEX   0xFACC15U
#define NOVA_COLOR_EYE_SLEEP_HEX       0x64748BU
#define NOVA_COLOR_EYE_ERROR_HEX       0xEF4444U
#define NOVA_COLOR_EYE_GLOW_HEX        0x0E3A5CU
#define NOVA_COLOR_PUPIL_HEX           0x082F49U
#define NOVA_COLOR_SPARKLE_HEX         0xFFFFFFU
#define NOVA_COLOR_CHEEK_HEX           0xF472B6U
#define NOVA_COLOR_CHEEK_DIM_HEX       0x831843U
#define NOVA_COLOR_HIGHLIGHT_HEX       0xE0F2FEU
#define NOVA_COLOR_MOUTH_HEX           0xE2E8F0U
#define NOVA_COLOR_MIC_ACTIVE_HEX      0x10B981U
#define NOVA_COLOR_CAM_ACTIVE_HEX      0xF59E0BU
#define NOVA_COLOR_BADGE_DIM_HEX       0x1E293BU
#define NOVA_COLOR_BADGE_FG_HEX        0xFFFFFFU

#define NOVA_RGB888_TO_RGB565(hex) \
    ((uint16_t)(((((uint32_t)(hex) >> 16) & 0xF8U) << 8) | \
                ((((uint32_t)(hex) >> 8) & 0xFCU) << 3) | \
                (((uint32_t)(hex) & 0xF8U) >> 3)))

/** Initialize thread-safe emotion state store. */
void nova_emotion_init(void);

/** Return canonical uppercase string name of an emotion. */
const char *nova_emotion_name(nova_emotion_t emotion);

/** Parse emotion name (case-insensitive); returns true if matched. */
bool nova_emotion_from_name(const char *name, nova_emotion_t *out_emotion);

/**
 * Default mapping helper from FSM robot state to expressive emotion.
 * Keeps Robot State and Emotion State decoupled while offering sensible defaults.
 */
nova_emotion_t nova_emotion_from_robot_state(nova_robot_state_t state);

/** Update active emotion in thread-safe store. */
void nova_emotion_set(nova_emotion_t emotion);

/** Update both privacy indicators (mic_active, cam_active) in thread-safe store. */
void nova_emotion_set_privacy(bool mic_active, bool cam_active);

/** Update microphone privacy indicator only. */
void nova_emotion_set_mic_active(bool mic_active);

/** Update camera privacy indicator only. */
void nova_emotion_set_cam_active(bool cam_active);

/** Update eye-gaze offset in normalized coordinates [-100 .. +100]. */
void nova_emotion_set_gaze(int8_t gaze_x, int8_t gaze_y);

/** Advance animation phase counter by 1 and return new tick value. */
uint32_t nova_emotion_tick(void);

/** Atomically snapshot current emotion, privacy flags, and anim_step. */
void nova_emotion_get_state(nova_emotion_state_t *out_state);

/** Atomically overwrite emotion state snapshot. */
void nova_emotion_set_state(const nova_emotion_state_t *state);

/** Set or update the Pomodoro countdown overlay rendered on the LCD. */
void nova_emotion_set_pomodoro(bool active,
                               bool paused,
                               uint32_t remaining_seconds,
                               uint32_t total_seconds,
                               const char *topic);

/** Display a temporary notification banner on the LCD (auto-expires after duration_ms). */
void nova_emotion_set_notification(const char *kind,
                                   const char *title,
                                   uint32_t duration_ms);

/** Immediately dismiss any active notification banner. */
void nova_emotion_clear_notification(void);

/**
 * Render a complete RGB565 frame for the given emotion state.
 *
 * @param fb_rgb565  Destination buffer of size (width * height) uint16_t pixels.
 * @param width      Frame width in pixels (must be >= 64).
 * @param height     Frame height in pixels (must be >= 64).
 * @param state      Emotion, privacy indicators, and animation tick phase.
 * @param swap_bytes Byte-swap RGB565 pixels for big-endian SPI displays (e.g. ST7789).
 */
esp_err_t nova_emotion_render_rgb565_frame(uint16_t *fb_rgb565,
                                           uint16_t width,
                                           uint16_t height,
                                           const nova_emotion_state_t *state,
                                           bool swap_bytes);

/**
 * Render a horizontal RGB565 strip [y_start .. y_start + band_height) using the
 * exact same vector renderer (useful for low-SRAM DMA strip flushing).
 */
esp_err_t nova_emotion_render_rgb565_band(uint16_t *band_rgb565,
                                          uint16_t width,
                                          uint16_t total_height,
                                          uint16_t y_start,
                                          uint16_t band_height,
                                          const nova_emotion_state_t *state,
                                          bool swap_bytes);

#ifdef CONFIG_NOVA_LVGL_ENABLE
/** Convert NOVA 24-bit color token to lv_color_t. */
static inline lv_color_t nova_emotion_lvgl_color(uint32_t hex_rgb888) {
    return lv_color_hex(hex_rgb888);
}

/** Bind an LVGL canvas object for emotion rendering (optional LVGL integration hook). */
esp_err_t nova_emotion_lvgl_bind_canvas(lv_obj_t *canvas, uint16_t width, uint16_t height);

/** Render current emotion state into the bound LVGL canvas. */
esp_err_t nova_emotion_lvgl_render(const nova_emotion_state_t *state);
#endif

#ifdef __cplusplus
}
#endif
