idf_component_register(
    SRCS "app_main.c" "nova_ota.c"
    INCLUDE_DIRS "."
    REQUIRES board state_machine audio config display network protocol emotion camera edge_vision input esp_driver_uart esp_wifi freertos log app_update esp_http_client esp_timer mbedtls
)
