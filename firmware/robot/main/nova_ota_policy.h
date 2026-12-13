#pragma once

#include <stdbool.h>
#include <stdint.h>

typedef enum {
    NOVA_OTA_WAIT,
    NOVA_OTA_ACCEPT,
    NOVA_OTA_ROLLBACK
} nova_ota_decision_t;

static inline nova_ota_decision_t nova_ota_decide(bool pending, bool healthy, int64_t uptime_us) {
    if (!pending) return NOVA_OTA_WAIT;
    if (healthy) return NOVA_OTA_ACCEPT;
    return uptime_us >= 90000000LL ? NOVA_OTA_ROLLBACK : NOVA_OTA_WAIT;
}
