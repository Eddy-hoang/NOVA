#include "nova_input.h"

#include "driver/gpio.h"
#include "esp_attr.h"
#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/timers.h"

static const char *TAG = "nova_input";

static bool s_initialized = false;
static bool s_physical_gpio_enabled = false;
static int s_gpio_num = -1;
static bool s_active_low = true;
static bool s_pressed = false;
static bool s_long_press_fired = false;
static nova_input_event_cb_t s_cb = NULL;

static TimerHandle_t s_debounce_timer = NULL;
static TimerHandle_t s_long_press_timer = NULL;

const char *nova_input_event_name(nova_input_event_t event) {
    switch (event) {
        case NOVA_INPUT_EVENT_PRESS:      return "PRESS";
        case NOVA_INPUT_EVENT_RELEASE:    return "RELEASE";
        case NOVA_INPUT_EVENT_LONG_PRESS: return "LONG_PRESS";
        default:                          return "UNKNOWN";
    }
}

static void dispatch_event(nova_input_event_t ev) {
    if (s_cb) {
        s_cb(ev);
    }
}

static bool read_raw_pressed(void) {
    if (!s_physical_gpio_enabled || s_gpio_num < 0) {
        return s_pressed;
    }
    int level = gpio_get_level((gpio_num_t)s_gpio_num);
    return s_active_low ? (level == 0) : (level != 0);
}

static void debounce_timer_cb(TimerHandle_t timer) {
    (void)timer;
    if (!s_initialized || !s_physical_gpio_enabled) {
        return;
    }

    bool now_pressed = read_raw_pressed();
    if (now_pressed && !s_pressed) {
        s_pressed = true;
        s_long_press_fired = false;
        if (s_long_press_timer) {
            (void)xTimerReset(s_long_press_timer, 0);
        }
        ESP_LOGD(TAG, "Physical button PRESS (GPIO%d)", s_gpio_num);
        dispatch_event(NOVA_INPUT_EVENT_PRESS);
    } else if (!now_pressed && s_pressed) {
        s_pressed = false;
        if (s_long_press_timer) {
            (void)xTimerStop(s_long_press_timer, 0);
        }
        ESP_LOGD(TAG, "Physical button RELEASE (GPIO%d)", s_gpio_num);
        dispatch_event(NOVA_INPUT_EVENT_RELEASE);
    }
}

static void long_press_timer_cb(TimerHandle_t timer) {
    (void)timer;
    if (!s_initialized) {
        return;
    }
    if (s_pressed && !s_long_press_fired) {
        if (!s_physical_gpio_enabled || read_raw_pressed()) {
            s_long_press_fired = true;
            ESP_LOGD(TAG, "Button LONG_PRESS (%u ms)", (unsigned)NOVA_INPUT_LONG_PRESS_MS);
            dispatch_event(NOVA_INPUT_EVENT_LONG_PRESS);
        }
    }
}

static void IRAM_ATTR input_gpio_isr(void *arg) {
    (void)arg;
    BaseType_t hp_woken = pdFALSE;
    if (s_debounce_timer) {
        xTimerResetFromISR(s_debounce_timer, &hp_woken);
    }
    if (hp_woken == pdTRUE) {
        portYIELD_FROM_ISR();
    }
}

