idf_component_register(
    SRCS "nova_network.c"
    INCLUDE_DIRS "include"
    REQUIRES config esp_wifi esp_event esp_netif esp_http_client json mbedtls freertos log
)
