#include "nova_emotion.h"

#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"

#ifdef CONFIG_NOVA_LVGL_ENABLE
static const char *TAG = "nova_emotion";
#endif

static SemaphoreHandle_t s_mutex = NULL;
static nova_emotion_state_t s_state = {
    .emotion = NOVA_EMOTION_IDLE,
    .mic_active = false,
    .cam_active = false,
    .anim_step = 0,
    .gaze_x = 0,
    .gaze_y = 0,
};

typedef struct {
    bool active;
    bool paused;
    uint32_t remaining_seconds;
    uint32_t total_seconds;
    int64_t updated_ms;
    char topic[32];
} nova_pomodoro_overlay_t;

typedef struct {
    bool active;
    int64_t until_ms;
    char kind[20];
    char title[48];
} nova_notify_overlay_t;

static nova_pomodoro_overlay_t s_pomodoro = {0};
static nova_notify_overlay_t s_notify = {0};

static int64_t emotion_now_ms(void) {
#ifdef ESP_PLATFORM
    return (int64_t)xTaskGetTickCount() * (int64_t)portTICK_PERIOD_MS;
#else
    return 0;
#endif
}

#ifdef CONFIG_NOVA_LVGL_ENABLE
static lv_obj_t *s_lvgl_canvas = NULL;
static uint16_t s_lvgl_w = 0;
static uint16_t s_lvgl_h = 0;
#endif

static inline int clamp_i(int v, int lo, int hi) {
    if (v < lo) return lo;
    if (v > hi) return hi;
    return v;
}

static int strcasecmp_ascii(const char *a, const char *b) {
    if (!a || !b) return -1;
    while (*a && *b) {
        int ca = toupper((unsigned char)*a);
        int cb = toupper((unsigned char)*b);
        if (ca != cb) return ca - cb;
        a++;
        b++;
    }
    return toupper((unsigned char)*a) - toupper((unsigned char)*b);
}

void nova_emotion_init(void) {
    if (s_mutex == NULL) {
        s_mutex = xSemaphoreCreateMutex();
    }
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.emotion = NOVA_EMOTION_IDLE;
        s_state.mic_active = false;
        s_state.cam_active = false;
        s_state.anim_step = 0;
        s_state.gaze_x = 0;
        s_state.gaze_y = 0;
        xSemaphoreGive(s_mutex);
    }
}

const char *nova_emotion_name(nova_emotion_t emotion) {
    switch (emotion) {
        case NOVA_EMOTION_IDLE:      return "IDLE";
        case NOVA_EMOTION_LISTENING: return "LISTENING";
        case NOVA_EMOTION_THINKING:  return "THINKING";
        case NOVA_EMOTION_SPEAKING:  return "SPEAKING";
        case NOVA_EMOTION_HAPPY:     return "HAPPY";
        case NOVA_EMOTION_SAD:       return "SAD";
        case NOVA_EMOTION_SURPRISED: return "SURPRISED";
        case NOVA_EMOTION_SLEEPING:  return "SLEEPING";
        case NOVA_EMOTION_ERROR:     return "ERROR";
        default:                     return "UNKNOWN";
    }
}

bool nova_emotion_from_name(const char *name, nova_emotion_t *out_emotion) {
    if (!name || !out_emotion) return false;
    for (int i = 0; i < (int)NOVA_EMOTION_COUNT; i++) {
        nova_emotion_t e = (nova_emotion_t)i;
        if (strcasecmp_ascii(name, nova_emotion_name(e)) == 0) {
            *out_emotion = e;
            return true;
        }
    }
    return false;
}

nova_emotion_t nova_emotion_from_robot_state(nova_robot_state_t state) {
    switch (state) {
        case NOVA_STATE_BOOTING:    return NOVA_EMOTION_IDLE;
        case NOVA_STATE_CONNECTING: return NOVA_EMOTION_THINKING;
        case NOVA_STATE_IDLE:       return NOVA_EMOTION_IDLE;
        case NOVA_STATE_LISTENING:  return NOVA_EMOTION_LISTENING;
        case NOVA_STATE_THINKING:   return NOVA_EMOTION_THINKING;
        case NOVA_STATE_SPEAKING:   return NOVA_EMOTION_SPEAKING;
        case NOVA_STATE_EXECUTING:  return NOVA_EMOTION_HAPPY;
        case NOVA_STATE_SLEEPING:   return NOVA_EMOTION_SLEEPING;
        case NOVA_STATE_OFFLINE:    return NOVA_EMOTION_SAD;
        case NOVA_STATE_ERROR:      return NOVA_EMOTION_ERROR;
        default:                    return NOVA_EMOTION_IDLE;
    }
}

static void lock_and_init_if_needed(void) {
    if (s_mutex == NULL) {
        nova_emotion_init();
    }
}

void nova_emotion_set(nova_emotion_t emotion) {
    if (emotion >= NOVA_EMOTION_COUNT) {
        emotion = NOVA_EMOTION_IDLE;
    }
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.emotion = emotion;
        xSemaphoreGive(s_mutex);
    } else {
        s_state.emotion = emotion;
    }
}

void nova_emotion_set_privacy(bool mic_active, bool cam_active) {
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.mic_active = mic_active;
        s_state.cam_active = cam_active;
        xSemaphoreGive(s_mutex);
    } else {
        s_state.mic_active = mic_active;
        s_state.cam_active = cam_active;
    }
}

void nova_emotion_set_mic_active(bool mic_active) {
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.mic_active = mic_active;
        xSemaphoreGive(s_mutex);
    } else {
        s_state.mic_active = mic_active;
    }
}

void nova_emotion_set_cam_active(bool cam_active) {
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.cam_active = cam_active;
        xSemaphoreGive(s_mutex);
    } else {
        s_state.cam_active = cam_active;
    }
}

void nova_emotion_set_gaze(int8_t gaze_x, int8_t gaze_y) {
    int8_t gx = (int8_t)clamp_i((int)gaze_x, -100, 100);
    int8_t gy = (int8_t)clamp_i((int)gaze_y, -100, 100);
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.gaze_x = gx;
        s_state.gaze_y = gy;
        xSemaphoreGive(s_mutex);
    } else {
        s_state.gaze_x = gx;
        s_state.gaze_y = gy;
    }
}

uint32_t nova_emotion_tick(void) {
    uint32_t step = 0;
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state.anim_step++;
        step = s_state.anim_step;
        xSemaphoreGive(s_mutex);
    } else {
        step = ++s_state.anim_step;
    }
    return step;
}

