idf_component_register(
    SRCS "nova_edge_vision.cpp"
    INCLUDE_DIRS "include"
    REQUIRES esp_common esp_timer log freertos esp-dl human_face_detect
)
