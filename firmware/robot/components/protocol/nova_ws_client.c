#include "nova_ws_client.h"
#include "nova_network.h"

#include <ctype.h>
#include <errno.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/time.h>

#include "cJSON.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "esp_tls.h"
#include "esp_crt_bundle.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "lwip/netdb.h"
#include "lwip/sockets.h"
#include "mbedtls/base64.h"
#include "mbedtls/sha1.h"
#include "sdkconfig.h"

static const char *TAG = "nova_ws";

#define NOVA_WS_GUID                  "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
#define NOVA_WS_DEFAULT_PATH          "/ws/robot"
#define NOVA_WS_DEFAULT_HB_MS         15000U
#define NOVA_WS_DEFAULT_TIMEOUT_MS    5000U
#define NOVA_WS_DEFAULT_STACK_BYTES   6144U
#define NOVA_WS_DEFAULT_PRIO          4U
#define NOVA_WS_MAX_FRAME_BYTES       (16U * 1024U)
#define NOVA_WS_RX_PENDING_CAP        1024U
#define NOVA_WS_BACKOFF_MIN_MS        1000U
#define NOVA_WS_BACKOFF_MAX_MS        16000U

#define WS_OP_CONT   0x00U
#define WS_OP_TEXT   0x01U
#define WS_OP_BIN    0x02U
#define WS_OP_CLOSE  0x08U
#define WS_OP_PING   0x09U
#define WS_OP_PONG   0x0AU

typedef struct {
    bool use_tls;
    int sockfd;
    esp_tls_t *tls;
    uint8_t rx_pending[NOVA_WS_RX_PENDING_CAP];
    size_t rx_pending_off;
    size_t rx_pending_len;
} ws_transport_t;

typedef struct {
    char host[128];
    uint16_t port;
    char path[192];
    bool use_tls;
    char *device_token;
    char *ca_cert_pem;
    bool skip_tls_cert_verify;
    uint32_t heartbeat_interval_ms;
    uint32_t connect_timeout_ms;
    nova_ws_command_cb_t command_cb;
    nova_ws_rich_command_cb_t rich_command_cb;
    nova_ws_conn_cb_t conn_cb;
    nova_ws_state_provider_cb_t state_cb;
    nova_ws_network_ready_cb_t net_ready_cb;
    void *user_ctx;
} ws_runtime_cfg_t;

static SemaphoreHandle_t s_ctrl_mutex = NULL;
static SemaphoreHandle_t s_tx_mutex = NULL;
static SemaphoreHandle_t s_done_sem = NULL;
static TaskHandle_t s_task_handle = NULL;

static volatile bool s_running = false;
static volatile bool s_stop_requested = false;
static volatile bool s_connected = false;

static ws_runtime_cfg_t s_cfg;
static ws_transport_t s_transport = { .sockfd = -1 };
static portMUX_TYPE s_state_mux = portMUX_INITIALIZER_UNLOCKED;
static char s_last_state[32] = "IDLE";

static uint64_t now_ms(void) {
    return (uint64_t)(esp_timer_get_time() / 1000LL);
}

static void ensure_sync_primitives(void) {
    if (s_ctrl_mutex == NULL) {
        s_ctrl_mutex = xSemaphoreCreateMutex();
    }
    if (s_tx_mutex == NULL) {
        s_tx_mutex = xSemaphoreCreateMutex();
    }
    if (s_done_sem == NULL) {
        s_done_sem = xSemaphoreCreateBinary();
    }
}

static void free_runtime_cfg(ws_runtime_cfg_t *cfg) {
    if (!cfg) return;
    free(cfg->device_token);
    free(cfg->ca_cert_pem);
    memset(cfg, 0, sizeof(*cfg));
}

static bool is_network_ready(void) {
    if (s_cfg.net_ready_cb) {
        return s_cfg.net_ready_cb(s_cfg.user_ctx);
    }
    return nova_wifi_is_connected();
}

static const char *resolve_heartbeat_state(char *buf, size_t buf_cap) {
    if (s_cfg.state_cb) {
        const char *st = s_cfg.state_cb(s_cfg.user_ctx);
        if (st && st[0] != '\0') {
            return st;
        }
    }
    taskENTER_CRITICAL(&s_state_mux);
    strncpy(buf, s_last_state, buf_cap - 1);
    buf[buf_cap - 1] = '\0';
    taskEXIT_CRITICAL(&s_state_mux);
    return buf[0] != '\0' ? buf : "IDLE";
}

static void set_connected_state(bool connected) {
    bool changed = (s_connected != connected);
    s_connected = connected;
    if (changed && s_cfg.conn_cb) {
        s_cfg.conn_cb(connected, s_cfg.user_ctx);
    }
}

