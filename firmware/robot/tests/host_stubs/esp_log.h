#pragma once

#ifdef __cplusplus
extern "C" {
#endif

static inline void nova_host_log_noop(const char *tag, const char *fmt, ...) {
    (void)tag;
    (void)fmt;
}

#define ESP_LOGE(tag, fmt, ...) do { if (0) nova_host_log_noop((tag), (fmt), ##__VA_ARGS__); } while (0)
#define ESP_LOGW(tag, fmt, ...) do { if (0) nova_host_log_noop((tag), (fmt), ##__VA_ARGS__); } while (0)
#define ESP_LOGI(tag, fmt, ...) do { if (0) nova_host_log_noop((tag), (fmt), ##__VA_ARGS__); } while (0)
#define ESP_LOGD(tag, fmt, ...) do { if (0) nova_host_log_noop((tag), (fmt), ##__VA_ARGS__); } while (0)
#define ESP_LOGV(tag, fmt, ...) do { if (0) nova_host_log_noop((tag), (fmt), ##__VA_ARGS__); } while (0)

#ifdef __cplusplus
}
#endif