void nova_emotion_get_state(nova_emotion_state_t *out_state) {
    if (!out_state) return;
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        *out_state = s_state;
        xSemaphoreGive(s_mutex);
    } else {
        *out_state = s_state;
    }
}

void nova_emotion_set_state(const nova_emotion_state_t *state) {
    if (!state) return;
    lock_and_init_if_needed();
    nova_emotion_state_t sanitized = *state;
    if (sanitized.emotion >= NOVA_EMOTION_COUNT) {
        sanitized.emotion = NOVA_EMOTION_IDLE;
    }
    sanitized.gaze_x = (int8_t)clamp_i((int)sanitized.gaze_x, -100, 100);
    sanitized.gaze_y = (int8_t)clamp_i((int)sanitized.gaze_y, -100, 100);
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_state = sanitized;
        xSemaphoreGive(s_mutex);
    } else {
        s_state = sanitized;
    }
}

void nova_emotion_set_pomodoro(bool active,
                               bool paused,
                               uint32_t remaining_seconds,
                               uint32_t total_seconds,
                               const char *topic) {
    lock_and_init_if_needed();
    int64_t now = emotion_now_ms();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_pomodoro.active = active;
        s_pomodoro.paused = paused;
        s_pomodoro.remaining_seconds = remaining_seconds;
        s_pomodoro.total_seconds = total_seconds > 0 ? total_seconds : 1;
        s_pomodoro.updated_ms = now;
        if (topic && topic[0] != '\0') {
            strncpy(s_pomodoro.topic, topic, sizeof(s_pomodoro.topic) - 1);
            s_pomodoro.topic[sizeof(s_pomodoro.topic) - 1] = '\0';
        } else {
            strcpy(s_pomodoro.topic, "FOCUS");
        }
        xSemaphoreGive(s_mutex);
    }
}

void nova_emotion_set_notification(const char *kind,
                                   const char *title,
                                   uint32_t duration_ms) {
    lock_and_init_if_needed();
    int64_t now = emotion_now_ms();
    uint32_t dur = duration_ms < 1500U ? 1500U : (duration_ms > 30000U ? 30000U : duration_ms);
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_notify.active = true;
        s_notify.until_ms = now + (int64_t)dur;
        if (kind && kind[0] != '\0') {
            strncpy(s_notify.kind, kind, sizeof(s_notify.kind) - 1);
            s_notify.kind[sizeof(s_notify.kind) - 1] = '\0';
        } else {
            strcpy(s_notify.kind, "REMINDER");
        }
        if (title && title[0] != '\0') {
            strncpy(s_notify.title, title, sizeof(s_notify.title) - 1);
            s_notify.title[sizeof(s_notify.title) - 1] = '\0';
        } else {
            strcpy(s_notify.title, "Reminder!");
        }
        xSemaphoreGive(s_mutex);
    }
}

void nova_emotion_clear_notification(void) {
    lock_and_init_if_needed();
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        s_notify.active = false;
        xSemaphoreGive(s_mutex);
    }
}

/* ============================================================================
 * Band-Aware Zero-Dependency RGB565 Vector / Primitive Renderer
 * ============================================================================ */

typedef struct {
    uint16_t *buf;
    uint16_t width;
    uint16_t total_height;
    uint16_t y_start;
    uint16_t band_height;
    bool swap_bytes;
} nova_canvas_t;

static inline uint16_t pack_color(uint32_t hex_rgb888, bool swap_bytes) {
    uint16_t c = NOVA_RGB888_TO_RGB565(hex_rgb888);
    if (swap_bytes) {
        c = (uint16_t)((c >> 8) | (c << 8));
    }
    return c;
}

static inline bool clip_rect_bounds(const nova_canvas_t *c,
                                    int x_lo, int y_lo, int x_hi, int y_hi,
                                    int *out_x0, int *out_y0, int *out_x1, int *out_y1) {
    int band_y0 = (int)c->y_start;
    int band_y1 = (int)(c->y_start + c->band_height) - 1;
    int max_x = (int)c->width - 1;
    if (x_hi < 0 || x_lo > max_x) return false;
    if (y_hi < band_y0 || y_lo > band_y1) return false;

    int x0 = x_lo < 0 ? 0 : x_lo;
    int x1 = x_hi > max_x ? max_x : x_hi;
    int y0 = y_lo < band_y0 ? band_y0 : y_lo;
    int y1 = y_hi > band_y1 ? band_y1 : y_hi;
    if (x0 > x1 || y0 > y1) return false;

    if (out_x0) *out_x0 = x0;
    if (out_y0) *out_y0 = y0;
    if (out_x1) *out_x1 = x1;
    if (out_y1) *out_y1 = y1;
    return true;
}

static inline void put_px(const nova_canvas_t *c, int x, int y, uint16_t color) {
    if (x < 0 || x >= (int)c->width) return;
    if (y < (int)c->y_start || y >= (int)(c->y_start + c->band_height)) return;
    c->buf[(size_t)(y - (int)c->y_start) * c->width + (size_t)x] = color;
}

static void fill_rect(const nova_canvas_t *c, int x, int y, int w, int h, uint16_t color) {
    if (w <= 0 || h <= 0) return;
    int x0, y0, x1, y1;
    if (!clip_rect_bounds(c, x, y, x + w - 1, y + h - 1, &x0, &y0, &x1, &y1)) return;
    for (int py = y0; py <= y1; py++) {
        uint16_t *row = &c->buf[(size_t)(py - (int)c->y_start) * c->width];
        for (int px = x0; px <= x1; px++) {
            row[px] = color;
        }
    }
}

static void fill_circle(const nova_canvas_t *c, int cx, int cy, int r, uint16_t color) {
    if (r <= 0) return;
    int x0, y0, x1, y1;
    if (!clip_rect_bounds(c, cx - r, cy - r, cx + r, cy + r, &x0, &y0, &x1, &y1)) return;
    int r2 = r * r;
    for (int py = y0; py <= y1; py++) {
        int dy = py - cy;
        int dy2 = dy * dy;
        uint16_t *row = &c->buf[(size_t)(py - (int)c->y_start) * c->width];
        for (int px = x0; px <= x1; px++) {
            int dx = px - cx;
            if (dx * dx + dy2 <= r2) {
                row[px] = color;
            }
        }
    }
}

