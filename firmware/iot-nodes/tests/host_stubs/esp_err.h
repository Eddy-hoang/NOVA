#ifndef NOVA_IOT_HOST_STUB_ESP_ERR_H
#define NOVA_IOT_HOST_STUB_ESP_ERR_H

#include <stdint.h>

typedef int32_t esp_err_t;

#define ESP_OK                  0
#define ESP_FAIL                (-1)
#define ESP_ERR_NO_MEM          0x101
#define ESP_ERR_INVALID_ARG     0x102
#define ESP_ERR_INVALID_STATE   0x103
#define ESP_ERR_NOT_FOUND       0x105
#define ESP_ERR_NOT_SUPPORTED   0x106

#endif /* NOVA_IOT_HOST_STUB_ESP_ERR_H */
