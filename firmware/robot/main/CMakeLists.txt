idf_component_register(
    SRCS "app_main.c"
    INCLUDE_DIRS "."
    REQUIRES board state_machine audio config display network protocol emotion camera input esp_driver_uart esp_wifi freertos log
)