static void draw_circle_ring(const nova_canvas_t *c, int cx, int cy, int r_outer, int thickness, uint16_t color) {
    if (r_outer <= 0 || thickness <= 0) return;
    int x0, y0, x1, y1;
    if (!clip_rect_bounds(c, cx - r_outer, cy - r_outer, cx + r_outer, cy + r_outer, &x0, &y0, &x1, &y1)) return;
    int r_in = r_outer - thickness;
    if (r_in < 0) r_in = 0;
    int ro2 = r_outer * r_outer;
    int ri2 = r_in * r_in;
    for (int py = y0; py <= y1; py++) {
        int dy = py - cy;
        int dy2 = dy * dy;
        uint16_t *row = &c->buf[(size_t)(py - (int)c->y_start) * c->width];
        for (int px = x0; px <= x1; px++) {
            int dx = px - cx;
            int d2 = dx * dx + dy2;
            if (d2 <= ro2 && d2 >= ri2) {
                row[px] = color;
            }
        }
    }
}

static void fill_ellipse(const nova_canvas_t *c, int cx, int cy, int rx, int ry, uint16_t color) {
    if (rx <= 0 || ry <= 0) return;
    int x0, y0, x1, y1;
    if (!clip_rect_bounds(c, cx - rx, cy - ry, cx + rx, cy + ry, &x0, &y0, &x1, &y1)) return;
    int64_t rx2 = (int64_t)rx * (int64_t)rx;
    int64_t ry2 = (int64_t)ry * (int64_t)ry;
    int64_t rhs = rx2 * ry2;
    for (int py = y0; py <= y1; py++) {
        int64_t dy = (int64_t)(py - cy);
        int64_t dy2_rx2 = dy * dy * rx2;
        uint16_t *row = &c->buf[(size_t)(py - (int)c->y_start) * c->width];
        for (int px = x0; px <= x1; px++) {
            int64_t dx = (int64_t)(px - cx);
            if (dx * dx * ry2 + dy2_rx2 <= rhs) {
                row[px] = color;
            }
        }
    }
}

static void fill_round_rect(const nova_canvas_t *c, int x, int y, int w, int h, int r, uint16_t color) {
    if (w <= 0 || h <= 0) return;
    if (!clip_rect_bounds(c, x, y, x + w - 1, y + h - 1, NULL, NULL, NULL, NULL)) return;
    if (r * 2 > w) r = w / 2;
    if (r * 2 > h) r = h / 2;
    if (r <= 0) {
        fill_rect(c, x, y, w, h, color);
        return;
    }
    fill_rect(c, x + r, y, w - 2 * r, h, color);
    fill_rect(c, x, y + r, r, h - 2 * r, color);
    fill_rect(c, x + w - r, y + r, r, h - 2 * r, color);
    fill_circle(c, x + r, y + r, r, color);
    fill_circle(c, x + w - r - 1, y + r, r, color);
    fill_circle(c, x + r, y + h - r - 1, r, color);
    fill_circle(c, x + w - r - 1, y + h - r - 1, r, color);
}

static void draw_expressive_eye(const nova_canvas_t *c,
                                int cx,
                                int cy,
                                int w,
                                int h,
                                int r,
                                int gaze_dx,
                                int gaze_dy,
                                uint16_t col_glow,
                                uint16_t col_eye,
                                uint16_t col_hi,
                                uint16_t col_sparkle) {
    fill_round_rect(c, cx - w / 2 - 3, cy - h / 2 - 3, w + 6, h + 6, r + 3, col_glow);
    fill_round_rect(c, cx - w / 2, cy - h / 2, w, h, r, col_eye);
    int sp_r = clamp_i(w / 6, 3, 7);
    int hi_r = clamp_i(w / 10, 2, 4);
    fill_circle(c, cx - w / 5 + gaze_dx, cy - h / 4 + gaze_dy, sp_r, col_sparkle);
    fill_circle(c, cx + w / 5 + gaze_dx / 2, cy + h / 5 + gaze_dy / 2, hi_r, col_hi);
}

static void draw_thick_line(const nova_canvas_t *c, int x0, int y0, int x1, int y1, int radius, uint16_t color) {
    int pad = radius > 1 ? radius : 0;
    int min_x = (x0 < x1 ? x0 : x1) - pad;
    int max_x = (x0 > x1 ? x0 : x1) + pad;
    int min_y = (y0 < y1 ? y0 : y1) - pad;
    int max_y = (y0 > y1 ? y0 : y1) + pad;
    if (!clip_rect_bounds(c, min_x, min_y, max_x, max_y, NULL, NULL, NULL, NULL)) return;

    int dx = abs(x1 - x0);
    int sx = x0 < x1 ? 1 : -1;
    int dy = -abs(y1 - y0);
    int sy = y0 < y1 ? 1 : -1;
    int err = dx + dy;

    while (1) {
        if (radius <= 1) {
            put_px(c, x0, y0, color);
        } else {
            fill_circle(c, x0, y0, radius, color);
        }
        if (x0 == x1 && y0 == y1) break;
        int e2 = 2 * err;
        if (e2 >= dy) {
            err += dy;
            x0 += sx;
        }
        if (e2 <= dx) {
            err += dx;
            y0 += sy;
        }
    }
}

/* Draw upper (top_half=true: ^) or lower (top_half=false: U) thick circular arc */
static void draw_semi_arc(const nova_canvas_t *c, int cx, int cy, int r_outer, int thickness, bool top_half, uint16_t color) {
    if (r_outer <= 0 || thickness <= 0) return;
    int y_min = top_half ? (cy - r_outer) : cy;
    int y_max = top_half ? cy : (cy + r_outer);
    int x0, y0, x1, y1;
    if (!clip_rect_bounds(c, cx - r_outer, y_min, cx + r_outer, y_max, &x0, &y0, &x1, &y1)) return;
    int r_in = r_outer - thickness;
    if (r_in < 0) r_in = 0;
    int ro2 = r_outer * r_outer;
    int ri2 = r_in * r_in;
    for (int py = y0; py <= y1; py++) {
        int dy = py - cy;
        int dy2 = dy * dy;
        uint16_t *row = &c->buf[(size_t)(py - (int)c->y_start) * c->width];
        for (int px = x0; px <= x1; px++) {
            int dx = px - cx;
            int d2 = dx * dx + dy2;
            if (d2 <= ro2 && d2 >= ri2) {
                row[px] = color;
            }
        }
    }
}