esp_err_t nova_ws_parse_url(const char *input_url,
                            char *out_host,
                            size_t host_cap,
                            uint16_t *out_port,
                            char *out_path,
                            size_t path_cap,
                            bool *out_use_tls) {
    if (!input_url || !out_host || host_cap == 0 || !out_port || !out_path || path_cap == 0 || !out_use_tls) {
        return ESP_ERR_INVALID_ARG;
    }

    bool use_tls = false;
    bool is_http_base = false;
    uint16_t default_port = 80;
    const char *p = NULL;

    if (strncasecmp(input_url, "ws://", 5) == 0) {
        p = input_url + 5;
        use_tls = false;
        default_port = 80;
    } else if (strncasecmp(input_url, "wss://", 6) == 0) {
        p = input_url + 6;
        use_tls = true;
        default_port = 443;
    } else if (strncasecmp(input_url, "http://", 7) == 0) {
        p = input_url + 7;
        use_tls = false;
        is_http_base = true;
        default_port = 80;
    } else if (strncasecmp(input_url, "https://", 8) == 0) {
        p = input_url + 8;
        use_tls = true;
        is_http_base = true;
        default_port = 443;
    } else {
        return ESP_ERR_INVALID_ARG;
    }

    const char *auth_start = p;
    while (*p != '\0' && *p != '/' && *p != '?' && *p != '#') {
        p++;
    }
    size_t auth_len = (size_t)(p - auth_start);
    if (auth_len == 0) {
        return ESP_ERR_INVALID_ARG;
    }

    const char *host_start = auth_start;
    size_t host_len = auth_len;
    uint16_t port = default_port;

    if (auth_start[0] == '[') {
        const char *rb = memchr(auth_start, ']', auth_len);
        if (!rb) {
            return ESP_ERR_INVALID_ARG;
        }
        host_start = auth_start + 1;
        host_len = (size_t)(rb - host_start);
        if (host_len == 0) {
            return ESP_ERR_INVALID_ARG;
        }
        if (rb + 1 < auth_start + auth_len) {
            if (rb[1] != ':') {
                return ESP_ERR_INVALID_ARG;
            }
            const char *port_str = rb + 2;
            size_t port_len = (size_t)((auth_start + auth_len) - port_str);
            if (port_len == 0) return ESP_ERR_INVALID_ARG;
            unsigned long parsed = 0;
            for (size_t i = 0; i < port_len; i++) {
                if (!isdigit((unsigned char)port_str[i])) return ESP_ERR_INVALID_ARG;
                parsed = parsed * 10UL + (unsigned long)(port_str[i] - '0');
                if (parsed > 65535UL) return ESP_ERR_INVALID_ARG;
            }
            if (parsed == 0) return ESP_ERR_INVALID_ARG;
            port = (uint16_t)parsed;
        }
    } else {
        const char *colon = memchr(auth_start, ':', auth_len);
        if (colon) {
            host_len = (size_t)(colon - auth_start);
            if (host_len == 0) return ESP_ERR_INVALID_ARG;
            const char *port_str = colon + 1;
            size_t port_len = (size_t)((auth_start + auth_len) - port_str);
            if (port_len == 0) return ESP_ERR_INVALID_ARG;
            unsigned long parsed = 0;
            for (size_t i = 0; i < port_len; i++) {
                if (!isdigit((unsigned char)port_str[i])) return ESP_ERR_INVALID_ARG;
                parsed = parsed * 10UL + (unsigned long)(port_str[i] - '0');
                if (parsed > 65535UL) return ESP_ERR_INVALID_ARG;
            }
            if (parsed == 0) return ESP_ERR_INVALID_ARG;
            port = (uint16_t)parsed;
        }
    }

    if (host_len + 1 > host_cap) {
        return ESP_ERR_INVALID_SIZE;
    }
    memcpy(out_host, host_start, host_len);
    out_host[host_len] = '\0';

    const char *target_path = NOVA_WS_DEFAULT_PATH;
    size_t target_path_len = strlen(NOVA_WS_DEFAULT_PATH);
    if (!is_http_base && *p == '/') {
        const char *path_end = p;
        while (*path_end != '\0' && *path_end != '#') {
            path_end++;
        }
        size_t raw_len = (size_t)(path_end - p);
        if (raw_len > 1) {
            target_path = p;
            target_path_len = raw_len;
        }
    }

    if (target_path_len + 1 > path_cap) {
        return ESP_ERR_INVALID_SIZE;
    }
    memcpy(out_path, target_path, target_path_len);
    out_path[target_path_len] = '\0';

    *out_port = port;
    *out_use_tls = use_tls;
    return ESP_OK;
}

static void transport_close(ws_transport_t *t) {
    if (!t) return;
    if (t->tls) {
        esp_tls_conn_destroy(t->tls);
        t->tls = NULL;
        t->sockfd = -1;
    } else if (t->sockfd >= 0) {
        close(t->sockfd);
        t->sockfd = -1;
    }
    t->rx_pending_off = 0;
    t->rx_pending_len = 0;
}

static esp_err_t transport_connect(ws_transport_t *t, const ws_runtime_cfg_t *cfg) {
    memset(t, 0, sizeof(*t));
    t->sockfd = -1;
    t->use_tls = cfg->use_tls;

    if (cfg->use_tls) {
        esp_tls_cfg_t tls_cfg = {
            .timeout_ms = (int)cfg->connect_timeout_ms,
        };
        if (cfg->ca_cert_pem && cfg->ca_cert_pem[0] != '\0') {
            tls_cfg.cacert_buf = (const unsigned char *)cfg->ca_cert_pem;
            tls_cfg.cacert_bytes = (unsigned int)(strlen(cfg->ca_cert_pem) + 1U);
        } else if (cfg->skip_tls_cert_verify) {
#if defined(CONFIG_ESP_TLS_INSECURE) && defined(CONFIG_ESP_TLS_SKIP_SERVER_CERT_VERIFY)
            ESP_LOGW(TAG, "Connecting wss://%s:%u without server cert verification (skip_tls_cert_verify=true)",
                     cfg->host, (unsigned)cfg->port);
#else
            ESP_LOGE(TAG, "WSS skip_tls_cert_verify requested but CONFIG_ESP_TLS_INSECURE/SKIP_SERVER_CERT_VERIFY disabled");
            return ESP_ERR_NOT_SUPPORTED;
#endif
        } else {
            tls_cfg.crt_bundle_attach = esp_crt_bundle_attach;
        }

        t->tls = esp_tls_init();
        if (!t->tls) {
            return ESP_ERR_NO_MEM;
        }
        int rc = esp_tls_conn_new_sync(cfg->host, (int)strlen(cfg->host), (int)cfg->port, &tls_cfg, t->tls);
        if (rc != 1) {
            ESP_LOGE(TAG, "TLS connect failed to %s:%u (rc=%d)", cfg->host, (unsigned)cfg->port, rc);
            transport_close(t);
            return ESP_FAIL;
        }
        if (esp_tls_get_conn_sockfd(t->tls, &t->sockfd) != ESP_OK) {
            t->sockfd = -1;
        }
        return ESP_OK;
    }

    char port_str[8];
    snprintf(port_str, sizeof(port_str), "%u", (unsigned)cfg->port);

    struct addrinfo hints = {
        .ai_family = AF_UNSPEC,
        .ai_socktype = SOCK_STREAM,
    };
    struct addrinfo *res = NULL;
    int gai = getaddrinfo(cfg->host, port_str, &hints, &res);
    if (gai != 0 || !res) {
        ESP_LOGE(TAG, "DNS lookup failed for %s:%s (err=%d)", cfg->host, port_str, gai);
        return ESP_FAIL;
    }

    int sock = -1;
    for (struct addrinfo *it = res; it != NULL; it = it->ai_next) {
        sock = socket(it->ai_family, it->ai_socktype, it->ai_protocol);
        if (sock < 0) {
            continue;
        }

        int flags = fcntl(sock, F_GETFL, 0);
        if (flags >= 0) {
            fcntl(sock, F_SETFL, flags | O_NONBLOCK);
        }

        int rc = connect(sock, it->ai_addr, it->ai_addrlen);
        if (rc < 0 && errno != EINPROGRESS) {
            close(sock);
            sock = -1;
            continue;
        }

        if (rc != 0) {
            fd_set wfds;
            FD_ZERO(&wfds);
            FD_SET(sock, &wfds);
            struct timeval tv = {
                .tv_sec = (time_t)(cfg->connect_timeout_ms / 1000U),
                .tv_usec = (suseconds_t)((cfg->connect_timeout_ms % 1000U) * 1000U),
            };
            int sel = select(sock + 1, NULL, &wfds, NULL, &tv);
            int so_err = 0;
            socklen_t so_len = sizeof(so_err);
            if (sel <= 0 || getsockopt(sock, SOL_SOCKET, SO_ERROR, &so_err, &so_len) != 0 || so_err != 0) {
                close(sock);
                sock = -1;
                continue;
            }
        }

        if (flags >= 0) {
            fcntl(sock, F_SETFL, flags & ~O_NONBLOCK);
        }
        int nodelay = 1;
        setsockopt(sock, IPPROTO_TCP, TCP_NODELAY, &nodelay, sizeof(nodelay));

        struct timeval io_tv = {
            .tv_sec = (time_t)(cfg->connect_timeout_ms / 1000U),
            .tv_usec = (suseconds_t)((cfg->connect_timeout_ms % 1000U) * 1000U),
        };
        setsockopt(sock, SOL_SOCKET, SO_SNDTIMEO, &io_tv, sizeof(io_tv));
        setsockopt(sock, SOL_SOCKET, SO_RCVTIMEO, &io_tv, sizeof(io_tv));
        break;
    }
    freeaddrinfo(res);

    if (sock < 0) {
        ESP_LOGE(TAG, "TCP connect failed to %s:%u (errno=%d)", cfg->host, (unsigned)cfg->port, errno);
        return ESP_FAIL;
    }
    t->sockfd = sock;
    return ESP_OK;
}

