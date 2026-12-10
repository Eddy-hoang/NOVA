idf_component_register(
    SRCS "nova_camera.c"
    INCLUDE_DIRS "include"
    REQUIRES board emotion esp_common esp_driver_cam esp_driver_i2c esp_driver_gpio log freertos
)
