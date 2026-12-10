idf_component_register(
    SRCS "nova_emotion.c"
    INCLUDE_DIRS "include"
    REQUIRES state_machine esp_common log freertos
)