static esp_err_t transport_write_all(ws_transport_t *t, const uint8_t *data, size_t len) {
    size_t sent = 0;
    while (sent < len) {
        if (s_stop_requested) {
            return ESP_ERR_INVALID_STATE;
        }
        ssize_t n = 0;
        if (t->use_tls) {
            if (!t->tls) return ESP_ERR_INVALID_STATE;
            n = esp_tls_conn_write(t->tls, data + sent, len - sent);
            if (n == ESP_TLS_ERR_SSL_WANT_WRITE || n == ESP_TLS_ERR_SSL_WANT_READ) {
                vTaskDelay(pdMS_TO_TICKS(10));
                continue;
            }
            if (n <= 0) {
                return ESP_FAIL;
            }
        } else {
            if (t->sockfd < 0) return ESP_ERR_INVALID_STATE;
            n = send(t->sockfd, data + sent, len - sent, 0);
            if (n < 0 && (errno == EINTR || errno == EAGAIN || errno == EWOULDBLOCK)) {
                vTaskDelay(pdMS_TO_TICKS(10));
                continue;
            }
            if (n <= 0) {
                return ESP_FAIL;
            }
        }
        sent += (size_t)n;
    }
    return ESP_OK;
}

/**
 * Returns >0 bytes read, 0 on timeout, or -1 on EOF/error.
 */
static int transport_read_some(ws_transport_t *t, uint8_t *dst, size_t cap, uint32_t timeout_ms) {
    if (cap == 0) return 0;

    if (t->rx_pending_off < t->rx_pending_len) {
        size_t avail = t->rx_pending_len - t->rx_pending_off;
        size_t take = avail < cap ? avail : cap;
        memcpy(dst, t->rx_pending + t->rx_pending_off, take);
        t->rx_pending_off += take;
        if (t->rx_pending_off == t->rx_pending_len) {
            t->rx_pending_off = 0;
            t->rx_pending_len = 0;
        }
        return (int)take;
    }

    if (t->use_tls) {
        if (!t->tls) return -1;
        if (esp_tls_get_bytes_avail(t->tls) <= 0 && t->sockfd >= 0) {
            fd_set rfds;
            FD_ZERO(&rfds);
            FD_SET(t->sockfd, &rfds);
            struct timeval tv = {
                .tv_sec = (time_t)(timeout_ms / 1000U),
                .tv_usec = (suseconds_t)((timeout_ms % 1000U) * 1000U),
            };
            int sel = select(t->sockfd + 1, &rfds, NULL, NULL, &tv);
            if (sel == 0) return 0;
            if (sel < 0) return (errno == EINTR) ? 0 : -1;
        }
        ssize_t n = esp_tls_conn_read(t->tls, dst, cap);
        if (n == ESP_TLS_ERR_SSL_WANT_READ || n == ESP_TLS_ERR_SSL_WANT_WRITE) {
            return 0;
        }
        if (n <= 0) return -1;
        return (int)n;
    }

    if (t->sockfd < 0) return -1;
    fd_set rfds;
    FD_ZERO(&rfds);
    FD_SET(t->sockfd, &rfds);
    struct timeval tv = {
        .tv_sec = (time_t)(timeout_ms / 1000U),
        .tv_usec = (suseconds_t)((timeout_ms % 1000U) * 1000U),
    };
    int sel = select(t->sockfd + 1, &rfds, NULL, NULL, &tv);
    if (sel == 0) return 0;
    if (sel < 0) return (errno == EINTR) ? 0 : -1;

    ssize_t n = recv(t->sockfd, dst, cap, 0);
    if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR)) {
        return 0;
    }
    if (n <= 0) return -1;
    return (int)n;
}

static esp_err_t transport_read_exact(ws_transport_t *t, uint8_t *dst, size_t len, uint32_t timeout_ms) {
    size_t got = 0;
    uint64_t deadline = now_ms() + timeout_ms;
    while (got < len) {
        if (s_stop_requested) return ESP_ERR_INVALID_STATE;
        uint64_t now = now_ms();
        if (now >= deadline) return ESP_ERR_TIMEOUT;
        uint32_t rem = (uint32_t)(deadline - now);
        uint32_t slice = rem < 200U ? rem : 200U;
        int n = transport_read_some(t, dst + got, len - got, slice);
        if (n < 0) return ESP_FAIL;
        got += (size_t)n;
    }
    return ESP_OK;
}