esp_err_t nova_input_init(int gpio_num, bool active_low, nova_input_event_cb_t cb) {
    if (s_initialized) {
        (void)nova_input_deinit();
    }

    s_gpio_num = gpio_num;
    s_active_low = active_low;
    s_cb = cb;
    s_pressed = false;
    s_long_press_fired = false;
    s_physical_gpio_enabled = false;

    bool allow_physical = (gpio_num >= 0);
#ifndef CONFIG_NOVA_PTT_GPIO_VERIFIED
    if (gpio_num == 0) {
        allow_physical = false;
    }
#endif

    if (allow_physical && !GPIO_IS_VALID_GPIO(gpio_num)) {
        ESP_LOGE(TAG, "Invalid button GPIO %d", gpio_num);
        return ESP_ERR_INVALID_ARG;
    }

    s_debounce_timer = xTimerCreate("nova_btn_deb",
                                    pdMS_TO_TICKS(NOVA_INPUT_DEBOUNCE_MS),
                                    pdFALSE,
                                    NULL,
                                    debounce_timer_cb);
    s_long_press_timer = xTimerCreate("nova_btn_lp",
                                      pdMS_TO_TICKS(NOVA_INPUT_LONG_PRESS_MS),
                                      pdFALSE,
                                      NULL,
                                      long_press_timer_cb);
    if (!s_debounce_timer || !s_long_press_timer) {
        (void)nova_input_deinit();
        return ESP_ERR_NO_MEM;
    }

    if (!allow_physical) {
        s_initialized = true;
        ESP_LOGW(TAG,
                 "Physical GPIO ISR disabled (gpio=%d, CONFIG_NOVA_PTT_GPIO_VERIFIED not set); software triggers active",
                 gpio_num);
        return ESP_OK;
    }

    gpio_config_t io_cfg = {
        .pin_bit_mask = (1ULL << gpio_num),
        .mode = GPIO_MODE_INPUT,
        .pull_up_en = active_low ? GPIO_PULLUP_ENABLE : GPIO_PULLUP_DISABLE,
        .pull_down_en = active_low ? GPIO_PULLDOWN_DISABLE : GPIO_PULLDOWN_ENABLE,
        .intr_type = GPIO_INTR_ANYEDGE,
    };
    esp_err_t err = gpio_config(&io_cfg);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "gpio_config failed on GPIO%d: %s", gpio_num, esp_err_to_name(err));
        (void)nova_input_deinit();
        return err;
    }

    err = gpio_install_isr_service(0);
    if (err != ESP_OK && err != ESP_ERR_INVALID_STATE) {
        ESP_LOGE(TAG, "gpio_install_isr_service failed: %s", esp_err_to_name(err));
        (void)nova_input_deinit();
        return err;
    }

    err = gpio_isr_handler_add((gpio_num_t)gpio_num, input_gpio_isr, NULL);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "gpio_isr_handler_add failed on GPIO%d: %s", gpio_num, esp_err_to_name(err));
        (void)nova_input_deinit();
        return err;
    }

    s_physical_gpio_enabled = true;
    s_initialized = true;
    ESP_LOGI(TAG, "Physical button initialized on GPIO%d (active_low=%d, debounce=%ums, long_press=%ums)",
             gpio_num, active_low ? 1 : 0,
             (unsigned)NOVA_INPUT_DEBOUNCE_MS, (unsigned)NOVA_INPUT_LONG_PRESS_MS);
    return ESP_OK;
}

esp_err_t nova_input_trigger_event(nova_input_event_t ev) {
    if (!s_initialized) {
        return ESP_ERR_INVALID_STATE;
    }
    if (ev < NOVA_INPUT_EVENT_PRESS || ev > NOVA_INPUT_EVENT_LONG_PRESS) {
        return ESP_ERR_INVALID_ARG;
    }

    if (ev == NOVA_INPUT_EVENT_PRESS) {
        s_pressed = true;
        s_long_press_fired = false;
    } else if (ev == NOVA_INPUT_EVENT_RELEASE) {
        s_pressed = false;
        if (s_long_press_timer) {
            (void)xTimerStop(s_long_press_timer, 0);
        }
    } else if (ev == NOVA_INPUT_EVENT_LONG_PRESS) {
        s_long_press_fired = true;
    }

    ESP_LOGI(TAG, "Software button trigger: %s", nova_input_event_name(ev));
    dispatch_event(ev);
    return ESP_OK;
}

bool nova_input_is_physical_gpio_enabled(void) {
    return s_physical_gpio_enabled;
}

bool nova_input_is_pressed(void) {
    return s_pressed;
}

esp_err_t nova_input_deinit(void) {
    if (s_physical_gpio_enabled && s_gpio_num >= 0) {
        (void)gpio_isr_handler_remove((gpio_num_t)s_gpio_num);
        (void)gpio_set_intr_type((gpio_num_t)s_gpio_num, GPIO_INTR_DISABLE);
    }
    if (s_debounce_timer) {
        (void)xTimerStop(s_debounce_timer, 0);
        (void)xTimerDelete(s_debounce_timer, 0);
        s_debounce_timer = NULL;
    }
    if (s_long_press_timer) {
        (void)xTimerStop(s_long_press_timer, 0);
        (void)xTimerDelete(s_long_press_timer, 0);
        s_long_press_timer = NULL;
    }
    s_physical_gpio_enabled = false;
    s_initialized = false;
    s_pressed = false;
    s_long_press_fired = false;
    s_gpio_num = -1;
    s_cb = NULL;
    return ESP_OK;
}