static void draw_glyph_z(const nova_canvas_t *c, int x, int y, int scale, uint16_t color) {
    if (scale <= 0) return;
    if (!clip_rect_bounds(c, x, y, x + 5 * scale - 1, y + 7 * scale - 1, NULL, NULL, NULL, NULL)) return;
    static const uint8_t z_rows[7] = {
        0b11111,
        0b00001,
        0b00010,
        0b00100,
        0b01000,
        0b10000,
        0b11111,
    };
    for (int r = 0; r < 7; r++) {
        for (int col = 0; col < 5; col++) {
            if (z_rows[r] & (1U << (4 - col))) {
                fill_rect(c, x + col * scale, y + r * scale, scale, scale, color);
            }
        }
    }
}

static const uint8_t *glyph_5x7_rows(char ch) {
    static const uint8_t digits[10][7] = {
        {0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110}, /* 0 */
        {0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110}, /* 1 */
        {0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111}, /* 2 */
        {0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110}, /* 3 */
        {0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010}, /* 4 */
        {0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110}, /* 5 */
        {0b01110, 0b10000, 0b11110, 0b10001, 0b10001, 0b10001, 0b01110}, /* 6 */
        {0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000}, /* 7 */
        {0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110}, /* 8 */
        {0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00001, 0b01110}, /* 9 */
    };
    static const uint8_t letters[26][7] = {
        {0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001}, /* A */
        {0b11110, 0b10001, 0b10001, 0b11110, 0b10001, 0b10001, 0b11110}, /* B */
        {0b01110, 0b10001, 0b10000, 0b10000, 0b10000, 0b10001, 0b01110}, /* C */
        {0b11100, 0b10010, 0b10001, 0b10001, 0b10001, 0b10010, 0b11100}, /* D */
        {0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b11111}, /* E */
        {0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b10000}, /* F */
        {0b01110, 0b10001, 0b10000, 0b10111, 0b10001, 0b10001, 0b01110}, /* G */
        {0b10001, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001}, /* H */
        {0b01110, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110}, /* I */
        {0b00111, 0b00010, 0b00010, 0b00010, 0b10010, 0b10010, 0b01100}, /* J */
        {0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001}, /* K */
        {0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b11111}, /* L */
        {0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001}, /* M */
        {0b10001, 0b11001, 0b10101, 0b10011, 0b10001, 0b10001, 0b10001}, /* N */
        {0b01110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110}, /* O */
        {0b11110, 0b10001, 0b10001, 0b11110, 0b10000, 0b10000, 0b10000}, /* P */
        {0b01110, 0b10001, 0b10001, 0b10001, 0b10101, 0b10010, 0b01101}, /* Q */
        {0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001}, /* R */
        {0b01111, 0b10000, 0b10000, 0b01110, 0b00001, 0b00001, 0b11110}, /* S */
        {0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100}, /* T */
        {0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110}, /* U */
        {0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01010, 0b00100}, /* V */
        {0b10001, 0b10001, 0b10001, 0b10101, 0b10101, 0b11011, 0b10001}, /* W */
        {0b10001, 0b10001, 0b01010, 0b00100, 0b01010, 0b10001, 0b10001}, /* X */
        {0b10001, 0b10001, 0b01010, 0b00100, 0b00100, 0b00100, 0b00100}, /* Y */
        {0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b10000, 0b11111}, /* Z */
    };
    static const uint8_t colon[7] = {0b00000, 0b00100, 0b00100, 0b00000, 0b00100, 0b00100, 0b00000};
    static const uint8_t dash[7]  = {0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000};
    static const uint8_t bang[7]  = {0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00000, 0b00100};
    static const uint8_t dot[7]   = {0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b00100};
    static const uint8_t space[7] = {0, 0, 0, 0, 0, 0, 0};

    if (ch >= '0' && ch <= '9') return digits[ch - '0'];
    char up = (char)toupper((unsigned char)ch);
    if (up >= 'A' && up <= 'Z') return letters[up - 'A'];
    if (ch == ':') return colon;
    if (ch == '-') return dash;
    if (ch == '!') return bang;
    if (ch == '.') return dot;
    return space;
}

static void draw_text_5x7(const nova_canvas_t *c, int x, int y, int scale, uint16_t color, const char *text) {
    if (!text || scale <= 0) return;
    int step = 6 * scale;
    int cx = x;
    for (const char *p = text; *p; p++) {
        const uint8_t *rows = glyph_5x7_rows(*p);
        if (clip_rect_bounds(c, cx, y, cx + 5 * scale - 1, y + 7 * scale - 1, NULL, NULL, NULL, NULL)) {
            for (int r = 0; r < 7; r++) {
                for (int col = 0; col < 5; col++) {
                    if (rows[r] & (1U << (4 - col))) {
                        fill_rect(c, cx + col * scale, y + r * scale, scale, scale, color);
                    }
                }
            }
        }
        cx += step;
    }
}

static void draw_pomodoro_overlay(const nova_canvas_t *c) {
    nova_pomodoro_overlay_t pomo;
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(10)) == pdTRUE) {
        pomo = s_pomodoro;
        xSemaphoreGive(s_mutex);
    } else {
        pomo = s_pomodoro;
    }
    if (!pomo.active) return;

    uint32_t rem = pomo.remaining_seconds;
    if (!pomo.paused) {
        int64_t elapsed_ms = emotion_now_ms() - pomo.updated_ms;
        if (elapsed_ms > 0) {
            uint32_t elapsed_sec = (uint32_t)(elapsed_ms / 1000LL);
            rem = (elapsed_sec >= rem) ? 0U : (rem - elapsed_sec);
        }
    }

    int box_x = 14;
    int box_w = (int)c->width - 28;
    int box_h = 46;
    int box_y = (int)c->total_height - box_h - 8;
    uint16_t col_border = pack_color(pomo.paused ? NOVA_COLOR_EYE_SURPRISED_HEX : NOVA_COLOR_EYE_IDLE_HEX, c->swap_bytes);
    uint16_t col_bg = pack_color(NOVA_COLOR_SURFACE_HEX, c->swap_bytes);
    uint16_t col_fg = pack_color(NOVA_COLOR_SPARKLE_HEX, c->swap_bytes);
    uint16_t col_track = pack_color(NOVA_COLOR_BEZEL_HEX, c->swap_bytes);

    fill_round_rect(c, box_x - 2, box_y - 2, box_w + 4, box_h + 4, 11, col_border);
    fill_round_rect(c, box_x, box_y, box_w, box_h, 9, col_bg);

    const char *label = pomo.paused ? "PAUSE" : "FOCUS";
    draw_text_5x7(c, box_x + 10, box_y + 12, 2, col_border, label);

    char clock_buf[8];
    uint32_t mm = rem / 60U;
    uint32_t ss = rem % 60U;
    if (mm > 99U) mm = 99U;
    snprintf(clock_buf, sizeof(clock_buf), "%02u:%02u", (unsigned)mm, (unsigned)ss);
    draw_text_5x7(c, box_x + box_w - 98, box_y + 8, 3, col_fg, clock_buf);

    int bar_x = box_x + 10;
    int bar_w = box_w - 20;
    int bar_y = box_y + box_h - 9;
    fill_round_rect(c, bar_x, bar_y, bar_w, 4, 2, col_track);
    int fill_w = (pomo.total_seconds > 0) ? (int)((uint64_t)bar_w * rem / pomo.total_seconds) : 0;
    if (fill_w > 0) {
        fill_round_rect(c, bar_x, bar_y, clamp_i(fill_w, 4, bar_w), 4, 2, col_border);
    }
}