static bool ascii_strcasestr_contains(const char *haystack, const char *needle) {
    if (!haystack || !needle) return false;
    size_t nlen = strlen(needle);
    if (nlen == 0) return true;
    for (const char *p = haystack; *p != '\0'; p++) {
        if (strncasecmp(p, needle, nlen) == 0) {
            return true;
        }
    }
    return false;
}

static bool header_value_equals(const char *headers, const char *name, const char *expected, bool case_insensitive) {
    size_t name_len = strlen(name);
    const char *line = headers;
    while (line && *line) {
        const char *eol = strstr(line, "\r\n");
        size_t line_len = eol ? (size_t)(eol - line) : strlen(line);
        if (line_len > name_len + 1 && strncasecmp(line, name, name_len) == 0 && line[name_len] == ':') {
            const char *val = line + name_len + 1;
            const char *end = line + line_len;
            while (val < end && (*val == ' ' || *val == '\t')) val++;
            while (end > val && (end[-1] == ' ' || end[-1] == '\t')) end--;
            size_t vlen = (size_t)(end - val);
            if (case_insensitive) {
                char tmp[128];
                if (vlen < sizeof(tmp)) {
                    memcpy(tmp, val, vlen);
                    tmp[vlen] = '\0';
                    if (ascii_strcasestr_contains(tmp, expected)) return true;
                }
            } else {
                if (vlen == strlen(expected) && memcmp(val, expected, vlen) == 0) {
                    return true;
                }
            }
        }
        if (!eol) break;
        line = eol + 2;
    }
    return false;
}

static esp_err_t ws_perform_handshake(ws_transport_t *t, const ws_runtime_cfg_t *cfg) {
    uint8_t nonce[16];
    esp_fill_random(nonce, sizeof(nonce));

    unsigned char sec_key[32];
    size_t sec_key_len = 0;
    if (mbedtls_base64_encode(sec_key, sizeof(sec_key), &sec_key_len, nonce, sizeof(nonce)) != 0) {
        return ESP_FAIL;
    }
    sec_key[sec_key_len] = '\0';

    char accept_input[96];
    snprintf(accept_input, sizeof(accept_input), "%s%s", (const char *)sec_key, NOVA_WS_GUID);
    uint8_t sha1_digest[20];
    if (mbedtls_sha1((const unsigned char *)accept_input, strlen(accept_input), sha1_digest) != 0) {
        return ESP_FAIL;
    }
    unsigned char expected_accept[36];
    size_t accept_len = 0;
    if (mbedtls_base64_encode(expected_accept, sizeof(expected_accept), &accept_len, sha1_digest, sizeof(sha1_digest)) != 0) {
        return ESP_FAIL;
    }
    expected_accept[accept_len] = '\0';

    char host_hdr[144];
    bool default_port = (!cfg->use_tls && cfg->port == 80) || (cfg->use_tls && cfg->port == 443);
    if (default_port) {
        snprintf(host_hdr, sizeof(host_hdr), "%s", cfg->host);
    } else {
        snprintf(host_hdr, sizeof(host_hdr), "%s:%u", cfg->host, (unsigned)cfg->port);
    }

    char req[768];
    int req_len = snprintf(
        req, sizeof(req),
        "GET %s HTTP/1.1\r\n"
        "Host: %s\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        "Sec-WebSocket-Key: %s\r\n"
        "Sec-WebSocket-Version: 13\r\n"
        "X-Device-Token: %s\r\n"
        "\r\n",
        cfg->path,
        host_hdr,
        (const char *)sec_key,
        cfg->device_token ? cfg->device_token : "");
    if (req_len <= 0 || (size_t)req_len >= sizeof(req)) {
        ESP_LOGE(TAG, "WebSocket handshake request exceeds buffer");
        return ESP_ERR_INVALID_SIZE;
    }

    esp_err_t err = transport_write_all(t, (const uint8_t *)req, (size_t)req_len);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "Failed to write WebSocket upgrade request");
        return err;
    }

    char hdr_buf[2048];
    size_t hdr_len = 0;
    const char *hdr_end = NULL;
    uint64_t deadline = now_ms() + cfg->connect_timeout_ms;

    while (hdr_len + 1 < sizeof(hdr_buf)) {
        if (s_stop_requested) return ESP_ERR_INVALID_STATE;
        uint64_t now = now_ms();
        if (now >= deadline) {
            ESP_LOGE(TAG, "WebSocket handshake timed out waiting for HTTP 101");
            return ESP_ERR_TIMEOUT;
        }
        uint32_t rem = (uint32_t)(deadline - now);
        int n = transport_read_some(t, (uint8_t *)hdr_buf + hdr_len, sizeof(hdr_buf) - 1 - hdr_len, rem < 250U ? rem : 250U);
        if (n < 0) {
            ESP_LOGE(TAG, "Connection closed during WebSocket handshake");
            return ESP_FAIL;
        }
        if (n > 0) {
            hdr_len += (size_t)n;
            hdr_buf[hdr_len] = '\0';
            hdr_end = strstr(hdr_buf, "\r\n\r\n");
            if (hdr_end) {
                break;
            }
        }
    }

    if (!hdr_end) {
        ESP_LOGE(TAG, "Malformed or oversized HTTP upgrade response");
        return ESP_FAIL;
    }

    size_t consumed = (size_t)((hdr_end + 4) - hdr_buf);
    if (hdr_len > consumed) {
        size_t extra = hdr_len - consumed;
        if (extra > sizeof(t->rx_pending)) {
            ESP_LOGE(TAG, "Overflow in handshake leftover buffer");
            return ESP_ERR_NO_MEM;
        }
        memcpy(t->rx_pending, hdr_buf + consumed, extra);
        t->rx_pending_off = 0;
        t->rx_pending_len = extra;
    }

    hdr_buf[consumed] = '\0';
    if (strncmp(hdr_buf, "HTTP/1.1 101", 12) != 0 && strncmp(hdr_buf, "HTTP/1.0 101", 12) != 0) {
        const char *eol = strstr(hdr_buf, "\r\n");
        int status_len = eol ? (int)(eol - hdr_buf) : 40;
        ESP_LOGE(TAG, "WebSocket upgrade rejected: %.*s", status_len, hdr_buf);
        return ESP_FAIL;
    }

    if (!header_value_equals(hdr_buf, "Upgrade", "websocket", true) ||
        !header_value_equals(hdr_buf, "Connection", "upgrade", true) ||
        !header_value_equals(hdr_buf, "Sec-WebSocket-Accept", (const char *)expected_accept, false)) {
        ESP_LOGE(TAG, "Invalid Sec-WebSocket-Accept or Upgrade headers in 101 response");
        return ESP_FAIL;
    }

    return ESP_OK;
}

