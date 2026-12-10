idf_component_register(
    SRCS "nova_ws_client.c"
    INCLUDE_DIRS "include"
    REQUIRES network lwip mbedtls esp-tls esp_hw_support esp_timer json freertos log
)
