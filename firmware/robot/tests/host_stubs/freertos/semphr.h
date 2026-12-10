#pragma once

#include "freertos/FreeRTOS.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef void *SemaphoreHandle_t;

static inline SemaphoreHandle_t xSemaphoreCreateMutex(void) {
    static int s_host_stub_mutex_token = 1;
    return (SemaphoreHandle_t)&s_host_stub_mutex_token;
}

static inline BaseType_t xSemaphoreTake(SemaphoreHandle_t xSemaphore, TickType_t xTicksToWait) {
    (void)xTicksToWait;
    return xSemaphore != NULL ? pdTRUE : pdFALSE;
}

static inline BaseType_t xSemaphoreGive(SemaphoreHandle_t xSemaphore) {
    return xSemaphore != NULL ? pdTRUE : pdFALSE;
}

#ifdef __cplusplus
}
#endif