static esp_err_t ws_send_frame_locked(ws_transport_t *t, uint8_t opcode, const uint8_t *payload, size_t len) {
    uint8_t hdr[14];
    size_t hdr_len = 0;

    hdr[0] = (uint8_t)(0x80U | (opcode & 0x0FU));
    if (len <= 125U) {
        hdr[1] = (uint8_t)(0x80U | len);
        hdr_len = 2;
    } else if (len <= 65535U) {
        hdr[1] = (uint8_t)(0x80U | 126U);
        hdr[2] = (uint8_t)((len >> 8) & 0xFFU);
        hdr[3] = (uint8_t)(len & 0xFFU);
        hdr_len = 4;
    } else {
        hdr[1] = (uint8_t)(0x80U | 127U);
        uint64_t l64 = (uint64_t)len;
        for (int i = 0; i < 8; i++) {
            hdr[2 + i] = (uint8_t)((l64 >> ((7 - i) * 8)) & 0xFFU);
        }
        hdr_len = 10;
    }

    uint8_t mask[4];
    esp_fill_random(mask, sizeof(mask));
    memcpy(hdr + hdr_len, mask, sizeof(mask));
    hdr_len += sizeof(mask);

    if (len == 0) {
        return transport_write_all(t, hdr, hdr_len);
    }

    uint8_t stack_buf[512];
    uint8_t *out = stack_buf;
    bool heap_used = false;
    size_t total = hdr_len + len;
    if (total > sizeof(stack_buf)) {
        out = malloc(total);
        if (!out) {
            return ESP_ERR_NO_MEM;
        }
        heap_used = true;
    }

    memcpy(out, hdr, hdr_len);
    for (size_t i = 0; i < len; i++) {
        out[hdr_len + i] = payload[i] ^ mask[i & 3U];
    }

    esp_err_t err = transport_write_all(t, out, total);
    if (heap_used) {
        free(out);
    }
    return err;
}

