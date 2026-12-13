idf_component_register(
    SRCS "app_main.c"
    INCLUDE_DIRS "."
    REQUIRES shared nvs_flash log
)
