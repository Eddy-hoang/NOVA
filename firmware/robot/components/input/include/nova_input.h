#pragma once

#include <stdbool.h>
#include "esp_err.h"
#include "sdkconfig.h"

#ifdef __cplusplus
extern "C" {
#endif

#define NOVA_INPUT_DEBOUNCE_MS      30U
#define NOVA_INPUT_LONG_PRESS_MS    2000U

typedef enum {
    NOVA_INPUT_EVENT_PRESS = 0,
    NOVA_INPUT_EVENT_RELEASE,
    NOVA_INPUT_EVENT_LONG_PRESS,
} nova_input_event_t;

typedef void (*nova_input_event_cb_t)(nova_input_event_t event);

/** Return canonical event name string. */
const char *nova_input_event_name(nova_input_event_t event);

/**
 * Initialize debounced push-button driver (30ms debounce, 2000ms long-press).
 *
 * Safety guard: If `gpio_num < 0` or (`gpio_num == 0` when
 * `CONFIG_NOVA_PTT_GPIO_VERIFIED` is not set), physical GPIO ISR is disabled
 * to avoid interfering with the GPIO0 BOOT strapping pin; software triggers via
 * `nova_input_trigger_event()` still operate normally.
 */
esp_err_t nova_input_init(int gpio_num, bool active_low, nova_input_event_cb_t cb);

/** Inject a button event in software (e.g. from UART console / dev triggers). */
esp_err_t nova_input_trigger_event(nova_input_event_t ev);

/** Return true if physical GPIO ISR monitoring is active. */
bool nova_input_is_physical_gpio_enabled(void);

/** Return true if the button is currently considered pressed. */
bool nova_input_is_pressed(void);

/** Deinitialize timers and remove GPIO ISR handler if attached. */
esp_err_t nova_input_deinit(void);

#ifdef __cplusplus
}
#endif