static esp_err_t ws_send_frame(uint8_t opcode, const uint8_t *payload, size_t len, bool allow_when_closing) {
    ensure_sync_primitives();
    if (xSemaphoreTake(s_tx_mutex, pdMS_TO_TICKS(2000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }
    esp_err_t err = ESP_ERR_INVALID_STATE;
    if ((s_connected || allow_when_closing) && (s_transport.sockfd >= 0 || s_transport.tls != NULL)) {
        err = ws_send_frame_locked(&s_transport, opcode, payload, len);
    }
    xSemaphoreGive(s_tx_mutex);
    return err;
}

static void ws_handle_text_message(const char *json_str, size_t len) {
    cJSON *root = cJSON_ParseWithLength(json_str, len);
    if (!root || !cJSON_IsObject(root)) {
        ESP_LOGW(TAG, "Ignoring non-JSON or non-object WS text message (%u bytes)", (unsigned)len);
        cJSON_Delete(root);
        return;
    }

    const cJSON *cmd_id_item = cJSON_GetObjectItemCaseSensitive(root, "commandId");
    const cJSON *action_item = cJSON_GetObjectItemCaseSensitive(root, "action");
    if (!cJSON_IsString(cmd_id_item) || cmd_id_item->valuestring[0] == '\0') {
        ESP_LOGD(TAG, "Ignoring WS message without commandId");
        cJSON_Delete(root);
        return;
    }

    char command_id[65];
    strncpy(command_id, cmd_id_item->valuestring, sizeof(command_id) - 1);
    command_id[sizeof(command_id) - 1] = '\0';

    if (!cJSON_IsString(action_item) || action_item->valuestring[0] == '\0') {
        ESP_LOGW(TAG, "Command %s missing action -> REJECTED", command_id);
        nova_ws_send_ack(command_id, "REJECTED");
        cJSON_Delete(root);
        return;
    }

    char action[32];
    strncpy(action, action_item->valuestring, sizeof(action) - 1);
    action[sizeof(action) - 1] = '\0';

    const char *param_key = NULL;
    if (strcmp(action, "SET_VOLUME") == 0) {
        param_key = "volume";
    } else if (strcmp(action, "SET_BRIGHTNESS") == 0) {
        param_key = "brightness";
    } else if (s_cfg.rich_command_cb &&
               (strcmp(action, "SHOW_POMODORO") == 0 || strcmp(action, "NOTIFY") == 0)) {
        const cJSON *params = cJSON_GetObjectItemCaseSensitive(root, "parameters");
        char *params_str = cJSON_IsObject(params) ? cJSON_PrintUnformatted(params) : NULL;
        const char *payload = params_str ? params_str : "{}";
        bool ok = s_cfg.rich_command_cb(command_id, action, payload, s_cfg.user_ctx);
        if (params_str) {
            cJSON_free(params_str);
        }
        cJSON_Delete(root);
        const char *ack_status = ok ? "SUCCESS" : "FAILED";
        esp_err_t ack_err = nova_ws_send_ack(command_id, ack_status);
        ESP_LOGI(TAG, "Rich command %s action=%s -> ACK %s (send=%s)",
                 command_id, action, ack_status, esp_err_to_name(ack_err));
        return;
    } else {
        ESP_LOGW(TAG, "Unsupported command action '%s' (commandId=%s) -> REJECTED", action, command_id);
        nova_ws_send_ack(command_id, "REJECTED");
        cJSON_Delete(root);
        return;
    }

    const cJSON *params = cJSON_GetObjectItemCaseSensitive(root, "parameters");
    if (!cJSON_IsObject(params)) {
        ESP_LOGW(TAG, "Command %s (%s) missing parameters object -> REJECTED", command_id, action);
        nova_ws_send_ack(command_id, "REJECTED");
        cJSON_Delete(root);
        return;
    }

    const cJSON *val_item = cJSON_GetObjectItemCaseSensitive(params, param_key);
    if (!val_item) {
        val_item = cJSON_GetObjectItemCaseSensitive(params, "value");
    }
    if (!cJSON_IsNumber(val_item) || !isfinite(val_item->valuedouble) ||
        floor(val_item->valuedouble) != val_item->valuedouble ||
        val_item->valuedouble < 0.0 || val_item->valuedouble > 100.0) {
        ESP_LOGW(TAG, "Command %s (%s) invalid/out-of-range value -> REJECTED", command_id, action);
        nova_ws_send_ack(command_id, "REJECTED");
        cJSON_Delete(root);
        return;
    }

    int value = (int)val_item->valuedouble;
    cJSON_Delete(root);

    bool ok = false;
    if (s_cfg.command_cb) {
        ok = s_cfg.command_cb(command_id, action, value, s_cfg.user_ctx);
    } else {
        ESP_LOGW(TAG, "No command_cb registered for %s(%d)", action, value);
    }

    const char *ack_status = ok ? "SUCCESS" : "FAILED";
    esp_err_t ack_err = nova_ws_send_ack(command_id, ack_status);
    ESP_LOGI(TAG, "Command %s action=%s value=%d -> ACK %s (send=%s)",
             command_id, action, value, ack_status, esp_err_to_name(ack_err));
}

/**
 * Returns 0 on idle/frame processed, -1 when connection closed or protocol error.
 */
static int ws_recv_step(ws_transport_t *t,
                        uint8_t *rx_msg_buf,
                        size_t rx_msg_cap,
                        size_t *rx_msg_len,
                        bool *rx_msg_active,
                        bool *rx_msg_is_text) {
    uint8_t hdr0 = 0;
    int first = transport_read_some(t, &hdr0, 1, 200);
    if (first == 0) return 0;
    if (first < 0) return -1;

    uint8_t hdr1 = 0;
    if (transport_read_exact(t, &hdr1, 1, 5000) != ESP_OK) return -1;

    bool fin = (hdr0 & 0x80U) != 0;
    uint8_t rsv = (uint8_t)(hdr0 & 0x70U);
    uint8_t opcode = (uint8_t)(hdr0 & 0x0FU);
    bool masked = (hdr1 & 0x80U) != 0;
    uint64_t payload_len = (uint64_t)(hdr1 & 0x7FU);

    if (rsv != 0) {
        ESP_LOGE(TAG, "Unsupported WebSocket RSV bits (0x%02x)", rsv);
        return -1;
    }

    if (payload_len == 126U) {
        uint8_t ext[2];
        if (transport_read_exact(t, ext, sizeof(ext), 5000) != ESP_OK) return -1;
        payload_len = ((uint64_t)ext[0] << 8) | (uint64_t)ext[1];
    } else if (payload_len == 127U) {
        uint8_t ext[8];
        if (transport_read_exact(t, ext, sizeof(ext), 5000) != ESP_OK) return -1;
        if ((ext[0] & 0x80U) != 0) return -1;
        payload_len = 0;
        for (int i = 0; i < 8; i++) {
            payload_len = (payload_len << 8) | (uint64_t)ext[i];
        }
    }

    uint8_t mask[4] = {0};
    if (masked) {
        if (transport_read_exact(t, mask, sizeof(mask), 5000) != ESP_OK) return -1;
    }

    if (opcode >= 0x08U) {
        if (!fin || payload_len > 125U) {
            ESP_LOGE(TAG, "Invalid control frame (opcode=0x%02x fin=%d len=%llu)",
                     opcode, fin ? 1 : 0, (unsigned long long)payload_len);
            return -1;
        }
        uint8_t ctrl[128];
        if (payload_len > 0) {
            if (transport_read_exact(t, ctrl, (size_t)payload_len, 5000) != ESP_OK) return -1;
            if (masked) {
                for (size_t i = 0; i < (size_t)payload_len; i++) ctrl[i] ^= mask[i & 3U];
            }
        }
        if (opcode == WS_OP_CLOSE) {
            uint16_t code = 1000;
            char reason[128] = {0};
            if (payload_len >= 2U) {
                code = (uint16_t)(((uint16_t)ctrl[0] << 8) | ctrl[1]);
                size_t rlen = (size_t)payload_len - 2U;
                if (rlen >= sizeof(reason)) rlen = sizeof(reason) - 1U;
                memcpy(reason, ctrl + 2, rlen);
                reason[rlen] = '\0';
            }
            ESP_LOGW(TAG, "Server sent CLOSE frame (code=%u, reason=%s)", (unsigned)code, reason[0] ? reason : "-");
            uint8_t ack_close[2] = { (uint8_t)(code >> 8), (uint8_t)(code & 0xFFU) };
            ws_send_frame(WS_OP_CLOSE, ack_close, payload_len >= 2U ? 2U : 0U, true);
            return -1;
        } else if (opcode == WS_OP_PING) {
            ws_send_frame(WS_OP_PONG, ctrl, (size_t)payload_len, false);
        }
        return 0;
    }

    if (payload_len > NOVA_WS_MAX_FRAME_BYTES) {
        ESP_LOGE(TAG, "Frame payload too large (%llu bytes)", (unsigned long long)payload_len);
        return -1;
    }

    if (opcode == WS_OP_TEXT || opcode == WS_OP_BIN) {
        if (*rx_msg_active) {
            ESP_LOGE(TAG, "Unexpected new data frame before previous fragmented message finished");
            return -1;
        }
        *rx_msg_active = true;
        *rx_msg_is_text = (opcode == WS_OP_TEXT);
        *rx_msg_len = 0;
    } else if (opcode == WS_OP_CONT) {
        if (!*rx_msg_active) {
            ESP_LOGE(TAG, "Unexpected CONTINUATION frame");
            return -1;
        }
    } else {
        ESP_LOGE(TAG, "Unsupported WebSocket opcode 0x%02x", opcode);
        return -1;
    }

    if (*rx_msg_len + (size_t)payload_len >= rx_msg_cap) {
        ESP_LOGE(TAG, "Reassembled WebSocket message exceeds %u bytes", (unsigned)rx_msg_cap);
        return -1;
    }

    if (payload_len > 0) {
        uint8_t *dst = rx_msg_buf + *rx_msg_len;
        if (transport_read_exact(t, dst, (size_t)payload_len, 5000) != ESP_OK) return -1;
        if (masked) {
            for (size_t i = 0; i < (size_t)payload_len; i++) dst[i] ^= mask[i & 3U];
        }
        *rx_msg_len += (size_t)payload_len;
    }

    if (fin) {
        *rx_msg_active = false;
        if (*rx_msg_is_text) {
            rx_msg_buf[*rx_msg_len] = '\0';
            ws_handle_text_message((const char *)rx_msg_buf, *rx_msg_len);
        }
        *rx_msg_len = 0;
    }
    return 0;
}

static void sleep_interruptible_ms(uint32_t total_ms, bool abort_on_net_loss) {
    uint32_t elapsed = 0;
    while (elapsed < total_ms && !s_stop_requested) {
        if (abort_on_net_loss && !is_network_ready()) {
            break;
        }
        uint32_t step = (total_ms - elapsed) < 200U ? (total_ms - elapsed) : 200U;
        vTaskDelay(pdMS_TO_TICKS(step));
        elapsed += step;
    }
}

static void ws_client_task(void *arg) {
    (void)arg;
    const size_t rx_cap = NOVA_WS_MAX_FRAME_BYTES + 1U;
    uint8_t *rx_buf = heap_caps_malloc(rx_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!rx_buf) {
        rx_buf = malloc(rx_cap);
    }
    if (!rx_buf) {
        ESP_LOGE(TAG, "Failed to allocate WebSocket RX buffer (%u bytes)", (unsigned)rx_cap);
        s_running = false;
        s_task_handle = NULL;
        xSemaphoreGive(s_done_sem);
        vTaskDelete(NULL);
        return;
    }

    uint32_t backoff_ms = NOVA_WS_BACKOFF_MIN_MS;
    ESP_LOGI(TAG, "WebSocket client task started (%s://%s:%u%s)",
             s_cfg.use_tls ? "wss" : "ws", s_cfg.host, (unsigned)s_cfg.port, s_cfg.path);

    while (!s_stop_requested) {
        if (!is_network_ready()) {
            set_connected_state(false);
            backoff_ms = NOVA_WS_BACKOFF_MIN_MS;
            sleep_interruptible_ms(500, false);
            continue;
        }

        if (transport_connect(&s_transport, &s_cfg) != ESP_OK ||
            ws_perform_handshake(&s_transport, &s_cfg) != ESP_OK) {
            transport_close(&s_transport);
            set_connected_state(false);
            if (!s_stop_requested && is_network_ready()) {
                ESP_LOGW(TAG, "WebSocket reconnect in %u ms", (unsigned)backoff_ms);
                sleep_interruptible_ms(backoff_ms, true);
                backoff_ms = (backoff_ms < NOVA_WS_BACKOFF_MAX_MS)
                                 ? (backoff_ms * 2U > NOVA_WS_BACKOFF_MAX_MS ? NOVA_WS_BACKOFF_MAX_MS : backoff_ms * 2U)
                                 : NOVA_WS_BACKOFF_MAX_MS;
            }
            continue;
        }

        backoff_ms = NOVA_WS_BACKOFF_MIN_MS;
        set_connected_state(true);
        ESP_LOGI(TAG, "WebSocket connected to %s:%u%s", s_cfg.host, (unsigned)s_cfg.port, s_cfg.path);

        /* Push immediate heartbeat on connect so backend updates lastSeenAt and state immediately. */
        char hb_state_buf[32];
        nova_ws_send_heartbeat(resolve_heartbeat_state(hb_state_buf, sizeof(hb_state_buf)));
        uint64_t last_hb_ms = now_ms();

        size_t rx_msg_len = 0;
        bool rx_msg_active = false;
        bool rx_msg_is_text = false;

        while (!s_stop_requested) {
            if (!is_network_ready()) {
                ESP_LOGW(TAG, "Wi-Fi lost; closing WebSocket session");
                break;
            }

            uint64_t now = now_ms();
            if (now - last_hb_ms >= s_cfg.heartbeat_interval_ms) {
                if (nova_ws_send_heartbeat(resolve_heartbeat_state(hb_state_buf, sizeof(hb_state_buf))) != ESP_OK) {
                    ESP_LOGW(TAG, "Heartbeat send failed; reconnecting");
                    break;
                }
                last_hb_ms = now;
            }

            if (ws_recv_step(&s_transport, rx_buf, rx_cap, &rx_msg_len, &rx_msg_active, &rx_msg_is_text) < 0) {
                break;
            }
        }

        if (s_stop_requested && s_connected) {
            uint8_t close_code[2] = { 0x03, 0xE8 }; /* 1000 Normal Closure */
            ws_send_frame(WS_OP_CLOSE, close_code, sizeof(close_code), true);
        }

        if (xSemaphoreTake(s_tx_mutex, pdMS_TO_TICKS(1000)) == pdTRUE) {
            set_connected_state(false);
            transport_close(&s_transport);
            xSemaphoreGive(s_tx_mutex);
        } else {
            set_connected_state(false);
            transport_close(&s_transport);
        }

        if (!s_stop_requested && is_network_ready()) {
            ESP_LOGW(TAG, "WebSocket disconnected; retrying in %u ms", (unsigned)backoff_ms);
            sleep_interruptible_ms(backoff_ms, true);
            backoff_ms = (backoff_ms < NOVA_WS_BACKOFF_MAX_MS)
                             ? (backoff_ms * 2U > NOVA_WS_BACKOFF_MAX_MS ? NOVA_WS_BACKOFF_MAX_MS : backoff_ms * 2U)
                             : NOVA_WS_BACKOFF_MAX_MS;
        }
    }

    free(rx_buf);
    s_running = false;
    s_task_handle = NULL;
    xSemaphoreGive(s_done_sem);
    vTaskDelete(NULL);
}

esp_err_t nova_ws_client_start(const nova_ws_client_config_t *config) {
    if (!config || !config->url || config->url[0] == '\0' ||
        !config->device_token || config->device_token[0] == '\0') {
        return ESP_ERR_INVALID_ARG;
    }

    ensure_sync_primitives();
    if (s_running) {
        nova_ws_client_stop();
    }

    if (xSemaphoreTake(s_ctrl_mutex, pdMS_TO_TICKS(2000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }

    free_runtime_cfg(&s_cfg);
    esp_err_t err = nova_ws_parse_url(
        config->url,
        s_cfg.host, sizeof(s_cfg.host),
        &s_cfg.port,
        s_cfg.path, sizeof(s_cfg.path),
        &s_cfg.use_tls);
    if (err != ESP_OK) {
        xSemaphoreGive(s_ctrl_mutex);
        return err;
    }

    s_cfg.device_token = strdup(config->device_token);
    if (!s_cfg.device_token) {
        free_runtime_cfg(&s_cfg);
        xSemaphoreGive(s_ctrl_mutex);
        return ESP_ERR_NO_MEM;
    }
    if (config->ca_cert_pem && config->ca_cert_pem[0] != '\0') {
        s_cfg.ca_cert_pem = strdup(config->ca_cert_pem);
        if (!s_cfg.ca_cert_pem) {
            free_runtime_cfg(&s_cfg);
            xSemaphoreGive(s_ctrl_mutex);
            return ESP_ERR_NO_MEM;
        }
    }

    s_cfg.skip_tls_cert_verify = config->skip_tls_cert_verify;
    s_cfg.heartbeat_interval_ms = config->heartbeat_interval_ms > 0 ? config->heartbeat_interval_ms : NOVA_WS_DEFAULT_HB_MS;
    s_cfg.connect_timeout_ms = config->connect_timeout_ms > 0 ? config->connect_timeout_ms : NOVA_WS_DEFAULT_TIMEOUT_MS;
    s_cfg.command_cb = config->command_cb;
    s_cfg.rich_command_cb = config->rich_command_cb;
    s_cfg.conn_cb = config->conn_cb;
    s_cfg.state_cb = config->state_cb;
    s_cfg.net_ready_cb = config->net_ready_cb;
    s_cfg.user_ctx = config->user_ctx;

    /* Drain any leftover completion semaphore token before spawning task. */
    xSemaphoreTake(s_done_sem, 0);
    s_stop_requested = false;
    s_running = true;

    uint32_t stack = config->task_stack_size > 0 ? config->task_stack_size : NOVA_WS_DEFAULT_STACK_BYTES;
    UBaseType_t prio = config->task_priority > 0 ? config->task_priority : NOVA_WS_DEFAULT_PRIO;

    BaseType_t ok = xTaskCreate(ws_client_task, "nova_ws", stack, NULL, prio, &s_task_handle);
    if (ok != pdPASS) {
        s_running = false;
        s_task_handle = NULL;
        free_runtime_cfg(&s_cfg);
        xSemaphoreGive(s_ctrl_mutex);
        return ESP_ERR_NO_MEM;
    }

    xSemaphoreGive(s_ctrl_mutex);
    return ESP_OK;
}

esp_err_t nova_ws_client_stop(void) {
    ensure_sync_primitives();
    if (xSemaphoreTake(s_ctrl_mutex, pdMS_TO_TICKS(2000)) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }
    if (!s_running && s_task_handle == NULL) {
        free_runtime_cfg(&s_cfg);
        xSemaphoreGive(s_ctrl_mutex);
        return ESP_OK;
    }

    s_stop_requested = true;
    uint32_t wait_ms = s_cfg.connect_timeout_ms + 3000U;
    BaseType_t stopped = xSemaphoreTake(s_done_sem, pdMS_TO_TICKS(wait_ms));
    set_connected_state(false);
    if (stopped == pdTRUE) {
        transport_close(&s_transport);
        free_runtime_cfg(&s_cfg);
        xSemaphoreGive(s_ctrl_mutex);
        return ESP_OK;
    }

    ESP_LOGW(TAG, "Timed out waiting for WebSocket task exit");
    xSemaphoreGive(s_ctrl_mutex);
    return ESP_ERR_TIMEOUT;
}

bool nova_ws_is_connected(void) {
    return s_connected;
}

esp_err_t nova_ws_send_text(const char *text) {
    if (!text) return ESP_ERR_INVALID_ARG;
    if (!nova_ws_is_connected()) return ESP_ERR_INVALID_STATE;
    return ws_send_frame(WS_OP_TEXT, (const uint8_t *)text, strlen(text), false);
}

esp_err_t nova_ws_send_heartbeat(const char *state) {
    const char *effective = (state && state[0] != '\0') ? state : "IDLE";
    taskENTER_CRITICAL(&s_state_mux);
    strncpy(s_last_state, effective, sizeof(s_last_state) - 1);
    s_last_state[sizeof(s_last_state) - 1] = '\0';
    taskEXIT_CRITICAL(&s_state_mux);

    if (!nova_ws_is_connected()) {
        return ESP_ERR_INVALID_STATE;
    }

    cJSON *obj = cJSON_CreateObject();
    if (!obj) return ESP_ERR_NO_MEM;
    cJSON_AddStringToObject(obj, "type", "HEARTBEAT");
    cJSON_AddStringToObject(obj, "state", effective);
    char *json = cJSON_PrintUnformatted(obj);
    cJSON_Delete(obj);
    if (!json) return ESP_ERR_NO_MEM;

    esp_err_t err = nova_ws_send_text(json);
    free(json);
    return err;
}

esp_err_t nova_ws_send_ack(const char *command_id, const char *status) {
    if (!command_id || command_id[0] == '\0' || !status || status[0] == '\0') {
        return ESP_ERR_INVALID_ARG;
    }
    if (!nova_ws_is_connected()) {
        return ESP_ERR_INVALID_STATE;
    }

    cJSON *obj = cJSON_CreateObject();
    if (!obj) return ESP_ERR_NO_MEM;
    cJSON_AddStringToObject(obj, "commandId", command_id);
    cJSON_AddStringToObject(obj, "status", status);
    char *json = cJSON_PrintUnformatted(obj);
    cJSON_Delete(obj);
    if (!json) return ESP_ERR_NO_MEM;

    esp_err_t err = nova_ws_send_text(json);
    free(json);
    return err;
}
