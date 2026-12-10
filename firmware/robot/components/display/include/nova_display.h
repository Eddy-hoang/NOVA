#pragma once

#include <stdbool.h>
#include "esp_err.h"
#include "nova_state_machine.h"

#ifdef __cplusplus
extern "C" {
#endif

/** Initialize backlight PWM (GPIO38) and SPI LCD panel only if controller is enabled via Kconfig. */
esp_err_t nova_display_init(void);

/** Set LCD backlight brightness [0..100] via LEDC PWM on GPIO38. */
esp_err_t nova_display_set_brightness(int brightness_percent);

/** Render current robot expression & status indicators (no-op log when LCD controller unverified). */
void nova_emotion_render_state(nova_robot_state_t state, bool mic_active, bool cam_active);

#ifdef __cplusplus
}
#endif
