idf_component_register(
    SRCS "nova_display.c"
    INCLUDE_DIRS "include"
    REQUIRES board state_machine emotion esp_driver_ledc esp_driver_spi esp_lcd log
)
