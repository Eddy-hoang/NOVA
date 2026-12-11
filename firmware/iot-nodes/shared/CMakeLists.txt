idf_component_register(
    SRCS "nova_iot_mqtt.c"
    INCLUDE_DIRS "."
    REQUIRES mqtt nvs_flash esp_timer log
)