static void draw_notify_overlay(const nova_canvas_t *c) {
    nova_notify_overlay_t note;
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(10)) == pdTRUE) {
        note = s_notify;
        if (note.active && emotion_now_ms() >= note.until_ms) {
            s_notify.active = false;
            note.active = false;
        }
        xSemaphoreGive(s_mutex);
    } else {
        note = s_notify;
    }
    if (!note.active) return;

    int box_x = 10;
    int box_w = (int)c->width - 20;
    int box_y = 8;
    int box_h = 34;
    uint16_t col_border = pack_color(NOVA_COLOR_EYE_SURPRISED_HEX, c->swap_bytes);
    uint16_t col_bg = pack_color(NOVA_COLOR_SURFACE_HEX, c->swap_bytes);
    uint16_t col_fg = pack_color(NOVA_COLOR_SPARKLE_HEX, c->swap_bytes);

    fill_round_rect(c, box_x - 2, box_y - 2, box_w + 4, box_h + 4, 10, col_border);
    fill_round_rect(c, box_x, box_y, box_w, box_h, 8, col_bg);
    fill_circle(c, box_x + 15, box_y + box_h / 2, 6, col_border);

    char short_title[17];
    strncpy(short_title, note.title, 16);
    short_title[16] = '\0';
    draw_text_5x7(c, box_x + 28, box_y + 10, 2, col_fg, short_title);
}

static void draw_privacy_badges(const nova_canvas_t *c, const nova_emotion_state_t *st) {
    int w = (int)c->width;
    int h = (int)c->total_height;
    int min_d = w < h ? w : h;
    int badge_r = clamp_i(min_d / 20, 6, 14);
    int pad = clamp_i(min_d / 24, 6, 14);
    int cy = pad + badge_r;

    int cam_cx = w - pad - badge_r;
    int mic_cx = cam_cx - (badge_r * 2 + pad / 2 + 2);

    uint16_t dim_bg = pack_color(NOVA_COLOR_BADGE_DIM_HEX, c->swap_bytes);
    uint16_t fg = pack_color(NOVA_COLOR_BADGE_FG_HEX, c->swap_bytes);
    uint16_t mic_bg = st->mic_active ? pack_color(NOVA_COLOR_MIC_ACTIVE_HEX, c->swap_bytes) : dim_bg;
    uint16_t cam_bg = st->cam_active ? pack_color(NOVA_COLOR_CAM_ACTIVE_HEX, c->swap_bytes) : dim_bg;

    /* Microphone badge */
    fill_circle(c, mic_cx, cy, badge_r, mic_bg);
    if (st->mic_active) {
        int mw = clamp_i(badge_r / 2, 2, 5);
        int mh = clamp_i(badge_r, 5, 10);
        fill_round_rect(c, mic_cx - mw / 2, cy - mh / 2 - 1, mw, mh, 1, fg);
        fill_rect(c, mic_cx - mw, cy + mh / 2 - 1, mw * 2 + 1, 2, fg);
        fill_rect(c, mic_cx, cy + mh / 2, 1, 3, fg);
    } else {
        fill_circle(c, mic_cx, cy, clamp_i(badge_r / 4, 2, 4), pack_color(NOVA_COLOR_BEZEL_HEX, c->swap_bytes));
    }

    /* Camera badge */
    fill_circle(c, cam_cx, cy, badge_r, cam_bg);
    if (st->cam_active) {
        int cw = clamp_i(badge_r, 6, 14);
        int ch = clamp_i((badge_r * 2) / 3, 4, 10);
        fill_round_rect(c, cam_cx - cw / 2, cy - ch / 2, cw, ch, 2, fg);
        fill_circle(c, cam_cx, cy, clamp_i(ch / 3, 2, 4), cam_bg);
    } else {
        fill_circle(c, cam_cx, cy, clamp_i(badge_r / 4, 2, 4), pack_color(NOVA_COLOR_BEZEL_HEX, c->swap_bytes));
    }
}

static uint32_t eye_color_for_emotion(nova_emotion_t emotion) {
    switch (emotion) {
        case NOVA_EMOTION_IDLE:      return NOVA_COLOR_EYE_IDLE_HEX;
        case NOVA_EMOTION_LISTENING: return NOVA_COLOR_EYE_LISTEN_HEX;
        case NOVA_EMOTION_THINKING:  return NOVA_COLOR_EYE_THINK_HEX;
        case NOVA_EMOTION_SPEAKING:  return NOVA_COLOR_EYE_SPEAK_HEX;
        case NOVA_EMOTION_HAPPY:     return NOVA_COLOR_EYE_HAPPY_HEX;
        case NOVA_EMOTION_SAD:       return NOVA_COLOR_EYE_SAD_HEX;
        case NOVA_EMOTION_SURPRISED: return NOVA_COLOR_EYE_SURPRISED_HEX;
        case NOVA_EMOTION_SLEEPING:  return NOVA_COLOR_EYE_SLEEP_HEX;
        case NOVA_EMOTION_ERROR:     return NOVA_COLOR_EYE_ERROR_HEX;
        default:                     return NOVA_COLOR_EYE_IDLE_HEX;
    }
}

