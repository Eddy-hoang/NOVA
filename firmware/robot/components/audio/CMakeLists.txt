idf_component_register(
    SRCS "nova_wav.c" "nova_audio_io.c"
    INCLUDE_DIRS "include"
    REQUIRES board esp_driver_i2s freertos log
)
