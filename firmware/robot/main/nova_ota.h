#pragma once

#include <stdbool.h>
#include "esp_err.h"

esp_err_t nova_ota_install(const char *url, const char *size, const char *digest);
void nova_ota_check_boot(bool healthy);