esp_err_t nova_emotion_render_rgb565_band(uint16_t *band_rgb565,
                                          uint16_t width,
                                          uint16_t total_height,
                                          uint16_t y_start,
                                          uint16_t band_height,
                                          const nova_emotion_state_t *state,
                                          bool swap_bytes) {
    if (!band_rgb565 || !state) return ESP_ERR_INVALID_ARG;
    if (width < 64 || total_height < 64 || band_height == 0) return ESP_ERR_INVALID_ARG;
    if ((uint32_t)y_start + band_height > total_height) return ESP_ERR_INVALID_ARG;

    nova_canvas_t canvas = {
        .buf = band_rgb565,
        .width = width,
        .total_height = total_height,
        .y_start = y_start,
        .band_height = band_height,
        .swap_bytes = swap_bytes,
    };

    const uint16_t col_bg = pack_color(NOVA_COLOR_BG_HEX, swap_bytes);
    const uint16_t col_bezel = pack_color(NOVA_COLOR_BEZEL_HEX, swap_bytes);
    const uint16_t col_eye = pack_color(eye_color_for_emotion(state->emotion), swap_bytes);
    const uint16_t col_glow = pack_color(NOVA_COLOR_EYE_GLOW_HEX, swap_bytes);
    const uint16_t col_sparkle = pack_color(NOVA_COLOR_SPARKLE_HEX, swap_bytes);
    const uint16_t col_cheek = pack_color(NOVA_COLOR_CHEEK_HEX, swap_bytes);
    const uint16_t col_cheek_dim = pack_color(NOVA_COLOR_CHEEK_DIM_HEX, swap_bytes);
    const uint16_t col_hi = pack_color(NOVA_COLOR_HIGHLIGHT_HEX, swap_bytes);
    const uint16_t col_mouth = pack_color(NOVA_COLOR_MOUTH_HEX, swap_bytes);

    /* 1. Clear band background */
    size_t px_count = (size_t)width * band_height;
    for (size_t i = 0; i < px_count; i++) {
        band_rgb565[i] = col_bg;
    }

    int w = (int)width;
    int h = (int)total_height;
    int min_d = w < h ? w : h;

    /* Subtle visor rounded inner bezel accent */
    fill_rect(&canvas, 10, 5, w - 20, 2, col_bezel);
    fill_rect(&canvas, 10, h - 7, w - 20, 2, col_bezel);
    fill_rect(&canvas, 5, 10, 2, h - 20, col_bezel);
    fill_rect(&canvas, w - 7, 10, 2, h - 20, col_bezel);

    /* 2. Privacy badges in top-right corner */
    draw_privacy_badges(&canvas, state);

    /* 3. Face geometry scaled to panel dimensions */
    int eye_y = (h * 41) / 100;
    int lx = (w * 32) / 100;
    int rx = (w * 68) / 100;
    int eye_w = clamp_i((min_d * 19) / 100, 14, 64);
    int eye_h = clamp_i((min_d * 24) / 100, 16, 76);
    int eye_r = clamp_i(eye_w / 3, 4, 20);
    int mouth_y = (h * 72) / 100;
    int mouth_cx = w / 2;

    int ext_gx = clamp_i((int)state->gaze_x, -100, 100);
    int ext_gy = clamp_i((int)state->gaze_y, -100, 100);
    int ext_dx = (ext_gx * 10) / 100;
    int ext_dy = (ext_gy * 7) / 100;
    int pup_dx = (ext_gx * 6) / 100;
    int pup_dy = (ext_gy * 4) / 100;
    bool has_ext_gaze = (ext_gx != 0 || ext_gy != 0);

    /* Rosy cheeks for lively companion emotions */
    if (state->emotion == NOVA_EMOTION_IDLE ||
        state->emotion == NOVA_EMOTION_LISTENING ||
        state->emotion == NOVA_EMOTION_SPEAKING ||
        state->emotion == NOVA_EMOTION_HAPPY) {
        uint16_t blush_col = (state->emotion == NOVA_EMOTION_HAPPY) ? col_cheek : col_cheek_dim;
        int cheek_rx = clamp_i(min_d / 16, 6, 18);
        int cheek_ry = clamp_i(min_d / 28, 4, 10);
        int cheek_y = eye_y + eye_h / 2 + clamp_i(min_d / 26, 4, 12);
        fill_ellipse(&canvas, lx - eye_w / 3, cheek_y, cheek_rx, cheek_ry, blush_col);
        fill_ellipse(&canvas, rx + eye_w / 3, cheek_y, cheek_rx, cheek_ry, blush_col);
    }

    uint32_t blink_mod = state->anim_step % 36U;
    bool can_blink = (state->emotion == NOVA_EMOTION_IDLE ||
                      state->emotion == NOVA_EMOTION_LISTENING ||
                      state->emotion == NOVA_EMOTION_HAPPY ||
                      state->emotion == NOVA_EMOTION_SPEAKING);
    int blink_stage = can_blink ? ((blink_mod == 34U) ? 2 : ((blink_mod == 33U || blink_mod == 35U) ? 1 : 0)) : 0;

    /* 4. Render Eyes + Emotion-specific accents */
    if (blink_stage == 2) {
        int slit_h = clamp_i(min_d / 44, 3, 6);
        fill_round_rect(&canvas, lx - eye_w / 2, eye_y - slit_h / 2, eye_w, slit_h, 2, col_eye);
        fill_round_rect(&canvas, rx - eye_w / 2, eye_y - slit_h / 2, eye_w, slit_h, 2, col_eye);
    } else if (blink_stage == 1) {
        int half_h = clamp_i(eye_h / 3, 6, 20);
        fill_round_rect(&canvas, lx - eye_w / 2, eye_y - half_h / 2, eye_w, half_h, 4, col_eye);
        fill_round_rect(&canvas, rx - eye_w / 2, eye_y - half_h / 2, eye_w, half_h, 4, col_eye);
    } else {
        switch (state->emotion) {
            case NOVA_EMOTION_IDLE: {
                static const int8_t bob_table[8] = {0, -1, -2, -1, 0, 1, 2, 1};
                static const int8_t glance_table[16] = {0, 0, 0, 0, 2, 3, 2, 0, 0, 0, 0, 0, -2, -3, -2, 0};
                int bob = (int)bob_table[(state->anim_step / 2U) % 8U];
                int gdx = has_ext_gaze ? pup_dx : (int)glance_table[(state->anim_step / 3U) % 16U];
                int gdy = has_ext_gaze ? pup_dy : 0;
                draw_expressive_eye(&canvas, lx + ext_dx, eye_y + bob + ext_dy, eye_w, eye_h, eye_r,
                                    gdx, gdy, col_glow, col_eye, col_hi, col_sparkle);
                draw_expressive_eye(&canvas, rx + ext_dx, eye_y + bob + ext_dy, eye_w, eye_h, eye_r,
                                    gdx, gdy, col_glow, col_eye, col_hi, col_sparkle);
                break;
            }
            case NOVA_EMOTION_LISTENING: {
                int pulse_r = eye_w / 2 + 7 + (int)((state->anim_step % 6U) * 2U);
                int pulse_r2 = pulse_r + 5;
                draw_circle_ring(&canvas, lx + ext_dx, eye_y + ext_dy, pulse_r2, 2, col_bezel);
                draw_circle_ring(&canvas, rx + ext_dx, eye_y + ext_dy, pulse_r2, 2, col_bezel);
                draw_circle_ring(&canvas, lx + ext_dx, eye_y + ext_dy, pulse_r, 2, col_glow);
                draw_circle_ring(&canvas, rx + ext_dx, eye_y + ext_dy, pulse_r, 2, col_glow);
                draw_expressive_eye(&canvas, lx + ext_dx, eye_y + ext_dy, eye_w + 2, eye_h + 6, eye_r,
                                    pup_dx, pup_dy - 1, col_glow, col_eye, col_hi, col_sparkle);
                draw_expressive_eye(&canvas, rx + ext_dx, eye_y + ext_dy, eye_w + 2, eye_h + 6, eye_r,
                                    pup_dx, pup_dy - 1, col_glow, col_eye, col_hi, col_sparkle);
                break;
            }
            case NOVA_EMOTION_THINKING: {
                static const int8_t sweep_x[8] = {-4, -2, 0, 3, 5, 3, 0, -2};
                int look_dx = (int)sweep_x[(state->anim_step / 2U) % 8U];
                int look_dy = -4;
                int th_h = (eye_h * 4) / 5;
                draw_expressive_eye(&canvas, lx + look_dx, eye_y + look_dy, eye_w, th_h, eye_r,
                                    look_dx / 2, -2, col_glow, col_eye, col_hi, col_sparkle);
                draw_expressive_eye(&canvas, rx + look_dx, eye_y + look_dy, eye_w, th_h, eye_r,
                                    look_dx / 2, -2, col_glow, col_eye, col_hi, col_sparkle);
                break;
            }
            case NOVA_EMOTION_SPEAKING: {
                int bob = (int)((state->anim_step % 4U) < 2U ? -1 : 1);
                draw_expressive_eye(&canvas, lx + ext_dx, eye_y + bob + ext_dy, eye_w, eye_h + 2, eye_r,
                                    pup_dx, bob + pup_dy, col_glow, col_eye, col_hi, col_sparkle);
                draw_expressive_eye(&canvas, rx + ext_dx, eye_y + bob + ext_dy, eye_w, eye_h + 2, eye_r,
                                    pup_dx, bob + pup_dy, col_glow, col_eye, col_hi, col_sparkle);
                break;
            }
            case NOVA_EMOTION_HAPPY: {
                int arc_r = clamp_i(eye_w / 2 + 4, 10, 34);
                int arc_t = clamp_i(min_d / 32, 4, 9);
                int hop = (int)((state->anim_step % 4U) < 2U ? -2 : 0);
                draw_semi_arc(&canvas, lx + ext_dx, eye_y + arc_r / 3 + hop + ext_dy, arc_r, arc_t, true, col_eye);
                draw_semi_arc(&canvas, rx + ext_dx, eye_y + arc_r / 3 + hop + ext_dy, arc_r, arc_t, true, col_eye);
                fill_circle(&canvas, lx + ext_dx - arc_r / 2, eye_y - arc_r / 4 + hop + ext_dy, clamp_i(min_d / 75, 2, 4), col_sparkle);
                fill_circle(&canvas, rx + ext_dx + arc_r / 2, eye_y - arc_r / 4 + hop + ext_dy, clamp_i(min_d / 75, 2, 4), col_sparkle);
                break;
            }
            case NOVA_EMOTION_SAD: {
                int thick = clamp_i(min_d / 40, 3, 6);
                draw_thick_line(&canvas, lx - eye_w / 2, eye_y + 4, lx + eye_w / 2, eye_y - 6, thick, col_eye);
                draw_thick_line(&canvas, rx - eye_w / 2, eye_y - 6, rx + eye_w / 2, eye_y + 4, thick, col_eye);
                fill_round_rect(&canvas, lx - eye_w / 3, eye_y + 4, (eye_w * 2) / 3, eye_h / 2, 4, col_eye);
                fill_round_rect(&canvas, rx - eye_w / 3, eye_y + 4, (eye_w * 2) / 3, eye_h / 2, 4, col_eye);
                /* Teardrop accent */
                int tear_y = eye_y + eye_h / 2 + 10 + (int)(state->anim_step % 3U) * 2;
                fill_circle(&canvas, rx + eye_w / 3, tear_y, clamp_i(min_d / 60, 2, 4), col_hi);
                break;
            }
            case NOVA_EMOTION_SURPRISED: {
                int ring_r = clamp_i(eye_w / 2 + 4, 10, 34);
                int ring_t = clamp_i(min_d / 36, 4, 8);
                draw_circle_ring(&canvas, lx + ext_dx, eye_y + ext_dy, ring_r, ring_t, col_eye);
                draw_circle_ring(&canvas, rx + ext_dx, eye_y + ext_dy, ring_r, ring_t, col_eye);
                fill_circle(&canvas, lx + ext_dx + pup_dx, eye_y + ext_dy + pup_dy, clamp_i(ring_r / 4, 3, 8), col_hi);
                fill_circle(&canvas, rx + ext_dx + pup_dx, eye_y + ext_dy + pup_dy, clamp_i(ring_r / 4, 3, 8), col_hi);
                break;
            }
            case NOVA_EMOTION_SLEEPING: {
                int bar_h = clamp_i(min_d / 45, 3, 6);
                fill_round_rect(&canvas, lx - eye_w / 2, eye_y, eye_w, bar_h, 2, col_eye);
                fill_round_rect(&canvas, rx - eye_w / 2, eye_y, eye_w, bar_h, 2, col_eye);
                /* Floating Zzz glyphs */
                int drift = (int)(state->anim_step % 4U) * 3;
                draw_glyph_z(&canvas, rx + eye_w / 2 + 4, eye_y - 16 - drift, 2, col_hi);
                draw_glyph_z(&canvas, rx + eye_w / 2 + 16, eye_y - 30 - drift, 2, col_eye);
                draw_glyph_z(&canvas, rx + eye_w / 2 + 28, eye_y - 46 - drift, 3, col_hi);
                break;
            }
            case NOVA_EMOTION_ERROR: {
                int half = clamp_i(eye_w / 2, 8, 28);
                int thick = clamp_i(min_d / 48, 3, 6);
                draw_thick_line(&canvas, lx - half, eye_y - half, lx + half, eye_y + half, thick, col_eye);
                draw_thick_line(&canvas, lx - half, eye_y + half, lx + half, eye_y - half, thick, col_eye);
                draw_thick_line(&canvas, rx - half, eye_y - half, rx + half, eye_y + half, thick, col_eye);
                draw_thick_line(&canvas, rx - half, eye_y + half, rx + half, eye_y - half, thick, col_eye);
                /* Alert badge top-left */
                fill_circle(&canvas, 22, 22, 10, col_eye);
                fill_rect(&canvas, 21, 15, 3, 8, col_hi);
                fill_rect(&canvas, 21, 25, 3, 3, col_hi);
                break;
            }
            default:
                break;
        }
    }

    /* 5. Render Mouth */
    switch (state->emotion) {
        case NOVA_EMOTION_IDLE:
            draw_semi_arc(&canvas, mouth_cx, mouth_y - 6, clamp_i(min_d / 12, 10, 22), 3, false, col_mouth);
            break;

        case NOVA_EMOTION_LISTENING: {
            int mr = clamp_i(min_d / 28, 5, 10) + (int)(state->anim_step % 2U) * 2;
            draw_circle_ring(&canvas, mouth_cx, mouth_y, mr, 3, col_eye);
            break;
        }

        case NOVA_EMOTION_THINKING: {
            int dot_r = clamp_i(min_d / 48, 3, 6);
            int spacing = dot_r * 4;
            int active_idx = (int)(state->anim_step % 3U);
            for (int i = 0; i < 3; i++) {
                int dx = (i - 1) * spacing;
                int r = (i == active_idx) ? (dot_r + 2) : dot_r;
                uint16_t dc = (i == active_idx) ? col_eye : col_bezel;
                fill_circle(&canvas, mouth_cx + dx, mouth_y, r, dc);
            }
            break;
        }

        case NOVA_EMOTION_SPEAKING: {
            /* 7-bar smooth animated voice waveform */
            int bar_w = clamp_i(min_d / 42, 3, 7);
            int gap = bar_w + clamp_i(min_d / 55, 2, 5);
            static const int base_heights[7] = {8, 16, 26, 34, 26, 16, 8};
            static const int wave_mod[6] = {2, 8, 15, 20, 13, 5};
            for (int i = 0; i < 7; i++) {
                uint32_t phase = (state->anim_step + (uint32_t)i) % 6U;
                int bh = clamp_i((base_heights[i] + wave_mod[phase]) * min_d / 240, 6, 48);
                int bx = mouth_cx + (i - 3) * gap - bar_w / 2;
                int by = mouth_y - bh / 2;
                fill_round_rect(&canvas, bx - 1, by - 1, bar_w + 2, bh + 2, 3, col_glow);
                fill_round_rect(&canvas, bx, by, bar_w, bh, 2, (i == 3) ? col_sparkle : col_eye);
            }
            break;
        }

        case NOVA_EMOTION_HAPPY:
            draw_semi_arc(&canvas, mouth_cx, mouth_y - 10, clamp_i(min_d / 8, 16, 34), 4, false, col_eye);
            break;

        case NOVA_EMOTION_SAD:
            draw_semi_arc(&canvas, mouth_cx, mouth_y + 12, clamp_i(min_d / 10, 12, 26), 4, true, col_mouth);
            break;

        case NOVA_EMOTION_SURPRISED:
            draw_circle_ring(&canvas, mouth_cx, mouth_y, clamp_i(min_d / 18, 8, 16), 4, col_eye);
            break;

        case NOVA_EMOTION_SLEEPING:
            fill_round_rect(&canvas, mouth_cx - 8, mouth_y, 16, 4, 2, col_eye);
            break;

        case NOVA_EMOTION_ERROR: {
            int half_w = clamp_i(min_d / 10, 14, 28);
            draw_thick_line(&canvas, mouth_cx - half_w, mouth_y + 4, mouth_cx - half_w / 2, mouth_y - 4, 2, col_eye);
            draw_thick_line(&canvas, mouth_cx - half_w / 2, mouth_y - 4, mouth_cx, mouth_y + 4, 2, col_eye);
            draw_thick_line(&canvas, mouth_cx, mouth_y + 4, mouth_cx + half_w / 2, mouth_y - 4, 2, col_eye);
            draw_thick_line(&canvas, mouth_cx + half_w / 2, mouth_y - 4, mouth_cx + half_w, mouth_y + 4, 2, col_eye);
            break;
        }

        default:
            break;
    }

    draw_pomodoro_overlay(&canvas);
    draw_notify_overlay(&canvas);

    return ESP_OK;
}

