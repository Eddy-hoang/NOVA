#include "nova_state_machine.h"

#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"

static const char *TAG = "nova_sm";
static nova_robot_state_t s_state = NOVA_STATE_BOOTING;
static SemaphoreHandle_t s_mutex = NULL;

void nova_sm_init(void) {
    if (s_mutex == NULL) {
        s_mutex = xSemaphoreCreateMutex();
    }
    s_state = NOVA_STATE_BOOTING;
}

nova_robot_state_t nova_sm_get(void) {
    nova_robot_state_t current = s_state;
    if (s_mutex && xSemaphoreTake(s_mutex, pdMS_TO_TICKS(50)) == pdTRUE) {
        current = s_state;
        xSemaphoreGive(s_mutex);
    }
    return current;
}

const char *nova_sm_name(nova_robot_state_t state) {
    switch (state) {
        case NOVA_STATE_BOOTING:    return "BOOTING";
        case NOVA_STATE_CONNECTING: return "CONNECTING";
        case NOVA_STATE_IDLE:       return "IDLE";
        case NOVA_STATE_LISTENING:  return "LISTENING";
        case NOVA_STATE_THINKING:   return "THINKING";
        case NOVA_STATE_SPEAKING:   return "SPEAKING";
        case NOVA_STATE_EXECUTING:  return "EXECUTING";
        case NOVA_STATE_SLEEPING:   return "SLEEPING";
        case NOVA_STATE_OFFLINE:    return "OFFLINE";
        case NOVA_STATE_ERROR:      return "ERROR";
        default:                    return "UNKNOWN";
    }
}

bool nova_sm_can_transition(nova_robot_state_t from, nova_robot_state_t to) {
    if (from == to) {
        return true;
    }
    if (to == NOVA_STATE_ERROR || to == NOVA_STATE_OFFLINE) {
        return true;
    }
    switch (from) {
        case NOVA_STATE_BOOTING:
            return to == NOVA_STATE_CONNECTING || to == NOVA_STATE_IDLE;
        case NOVA_STATE_CONNECTING:
            return to == NOVA_STATE_IDLE;
        case NOVA_STATE_IDLE:
            return to == NOVA_STATE_LISTENING || to == NOVA_STATE_SLEEPING || to == NOVA_STATE_EXECUTING;
        case NOVA_STATE_LISTENING:
            return to == NOVA_STATE_THINKING || to == NOVA_STATE_IDLE;
        case NOVA_STATE_THINKING:
            return to == NOVA_STATE_SPEAKING || to == NOVA_STATE_EXECUTING || to == NOVA_STATE_IDLE;
        case NOVA_STATE_EXECUTING:
            return to == NOVA_STATE_SPEAKING || to == NOVA_STATE_IDLE;
        case NOVA_STATE_SPEAKING:
            return to == NOVA_STATE_IDLE;
        case NOVA_STATE_SLEEPING:
            return to == NOVA_STATE_IDLE || to == NOVA_STATE_LISTENING;
        case NOVA_STATE_OFFLINE:
            return to == NOVA_STATE_CONNECTING || to == NOVA_STATE_IDLE;
        case NOVA_STATE_ERROR:
            return to == NOVA_STATE_IDLE || to == NOVA_STATE_CONNECTING;
        default:
            return false;
    }
}

bool nova_sm_transition(nova_robot_state_t next_state, const char *reason) {
    if (s_mutex == NULL) {
        nova_sm_init();
    }
    bool ok = false;
    if (xSemaphoreTake(s_mutex, pdMS_TO_TICKS(100)) == pdTRUE) {
        if (nova_sm_can_transition(s_state, next_state)) {
            ESP_LOGI(TAG, "State %s -> %s (%s)",
                     nova_sm_name(s_state), nova_sm_name(next_state), reason ? reason : "-");
            s_state = next_state;
            ok = true;
        } else {
            ESP_LOGW(TAG, "Rejected invalid transition %s -> %s",
                     nova_sm_name(s_state), nova_sm_name(next_state));
        }
        xSemaphoreGive(s_mutex);
    }
    return ok;
}