esp_err_t nova_emotion_render_rgb565_frame(uint16_t *fb_rgb565,
                                           uint16_t width,
                                           uint16_t height,
                                           const nova_emotion_state_t *state,
                                           bool swap_bytes) {
    return nova_emotion_render_rgb565_band(fb_rgb565, width, height, 0, height, state, swap_bytes);
}

#ifdef CONFIG_NOVA_LVGL_ENABLE
esp_err_t nova_emotion_lvgl_bind_canvas(lv_obj_t *canvas, uint16_t width, uint16_t height) {
    if (!canvas || width < 64 || height < 64) return ESP_ERR_INVALID_ARG;
    s_lvgl_canvas = canvas;
    s_lvgl_w = width;
    s_lvgl_h = height;
    ESP_LOGI(TAG, "LVGL canvas bound (%ux%u)", (unsigned)width, (unsigned)height);
    return ESP_OK;
}

esp_err_t nova_emotion_lvgl_render(const nova_emotion_state_t *state) {
    if (!s_lvgl_canvas || !state) return ESP_ERR_INVALID_STATE;
    lv_draw_buf_t *draw_buf = lv_canvas_get_draw_buf(s_lvgl_canvas);
    if (!draw_buf || !draw_buf->data) return ESP_ERR_INVALID_STATE;
    esp_err_t err = nova_emotion_render_rgb565_frame((uint16_t *)draw_buf->data, s_lvgl_w, s_lvgl_h, state, false);
    if (err == ESP_OK) {
        lv_obj_invalidate(s_lvgl_canvas);
    }
    return err;
}
#endif
