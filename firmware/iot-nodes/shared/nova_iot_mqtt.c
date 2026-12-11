/**
 * @file nova_iot_mqtt.c
 * @brief Implementation of shared MQTT client & protocol helper for NOVA AIoT nodes.
 */

#include "nova_iot_mqtt.h"

#include <ctype.h>
#include <errno.h>
#include <inttypes.h>
#include <limits.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#ifndef NOVA_IOT_HOST_TEST
#include "esp_log.h"
#include "nvs.h"
#include "nvs_flash.h"
static const char *TAG = "nova_iot_mqtt";
#endif

#define NOVA_IOT_FALLBACK_UUID "00000000-0000-4000-8000-000000000000"

/* -------------------------------------------------------------------------- */
/* Internal helpers: UUID, ISO-8601 UTC calendar math, JSON parsing & escape  */
/* -------------------------------------------------------------------------- */

const char *nova_iot_ack_status_str(nova_iot_ack_status_t status) {
    switch (status) {
        case NOVA_IOT_ACK_SUCCESS:
            return "SUCCESS";
        case NOVA_IOT_ACK_REJECTED:
            return "REJECTED";
        case NOVA_IOT_ACK_ERROR:
            return "ERROR";
        default:
            return "ERROR";
    }
}

bool nova_iot_is_valid_uuid(const char *uuid) {
    if (uuid == NULL || strlen(uuid) != NOVA_IOT_UUID_LEN) {
        return false;
    }
    for (size_t i = 0; i < NOVA_IOT_UUID_LEN; ++i) {
        if (i == 8 || i == 13 || i == 18 || i == 23) {
            if (uuid[i] != '-') {
                return false;
            }
        } else {
            if (!isxdigit((unsigned char)uuid[i])) {
                return false;
            }
        }
    }
    return true;
}

static int parse_fixed_digits(const char *s, size_t count, int *out_val) {
    int val = 0;
    for (size_t i = 0; i < count; ++i) {
        if (!isdigit((unsigned char)s[i])) {
            return 0;
        }
        val = val * 10 + (s[i] - '0');
    }
    *out_val = val;
    return 1;
}

static bool is_leap_year(int year) {
    return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
}

static int days_in_month(int year, int month) {
    static const int kDays[12] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
    if (month < 1 || month > 12) {
        return 0;
    }
    if (month == 2 && is_leap_year(year)) {
        return 29;
    }
    return kDays[month - 1];
}

/* Howard Hinnant's civil-from/to-days algorithm (UTC, zero timezone dependence). */
static int64_t days_from_civil(int y, unsigned m, unsigned d) {
    y -= (m <= 2) ? 1 : 0;
    const int era = (y >= 0 ? y : y - 399) / 400;
    const unsigned yoe = (unsigned)(y - era * 400);
    const unsigned doy = (153u * (m + (m > 2 ? (unsigned)-3 : 9u)) + 2u) / 5u + d - 1u;
    const unsigned doe = yoe * 365u + yoe / 4u - yoe / 100u + doy;
    return (int64_t)era * 146097 + (int64_t)doe - 719468;
}

static void civil_from_days(int64_t z, int *out_y, int *out_m, int *out_d) {
    z += 719468;
    const int64_t era = (z >= 0 ? z : z - 146096) / 146097;
    const uint64_t doe = (uint64_t)(z - era * 146097);
    const uint64_t yoe = (doe - doe / 1460u + doe / 36524u - doe / 146096u) / 365u;
    int64_t y = (int64_t)yoe + era * 400;
    const uint64_t doy = doe - (365u * yoe + yoe / 4u - yoe / 100u);
    const uint64_t mp = (5u * doy + 2u) / 153u;
    const uint64_t d = doy - (153u * mp + 2u) / 5u + 1u;
    const uint64_t m = mp + (mp < 10u ? 3u : (uint64_t)-9);
    y += (m <= 2u) ? 1 : 0;
    *out_y = (int)y;
    *out_m = (int)m;
    *out_d = (int)d;
}

bool nova_iot_parse_iso8601_utc(const char *iso, int64_t *out_epoch_sec) {
    if (iso == NULL || out_epoch_sec == NULL) {
        return false;
    }
    size_t len = strlen(iso);
    if (len < 20) {
        return false;
    }
    if (iso[4] != '-' || iso[7] != '-' || (iso[10] != 'T' && iso[10] != 't') ||
        iso[13] != ':' || iso[16] != ':') {
        return false;
    }

    int year = 0, month = 0, day = 0, hour = 0, minute = 0, second = 0;
    if (!parse_fixed_digits(iso + 0, 4, &year) ||
        !parse_fixed_digits(iso + 5, 2, &month) ||
        !parse_fixed_digits(iso + 8, 2, &day) ||
        !parse_fixed_digits(iso + 11, 2, &hour) ||
        !parse_fixed_digits(iso + 14, 2, &minute) ||
        !parse_fixed_digits(iso + 17, 2, &second)) {
        return false;
    }

    if (month < 1 || month > 12 || day < 1 || day > days_in_month(year, month) ||
        hour < 0 || hour > 23 || minute < 0 || minute > 59 || second < 0 || second > 59) {
        return false;
    }

    const char *p = iso + 19;
    /* Optional fractional seconds (.123, .123456, etc.) */
    if (*p == '.') {
        ++p;
        if (!isdigit((unsigned char)*p)) {
            return false;
        }
        while (isdigit((unsigned char)*p)) {
            ++p;
        }
    }

    int tz_offset_sec = 0;
    if (*p == 'Z' || *p == 'z') {
        ++p;
    } else if (*p == '+' || *p == '-') {
        int sign = (*p == '+') ? 1 : -1;
        ++p;
        int tz_h = 0, tz_m = 0;
        if (strlen(p) != 5 || p[2] != ':' ||
            !parse_fixed_digits(p, 2, &tz_h) ||
            !parse_fixed_digits(p + 3, 2, &tz_m) ||
            tz_h > 23 || tz_m > 59) {
            return false;
        }
        tz_offset_sec = sign * (tz_h * 3600 + tz_m * 60);
        p += 5;
    } else {
        /* Explicit timezone designator is required by RFC 3339 / ISO-8601 date-time */
        return false;
    }

    if (*p != '\0') {
        return false;
    }

    int64_t days = days_from_civil(year, (unsigned)month, (unsigned)day);
    int64_t epoch = days * 86400 + (int64_t)hour * 3600 + (int64_t)minute * 60 + second - tz_offset_sec;
    *out_epoch_sec = epoch;
    return true;
}

bool nova_iot_format_iso8601_utc(int64_t epoch_sec, char *buf, size_t buf_len) {
    if (buf == NULL || buf_len < 21) {
        return false;
    }
    int64_t days = epoch_sec / 86400;
    int64_t rem = epoch_sec % 86400;
    if (rem < 0) {
        rem += 86400;
        days -= 1;
    }
    int year = 0, month = 0, day = 0;
    civil_from_days(days, &year, &month, &day);
    int hour = (int)(rem / 3600);
    int minute = (int)((rem % 3600) / 60);
    int second = (int)(rem % 60);

    int written = snprintf(buf, buf_len, "%04d-%02d-%02dT%02d:%02d:%02dZ",
                           year, month, day, hour, minute, second);
    return written > 0 && (size_t)written < buf_len;
}

/* Append escaped JSON string (including surrounding quotes) to dst buffer. */
static bool json_append_str(char *dst, size_t dst_size, size_t *pos, const char *s) {
    if (*pos + 2 >= dst_size) {
        return false;
    }
    dst[(*pos)++] = '"';
    for (const unsigned char *p = (const unsigned char *)s; *p != '\0'; ++p) {
        if (*p == '"' || *p == '\\') {
            if (*pos + 2 >= dst_size) {
                return false;
            }
            dst[(*pos)++] = '\\';
            dst[(*pos)++] = (char)*p;
        } else if (*p == '\n') {
            if (*pos + 2 >= dst_size) {
                return false;
            }
            dst[(*pos)++] = '\\';
            dst[(*pos)++] = 'n';
        } else if (*p == '\r') {
            if (*pos + 2 >= dst_size) {
                return false;
            }
            dst[(*pos)++] = '\\';
            dst[(*pos)++] = 'r';
        } else if (*p == '\t') {
            if (*pos + 2 >= dst_size) {
                return false;
            }
            dst[(*pos)++] = '\\';
            dst[(*pos)++] = 't';
        } else if (*p < 0x20) {
            int n = snprintf(dst + *pos, dst_size - *pos, "\\u%04x", (unsigned)*p);
            if (n < 0 || *pos + (size_t)n >= dst_size) {
                return false;
            }
            *pos += (size_t)n;
        } else {
            if (*pos + 1 >= dst_size) {
                return false;
            }
            dst[(*pos)++] = (char)*p;
        }
    }
    if (*pos + 2 > dst_size) {
        return false;
    }
    dst[(*pos)++] = '"';
    dst[*pos] = '\0';
    return true;
}

static bool json_append_raw(char *dst, size_t dst_size, size_t *pos, const char *raw) {
    size_t len = strlen(raw);
    if (*pos + len >= dst_size) {
        return false;
    }
    memcpy(dst + *pos, raw, len);
    *pos += len;
    dst[*pos] = '\0';
    return true;
}

/* Minimal strict top-level JSON object walker (zero dynamic allocations). */
static const char *skip_ws(const char *p, const char *end) {
    while (p < end && (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n')) {
        ++p;
    }
    return p;
}

static bool parse_json_string_token(const char **cursor, const char *end, char *out, size_t out_size) {
    const char *p = *cursor;
    if (p >= end || *p != '"') {
        return false;
    }
    ++p;
    size_t out_pos = 0;
    while (p < end && *p != '"') {
        char c = *p++;
        if (c == '\\') {
            if (p >= end) {
                return false;
            }
            char esc = *p++;
            switch (esc) {
                case '"':  c = '"'; break;
                case '\\': c = '\\'; break;
                case '/':  c = '/'; break;
                case 'b':  c = '\b'; break;
                case 'f':  c = '\f'; break;
                case 'n':  c = '\n'; break;
                case 'r':  c = '\r'; break;
                case 't':  c = '\t'; break;
                default:   return false;
            }
        } else if ((unsigned char)c < 0x20) {
            return false;
        }
        if (out != NULL && out_size > 0) {
            if (out_pos + 1 >= out_size) {
                return false;
            }
            out[out_pos++] = c;
        }
    }
    if (p >= end || *p != '"') {
        return false;
    }
    ++p;
    if (out != NULL && out_size > 0) {
        out[out_pos] = '\0';
    }
    *cursor = p;
    return true;
}

typedef enum {
    JSON_TOK_STRING = 0,
    JSON_TOK_OBJECT = 1,
    JSON_TOK_ARRAY = 2,
    JSON_TOK_PRIMITIVE = 3
} json_tok_kind_t;

static bool scan_json_value(
    const char **cursor,
    const char *end,
    json_tok_kind_t *out_kind,
    const char **out_start,
    size_t *out_len
) {
    const char *p = *cursor;
    if (p >= end) {
        return false;
    }
    *out_start = p;
    if (*p == '"') {
        *out_kind = JSON_TOK_STRING;
        if (!parse_json_string_token(&p, end, NULL, 0)) {
            return false;
        }
        *out_len = (size_t)(p - *out_start);
        *cursor = p;
        return true;
    }
    if (*p == '{' || *p == '[') {
        char open_ch = *p;
        char close_ch = (open_ch == '{') ? '}' : ']';
        *out_kind = (open_ch == '{') ? JSON_TOK_OBJECT : JSON_TOK_ARRAY;
        int depth = 0;
        bool in_str = false;
        while (p < end) {
            char c = *p++;
            if (in_str) {
                if (c == '\\') {
                    if (p >= end) {
                        return false;
                    }
                    ++p;
                } else if (c == '"') {
                    in_str = false;
                }
            } else {
                if (c == '"') {
                    in_str = true;
                } else if (c == open_ch) {
                    ++depth;
                } else if (c == close_ch) {
                    --depth;
                    if (depth == 0) {
                        *out_len = (size_t)(p - *out_start);
                        *cursor = p;
                        return true;
                    }
                }
            }
        }
        return false;
    }

    *out_kind = JSON_TOK_PRIMITIVE;
    while (p < end && *p != ',' && *p != '}' && *p != ']' &&
           *p != ' ' && *p != '\t' && *p != '\r' && *p != '\n') {
        ++p;
    }
    if (p == *out_start) {
        return false;
    }
    *out_len = (size_t)(p - *out_start);
    *cursor = p;
    return true;
}

static bool parse_strict_int(const char *start, size_t len, int *out_val) {
    if (len == 0 || len > 15) {
        return false;
    }
    char tmp[16];
    memcpy(tmp, start, len);
    tmp[len] = '\0';

    size_t i = 0;
    if (tmp[0] == '-') {
        if (len == 1) {
            return false;
        }
        i = 1;
    }
    for (; i < len; ++i) {
        if (!isdigit((unsigned char)tmp[i])) {
            return false;
        }
    }
    errno = 0;
    char *endptr = NULL;
    long v = strtol(tmp, &endptr, 10);
    if (errno != 0 || endptr != tmp + len || v < INT_MIN || v > INT_MAX) {
        return false;
    }
    *out_val = (int)v;
    return true;
}

typedef bool (*json_kv_cb_t)(
    const char *key,
    json_tok_kind_t kind,
    const char *val_start,
    size_t val_len,
    void *ctx
);

static bool walk_json_object(const char *json, size_t len, json_kv_cb_t cb, void *ctx) {
    if (json == NULL || len < 2) {
        return false;
    }
    const char *p = json;
    const char *end = json + len;
    p = skip_ws(p, end);
    if (p >= end || *p != '{') {
        return false;
    }
    ++p;
    p = skip_ws(p, end);
    if (p < end && *p == '}') {
        ++p;
        p = skip_ws(p, end);
        return p == end;
    }

    while (p < end) {
        char key[64];
        if (!parse_json_string_token(&p, end, key, sizeof(key))) {
            return false;
        }
        p = skip_ws(p, end);
        if (p >= end || *p != ':') {
            return false;
        }
        ++p;
        p = skip_ws(p, end);

        json_tok_kind_t kind = JSON_TOK_PRIMITIVE;
        const char *val_start = NULL;
        size_t val_len = 0;
        if (!scan_json_value(&p, end, &kind, &val_start, &val_len)) {
            return false;
        }
        if (cb != NULL && !cb(key, kind, val_start, val_len, ctx)) {
            return false;
        }

        p = skip_ws(p, end);
        if (p >= end) {
            return false;
        }
        if (*p == ',') {
            ++p;
            p = skip_ws(p, end);
            continue;
        }
        if (*p == '}') {
            ++p;
            p = skip_ws(p, end);
            return p == end;
        }
        return false;
    }
    return false;
}

/* Public flat-object JSON extractors for node parameters */
typedef struct {
    const char *target_key;
    bool found;
    bool valid;
    int int_val;
    char *str_buf;
    size_t str_buf_len;
} json_lookup_ctx_t;

static bool lookup_int_cb(
    const char *key,
    json_tok_kind_t kind,
    const char *val_start,
    size_t val_len,
    void *ctx_ptr
) {
    json_lookup_ctx_t *ctx = (json_lookup_ctx_t *)ctx_ptr;
    if (strcmp(key, ctx->target_key) == 0) {
        ctx->found = true;
        if (kind == JSON_TOK_PRIMITIVE && parse_strict_int(val_start, val_len, &ctx->int_val)) {
            ctx->valid = true;
        } else {
            ctx->valid = false;
        }
    }
    return true;
}

static bool lookup_str_cb(
    const char *key,
    json_tok_kind_t kind,
    const char *val_start,
    size_t val_len,
    void *ctx_ptr
) {
    json_lookup_ctx_t *ctx = (json_lookup_ctx_t *)ctx_ptr;
    if (strcmp(key, ctx->target_key) == 0) {
        ctx->found = true;
        if (kind == JSON_TOK_STRING) {
            const char *cur = val_start;
            ctx->valid = parse_json_string_token(&cur, val_start + val_len, ctx->str_buf, ctx->str_buf_len);
        } else {
            ctx->valid = false;
        }
    }
    return true;
}

bool nova_iot_json_get_int(const char *json_obj, const char *key, int *out_val) {
    if (json_obj == NULL || key == NULL || out_val == NULL) {
        return false;
    }
    json_lookup_ctx_t ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.target_key = key;
    if (!walk_json_object(json_obj, strlen(json_obj), lookup_int_cb, &ctx)) {
        return false;
    }
    if (!ctx.found || !ctx.valid) {
        return false;
    }
    *out_val = ctx.int_val;
    return true;
}

bool nova_iot_json_get_string(const char *json_obj, const char *key, char *out_buf, size_t out_len) {
    if (json_obj == NULL || key == NULL || out_buf == NULL || out_len == 0) {
        return false;
    }
    json_lookup_ctx_t ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.target_key = key;
    ctx.str_buf = out_buf;
    ctx.str_buf_len = out_len;
    if (!walk_json_object(json_obj, strlen(json_obj), lookup_str_cb, &ctx)) {
        return false;
    }
    return ctx.found && ctx.valid;
}

/* -------------------------------------------------------------------------- */
/* Command JSON parser                                                        */
/* -------------------------------------------------------------------------- */

typedef struct {
    nova_iot_command_t cmd;
    bool has_version;
    bool has_command_id;
    bool has_device_id;
    bool has_action;
    bool has_issued_at;
    bool has_ttl;
    bool type_error;
} cmd_parse_state_t;

static bool cmd_kv_cb(
    const char *key,
    json_tok_kind_t kind,
    const char *val_start,
    size_t val_len,
    void *ctx_ptr
) {
    cmd_parse_state_t *st = (cmd_parse_state_t *)ctx_ptr;
    const char *cur = val_start;
    const char *end = val_start + val_len;

    if (strcmp(key, "version") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.version, sizeof(st->cmd.version))) {
            st->type_error = true;
            return true;
        }
        st->has_version = true;
    } else if (strcmp(key, "commandId") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.command_id, sizeof(st->cmd.command_id))) {
            st->type_error = true;
            return true;
        }
        st->has_command_id = true;
    } else if (strcmp(key, "correlationId") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.correlation_id, sizeof(st->cmd.correlation_id))) {
            st->type_error = true;
            return true;
        }
        st->cmd.has_correlation_id = true;
    } else if (strcmp(key, "deviceId") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.device_id, sizeof(st->cmd.device_id))) {
            st->type_error = true;
            return true;
        }
        st->has_device_id = true;
    } else if (strcmp(key, "action") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.action, sizeof(st->cmd.action))) {
            st->type_error = true;
            return true;
        }
        st->has_action = true;
    } else if (strcmp(key, "issuedAt") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.issued_at, sizeof(st->cmd.issued_at))) {
            st->type_error = true;
            return true;
        }
        st->has_issued_at = true;
    } else if (strcmp(key, "expiresAt") == 0) {
        if (kind != JSON_TOK_STRING || !parse_json_string_token(&cur, end, st->cmd.expires_at, sizeof(st->cmd.expires_at))) {
            st->type_error = true;
            return true;
        }
        st->cmd.has_expires_at = true;
    } else if (strcmp(key, "ttlSeconds") == 0) {
        int ttl = 0;
        if (kind != JSON_TOK_PRIMITIVE || !parse_strict_int(val_start, val_len, &ttl)) {
            st->type_error = true;
            return true;
        }
        st->cmd.ttl_seconds = ttl;
        st->has_ttl = true;
    } else if (strcmp(key, "parameters") == 0) {
        if (kind != JSON_TOK_OBJECT || val_len >= sizeof(st->cmd.parameters_json)) {
            st->type_error = true;
            return true;
        }
        memcpy(st->cmd.parameters_json, val_start, val_len);
        st->cmd.parameters_json[val_len] = '\0';
        st->cmd.has_parameters = true;
    }
    return true;
}

static bool is_valid_schema_action(const char *action) {
    return strcmp(action, "TURN_ON") == 0 ||
           strcmp(action, "TURN_OFF") == 0 ||
           strcmp(action, "SET_BRIGHTNESS") == 0 ||
           strcmp(action, "SET_SPEED") == 0 ||
           strcmp(action, "SYNC_STATE") == 0;
}

/* -------------------------------------------------------------------------- */
/* Default clock & transport + Idempotency cache                              */
/* -------------------------------------------------------------------------- */

static int64_t default_clock_now(void *clock_ctx) {
    (void)clock_ctx;
    return (int64_t)time(NULL);
}

static int64_t get_now_epoch(const nova_iot_mqtt_ctx_t *ctx) {
    if (ctx != NULL && ctx->clock_fn != NULL) {
        return ctx->clock_fn(ctx->clock_ctx);
    }
    return default_clock_now(NULL);
}

#ifndef NOVA_IOT_HOST_TEST
static esp_err_t esp_mqtt_default_publish(
    const char *topic,
    const char *payload,
    int qos,
    int retain,
    void *transport_ctx
) {
    nova_iot_mqtt_ctx_t *ctx = (nova_iot_mqtt_ctx_t *)transport_ctx;
    if (ctx == NULL || ctx->mqtt_client == NULL) {
        return ESP_ERR_INVALID_STATE;
    }
    int msg_id = esp_mqtt_client_publish(ctx->mqtt_client, topic, payload, 0, qos, retain);
    return (msg_id >= 0) ? ESP_OK : ESP_FAIL;
}
#endif

static esp_err_t do_publish(
    nova_iot_mqtt_ctx_t *ctx,
    const char *topic,
    const char *payload,
    int qos,
    int retain
) {
    if (ctx == NULL || topic == NULL || payload == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    if (ctx->publish_fn != NULL) {
        return ctx->publish_fn(topic, payload, qos, retain, ctx->transport_ctx);
    }
#ifndef NOVA_IOT_HOST_TEST
    return esp_mqtt_default_publish(topic, payload, qos, retain, ctx);
#else
    return ESP_ERR_INVALID_STATE;
#endif
}

static const char *idem_lookup(const nova_iot_mqtt_ctx_t *ctx, const char *command_id) {
    for (size_t i = 0; i < NOVA_IOT_IDEMPOTENCY_CACHE_SIZE; ++i) {
        if (ctx->idem_cache[i].used && strcmp(ctx->idem_cache[i].command_id, command_id) == 0) {
            return ctx->idem_cache[i].ack_json;
        }
    }
    return NULL;
}

static void idem_store(nova_iot_mqtt_ctx_t *ctx, const char *command_id, const char *ack_json) {
    if (!nova_iot_is_valid_uuid(command_id)) {
        return;
    }
    size_t slot = ctx->idem_next_slot % NOVA_IOT_IDEMPOTENCY_CACHE_SIZE;
    ctx->idem_cache[slot].used = true;
    snprintf(ctx->idem_cache[slot].command_id, sizeof(ctx->idem_cache[slot].command_id), "%s", command_id);
    snprintf(ctx->idem_cache[slot].ack_json, sizeof(ctx->idem_cache[slot].ack_json), "%s", ack_json);
    ctx->idem_next_slot = (slot + 1) % NOVA_IOT_IDEMPOTENCY_CACHE_SIZE;
}

/* -------------------------------------------------------------------------- */
/* ACK JSON builder conforming 100% to mqtt-ack.schema.json                   */
/* -------------------------------------------------------------------------- */

static bool build_ack_json(
    const nova_iot_mqtt_ctx_t *ctx,
    const char *command_id,
    nova_iot_ack_status_t status,
    const char *resulting_state_json,
    const char *error_code,
    const char *error_message,
    int64_t now_epoch,
    char *out_buf,
    size_t out_len
) {
    char ts[NOVA_IOT_TIMESTAMP_BUF_SIZE];
    if (!nova_iot_format_iso8601_utc(now_epoch, ts, sizeof(ts))) {
        return false;
    }

    const char *safe_cmd_id = nova_iot_is_valid_uuid(command_id) ? command_id : NOVA_IOT_FALLBACK_UUID;
    size_t pos = 0;
    out_buf[0] = '\0';

    if (!json_append_raw(out_buf, out_len, &pos, "{\"version\":") ||
        !json_append_str(out_buf, out_len, &pos, NOVA_IOT_PROTOCOL_VERSION) ||
        !json_append_raw(out_buf, out_len, &pos, ",\"commandId\":") ||
        !json_append_str(out_buf, out_len, &pos, safe_cmd_id) ||
        !json_append_raw(out_buf, out_len, &pos, ",\"deviceId\":") ||
        !json_append_str(out_buf, out_len, &pos, ctx->config.device_id) ||
        !json_append_raw(out_buf, out_len, &pos, ",\"status\":") ||
        !json_append_str(out_buf, out_len, &pos, nova_iot_ack_status_str(status))) {
        return false;
    }

    if (resulting_state_json != NULL && resulting_state_json[0] == '{') {
        if (!json_append_raw(out_buf, out_len, &pos, ",\"resultingState\":") ||
            !json_append_raw(out_buf, out_len, &pos, resulting_state_json)) {
            return false;
        }
    }

    if (error_code != NULL && error_code[0] != '\0') {
        if (!json_append_raw(out_buf, out_len, &pos, ",\"errorCode\":") ||
            !json_append_str(out_buf, out_len, &pos, error_code)) {
            return false;
        }
    }

    if (error_message != NULL && error_message[0] != '\0') {
        if (!json_append_raw(out_buf, out_len, &pos, ",\"errorMessage\":") ||
            !json_append_str(out_buf, out_len, &pos, error_message)) {
            return false;
        }
    }

    if (!json_append_raw(out_buf, out_len, &pos, ",\"acknowledgedAt\":") ||
        !json_append_str(out_buf, out_len, &pos, ts) ||
        !json_append_raw(out_buf, out_len, &pos, "}")) {
        return false;
    }

    return true;
}

static esp_err_t emit_ack(
    nova_iot_mqtt_ctx_t *ctx,
    const char *command_id,
    nova_iot_ack_status_t status,
    const char *resulting_state_json,
    const char *error_code,
    const char *error_message,
    int64_t now_epoch,
    bool cache_for_idempotency
) {
    char state_fallback[NOVA_IOT_STATE_BUF_SIZE];
    const char *state_ptr = resulting_state_json;
    if ((state_ptr == NULL || state_ptr[0] != '{') && ctx->state_builder != NULL) {
        if (ctx->state_builder(state_fallback, sizeof(state_fallback), ctx->user_ctx) == ESP_OK &&
            state_fallback[0] == '{') {
            state_ptr = state_fallback;
        }
    }

    char ack_buf[NOVA_IOT_ACK_BUF_SIZE];
    if (!build_ack_json(ctx, command_id, status, state_ptr, error_code, error_message,
                        now_epoch, ack_buf, sizeof(ack_buf))) {
        return ESP_ERR_NO_MEM;
    }

    if (cache_for_idempotency && nova_iot_is_valid_uuid(command_id)) {
        idem_store(ctx, command_id, ack_buf);
    }

    /* ACK is strictly QoS 1, retain=0 per docs/03-contracts/websocket-mqtt-protocol.md */
    esp_err_t err = do_publish(ctx, ctx->topic_ack, ack_buf, 1, 0);
    if (err == ESP_OK && status == NOVA_IOT_ACK_SUCCESS && state_ptr != NULL && state_ptr[0] == '{') {
        /* Reconcile retained device state on .../state (QoS 1, retain=1) */
        (void)do_publish(ctx, ctx->topic_state, state_ptr, 1, 1);
    }
    return err;
}

/* -------------------------------------------------------------------------- */
/* NVS Configuration Loader (Zero Hardcoded Secrets)                          */
/* -------------------------------------------------------------------------- */

#ifndef NOVA_IOT_HOST_TEST
static esp_err_t read_nvs_str_required(nvs_handle_t handle, const char *key, char *buf, size_t buf_len) {
    size_t required = buf_len;
    esp_err_t err = nvs_get_str(handle, key, buf, &required);
    if (err != ESP_OK || buf[0] == '\0') {
        return (err == ESP_OK) ? ESP_ERR_INVALID_STATE : err;
    }
    return ESP_OK;
}

esp_err_t nova_iot_config_load_nvs(nova_iot_config_t *out_cfg) {
    if (out_cfg == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    memset(out_cfg, 0, sizeof(*out_cfg));

    nvs_handle_t handle = 0;
    esp_err_t err = nvs_open(NOVA_IOT_NVS_NAMESPACE, NVS_READONLY, &handle);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "NVS namespace '%s' not provisioned (err=0x%x)", NOVA_IOT_NVS_NAMESPACE, err);
        return err;
    }

    err = read_nvs_str_required(handle, "broker_uri", out_cfg->broker_uri, sizeof(out_cfg->broker_uri));
    if (err == ESP_OK) {
        err = read_nvs_str_required(handle, "tenant_id", out_cfg->tenant_id, sizeof(out_cfg->tenant_id));
    }
    if (err == ESP_OK) {
        err = read_nvs_str_required(handle, "device_id", out_cfg->device_id, sizeof(out_cfg->device_id));
    }
    if (err == ESP_OK) {
        err = read_nvs_str_required(handle, "mqtt_user", out_cfg->username, sizeof(out_cfg->username));
    }
    if (err == ESP_OK) {
        err = read_nvs_str_required(handle, "mqtt_pass", out_cfg->password, sizeof(out_cfg->password));
    }

    uint16_t keepalive = 30;
    if (nvs_get_u16(handle, "keepalive_s", &keepalive) == ESP_OK && keepalive >= 5) {
        out_cfg->keepalive_sec = keepalive;
    } else {
        out_cfg->keepalive_sec = 30;
    }

    nvs_close(handle);
    if (err != ESP_OK) {
        memset(out_cfg, 0, sizeof(*out_cfg));
        ESP_LOGE(TAG, "Incomplete NVS provisioning in '%s' (err=0x%x)", NOVA_IOT_NVS_NAMESPACE, err);
    }
    return err;
}
#else
esp_err_t nova_iot_config_load_nvs(nova_iot_config_t *out_cfg) {
    (void)out_cfg;
    return ESP_ERR_NOT_SUPPORTED;
}
#endif

/* -------------------------------------------------------------------------- */
/* Lifecycle & Event Handling                                                 */
/* -------------------------------------------------------------------------- */

esp_err_t nova_iot_mqtt_init(
    nova_iot_mqtt_ctx_t *ctx,
    const nova_iot_config_t *cfg,
    nova_iot_command_handler_t command_handler,
    nova_iot_state_builder_t state_builder,
    void *user_ctx
) {
    if (ctx == NULL || cfg == NULL || command_handler == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    if (cfg->broker_uri[0] == '\0' || cfg->username[0] == '\0' || cfg->password[0] == '\0') {
        return ESP_ERR_INVALID_ARG;
    }
    if (!nova_iot_is_valid_uuid(cfg->tenant_id) || !nova_iot_is_valid_uuid(cfg->device_id)) {
        return ESP_ERR_INVALID_ARG;
    }

    memset(ctx, 0, sizeof(*ctx));
    ctx->config = *cfg;
    if (ctx->config.keepalive_sec == 0) {
        ctx->config.keepalive_sec = 30;
    }
    ctx->command_handler = command_handler;
    ctx->state_builder = state_builder;
    ctx->user_ctx = user_ctx;
    ctx->clock_fn = default_clock_now;

    int n1 = snprintf(ctx->topic_command, sizeof(ctx->topic_command),
                      "nova/%s/devices/%s/command", cfg->tenant_id, cfg->device_id);
    int n2 = snprintf(ctx->topic_ack, sizeof(ctx->topic_ack),
                      "nova/%s/devices/%s/ack", cfg->tenant_id, cfg->device_id);
    int n3 = snprintf(ctx->topic_state, sizeof(ctx->topic_state),
                      "nova/%s/devices/%s/state", cfg->tenant_id, cfg->device_id);
    int n4 = snprintf(ctx->topic_telemetry, sizeof(ctx->topic_telemetry),
                      "nova/%s/devices/%s/telemetry", cfg->tenant_id, cfg->device_id);
    int n5 = snprintf(ctx->topic_lwt, sizeof(ctx->topic_lwt),
                      "nova/%s/devices/%s/lwt", cfg->tenant_id, cfg->device_id);

    if (n1 <= 0 || (size_t)n1 >= sizeof(ctx->topic_command) ||
        n2 <= 0 || (size_t)n2 >= sizeof(ctx->topic_ack) ||
        n3 <= 0 || (size_t)n3 >= sizeof(ctx->topic_state) ||
        n4 <= 0 || (size_t)n4 >= sizeof(ctx->topic_telemetry) ||
        n5 <= 0 || (size_t)n5 >= sizeof(ctx->topic_lwt)) {
        return ESP_ERR_NO_MEM;
    }

    ctx->initialized = true;
    return ESP_OK;
}

void nova_iot_mqtt_set_transport(
    nova_iot_mqtt_ctx_t *ctx,
    nova_iot_publish_fn_t publish_fn,
    void *transport_ctx
) {
    if (ctx != NULL) {
        ctx->publish_fn = publish_fn;
        ctx->transport_ctx = transport_ctx;
    }
}

void nova_iot_mqtt_set_clock(
    nova_iot_mqtt_ctx_t *ctx,
    nova_iot_clock_fn_t clock_fn,
    void *clock_ctx
) {
    if (ctx != NULL) {
        ctx->clock_fn = (clock_fn != NULL) ? clock_fn : default_clock_now;
        ctx->clock_ctx = clock_ctx;
    }
}

#ifndef NOVA_IOT_HOST_TEST
static void mqtt_event_handler(
    void *handler_args,
    esp_event_base_t base,
    int32_t event_id,
    void *event_data
) {
    (void)base;
    nova_iot_mqtt_ctx_t *ctx = (nova_iot_mqtt_ctx_t *)handler_args;
    esp_mqtt_event_handle_t event = (esp_mqtt_event_handle_t)event_data;

    switch ((esp_mqtt_event_id_t)event_id) {
        case MQTT_EVENT_CONNECTED:
            ctx->connected = true;
            ESP_LOGI(TAG, "MQTT connected; subscribing QoS 1 to %s", ctx->topic_command);
            esp_mqtt_client_subscribe(ctx->mqtt_client, ctx->topic_command, 1);
            if (ctx->state_builder != NULL) {
                char state_buf[NOVA_IOT_STATE_BUF_SIZE];
                if (ctx->state_builder(state_buf, sizeof(state_buf), ctx->user_ctx) == ESP_OK) {
                    (void)nova_iot_mqtt_publish_state(ctx, state_buf);
                }
            }
            break;

        case MQTT_EVENT_DISCONNECTED:
            ctx->connected = false;
            ESP_LOGW(TAG, "MQTT disconnected (broker will publish LWT on %s if ungraceful)", ctx->topic_lwt);
            break;

        case MQTT_EVENT_DATA:
            if (event->topic != NULL &&
                (size_t)event->topic_len == strlen(ctx->topic_command) &&
                memcmp(event->topic, ctx->topic_command, (size_t)event->topic_len) == 0) {
                if (event->current_data_offset == 0 && event->data_len == event->total_data_len) {
                    (void)nova_iot_mqtt_handle_command_payload(ctx, event->data, (size_t)event->data_len);
                } else {
                    ESP_LOGW(TAG, "Fragmented command payload (%d/%d bytes) ignored",
                             event->data_len, event->total_data_len);
                }
            }
            break;

        case MQTT_EVENT_ERROR:
            ESP_LOGE(TAG, "MQTT transport/TLS error occurred");
            break;

        default:
            break;
    }
}

esp_err_t nova_iot_mqtt_start(nova_iot_mqtt_ctx_t *ctx) {
    if (ctx == NULL || !ctx->initialized) {
        return ESP_ERR_INVALID_STATE;
    }

    esp_mqtt_client_config_t mqtt_cfg;
    memset(&mqtt_cfg, 0, sizeof(mqtt_cfg));

    mqtt_cfg.broker.address.uri = ctx->config.broker_uri;
    if (ctx->config.ca_cert_pem != NULL) {
        mqtt_cfg.broker.verification.certificate = ctx->config.ca_cert_pem;
        mqtt_cfg.broker.verification.skip_cert_common_name_check = false;
    }

    mqtt_cfg.credentials.username = ctx->config.username;
    mqtt_cfg.credentials.authentication.password = ctx->config.password;
    mqtt_cfg.credentials.client_id = ctx->config.device_id;

    mqtt_cfg.session.keepalive = (int)ctx->config.keepalive_sec;
    mqtt_cfg.session.disable_clean_session = false;
    mqtt_cfg.session.last_will.topic = ctx->topic_lwt;
    mqtt_cfg.session.last_will.msg = NOVA_IOT_LWT_PAYLOAD;
    mqtt_cfg.session.last_will.msg_len = (int)(sizeof(NOVA_IOT_LWT_PAYLOAD) - 1);
    mqtt_cfg.session.last_will.qos = 1;
    mqtt_cfg.session.last_will.retain = 1;

    ctx->mqtt_client = esp_mqtt_client_init(&mqtt_cfg);
    if (ctx->mqtt_client == NULL) {
        return ESP_FAIL;
    }

    esp_err_t err = esp_mqtt_client_register_event(
        ctx->mqtt_client, MQTT_EVENT_ANY, mqtt_event_handler, ctx);
    if (err != ESP_OK) {
        esp_mqtt_client_destroy(ctx->mqtt_client);
        ctx->mqtt_client = NULL;
        return err;
    }

    err = esp_mqtt_client_start(ctx->mqtt_client);
    if (err != ESP_OK) {
        esp_mqtt_client_destroy(ctx->mqtt_client);
        ctx->mqtt_client = NULL;
    }
    return err;
}

esp_err_t nova_iot_mqtt_stop(nova_iot_mqtt_ctx_t *ctx) {
    if (ctx == NULL || ctx->mqtt_client == NULL) {
        return ESP_OK;
    }
    (void)esp_mqtt_client_stop(ctx->mqtt_client);
    esp_err_t err = esp_mqtt_client_destroy(ctx->mqtt_client);
    ctx->mqtt_client = NULL;
    ctx->connected = false;
    return err;
}
#else
esp_err_t nova_iot_mqtt_start(nova_iot_mqtt_ctx_t *ctx) {
    if (ctx == NULL || !ctx->initialized) {
        return ESP_ERR_INVALID_STATE;
    }
    ctx->connected = true;
    return ESP_OK;
}

esp_err_t nova_iot_mqtt_stop(nova_iot_mqtt_ctx_t *ctx) {
    if (ctx == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    ctx->connected = false;
    return ESP_OK;
}
#endif

/* -------------------------------------------------------------------------- */
/* Command Processing: Parse -> Identity -> Idempotency -> TTL -> Execute     */
/* -------------------------------------------------------------------------- */

esp_err_t nova_iot_mqtt_handle_command_payload(
    nova_iot_mqtt_ctx_t *ctx,
    const char *payload,
    size_t payload_len
) {
    if (ctx == NULL || !ctx->initialized || payload == NULL) {
        return ESP_ERR_INVALID_ARG;
    }

    int64_t now_epoch = get_now_epoch(ctx);
    cmd_parse_state_t st;
    memset(&st, 0, sizeof(st));
    st.cmd.ttl_seconds = NOVA_IOT_DEFAULT_TTL_SECONDS;
    snprintf(st.cmd.parameters_json, sizeof(st.cmd.parameters_json), "{}");

    if (!walk_json_object(payload, payload_len, cmd_kv_cb, &st) || st.type_error) {
        return emit_ack(ctx, st.has_command_id ? st.cmd.command_id : NOVA_IOT_FALLBACK_UUID,
                        NOVA_IOT_ACK_REJECTED, NULL, "INVALID_PAYLOAD",
                        "Malformed JSON command payload or invalid field types.",
                        now_epoch, false);
    }

    /* 1. Validate commandId UUID format first */
    if (!st.has_command_id || !nova_iot_is_valid_uuid(st.cmd.command_id)) {
        return emit_ack(ctx, NOVA_IOT_FALLBACK_UUID, NOVA_IOT_ACK_REJECTED, NULL,
                        "INVALID_PAYLOAD", "commandId must be a valid UUID.",
                        now_epoch, false);
    }

    /* 2. Validate structural identity: version, deviceId, action, issuedAt */
    if (!st.has_version || strcmp(st.cmd.version, NOVA_IOT_PROTOCOL_VERSION) != 0 ||
        !st.has_device_id || strcmp(st.cmd.device_id, ctx->config.device_id) != 0 ||
        !st.has_action || !st.has_issued_at) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "INVALID_PAYLOAD", "Missing or mismatched version, deviceId, action, or issuedAt.",
                        now_epoch, false);
    }

    if (st.cmd.has_correlation_id && !nova_iot_is_valid_uuid(st.cmd.correlation_id)) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "INVALID_PAYLOAD", "correlationId must be a valid UUID.",
                        now_epoch, false);
    }

    /* 3. Idempotency check: deduplicate QoS 1 redeliveries without re-executing side effects */
    const char *cached_ack = idem_lookup(ctx, st.cmd.command_id);
    if (cached_ack != NULL) {
        return do_publish(ctx, ctx->topic_ack, cached_ack, 1, 0);
    }

    /* 4. Expiration check: issuedAt + ttlSeconds AND optional explicit expiresAt */
    int64_t issued_epoch = 0;
    if (!nova_iot_parse_iso8601_utc(st.cmd.issued_at, &issued_epoch)) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "INVALID_TIMESTAMP", "Invalid issuedAt ISO-8601 UTC timestamp.",
                        now_epoch, false);
    }

    if (st.cmd.ttl_seconds < NOVA_IOT_MIN_TTL_SECONDS || st.cmd.ttl_seconds > NOVA_IOT_MAX_TTL_SECONDS) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "INVALID_PAYLOAD", "ttlSeconds must be between 1 and 300.",
                        now_epoch, false);
    }

    int64_t effective_expires_at = issued_epoch + (int64_t)st.cmd.ttl_seconds;
    if (st.cmd.has_expires_at) {
        int64_t explicit_expires_at = 0;
        if (!nova_iot_parse_iso8601_utc(st.cmd.expires_at, &explicit_expires_at)) {
            return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                            "INVALID_TIMESTAMP", "Invalid expiresAt ISO-8601 UTC timestamp.",
                            now_epoch, false);
        }
        if (explicit_expires_at < effective_expires_at) {
            effective_expires_at = explicit_expires_at;
        }
    }

    if (now_epoch > effective_expires_at) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "COMMAND_EXPIRED", "Command exceeded expiration window.",
                        now_epoch, true);
    }

    if (!is_valid_schema_action(st.cmd.action)) {
        return emit_ack(ctx, st.cmd.command_id, NOVA_IOT_ACK_REJECTED, NULL,
                        "UNSUPPORTED_ACTION", "Action is not in the NOVA command schema allowlist.",
                        now_epoch, true);
    }

    /* 5. Invoke device-specific command handler */
    nova_iot_command_result_t result;
    memset(&result, 0, sizeof(result));
    result.status = NOVA_IOT_ACK_ERROR;
    snprintf(result.error_code, sizeof(result.error_code), "HANDLER_UNSET");
    snprintf(result.error_message, sizeof(result.error_message), "Command handler did not produce a status.");

    ctx->command_handler(&st.cmd, &result, ctx->user_ctx);

    return emit_ack(
        ctx,
        st.cmd.command_id,
        result.status,
        result.resulting_state_json[0] != '\0' ? result.resulting_state_json : NULL,
        result.error_code[0] != '\0' ? result.error_code : NULL,
        result.error_message[0] != '\0' ? result.error_message : NULL,
        now_epoch,
        true
    );
}

/* -------------------------------------------------------------------------- */
/* State & Telemetry Publishers                                               */
/* -------------------------------------------------------------------------- */

esp_err_t nova_iot_mqtt_publish_state(nova_iot_mqtt_ctx_t *ctx, const char *state_json) {
    if (ctx == NULL || !ctx->initialized || state_json == NULL || state_json[0] != '{') {
        return ESP_ERR_INVALID_ARG;
    }
    return do_publish(ctx, ctx->topic_state, state_json, 1, 1);
}

esp_err_t nova_iot_mqtt_publish_telemetry(
    nova_iot_mqtt_ctx_t *ctx,
    int rssi_dbm,
    uint64_t uptime_seconds,
    const nova_iot_metric_t *metrics,
    size_t metric_count
) {
    if (ctx == NULL || !ctx->initialized || metrics == NULL || metric_count == 0) {
        return ESP_ERR_INVALID_ARG;
    }
    if (rssi_dbm < -120) {
        return ESP_ERR_INVALID_ARG;
    }

    char ts[NOVA_IOT_TIMESTAMP_BUF_SIZE];
    if (!nova_iot_format_iso8601_utc(get_now_epoch(ctx), ts, sizeof(ts))) {
        return ESP_FAIL;
    }

    char buf[NOVA_IOT_TELEMETRY_BUF_SIZE];
    size_t pos = 0;
    buf[0] = '\0';

    if (!json_append_raw(buf, sizeof(buf), &pos, "{\"version\":") ||
        !json_append_str(buf, sizeof(buf), &pos, NOVA_IOT_PROTOCOL_VERSION) ||
        !json_append_raw(buf, sizeof(buf), &pos, ",\"deviceId\":") ||
        !json_append_str(buf, sizeof(buf), &pos, ctx->config.device_id)) {
        return ESP_ERR_NO_MEM;
    }

    if (rssi_dbm <= 0) {
        char num[32];
        snprintf(num, sizeof(num), ",\"rssiDbm\":%d", rssi_dbm);
        if (!json_append_raw(buf, sizeof(buf), &pos, num)) {
            return ESP_ERR_NO_MEM;
        }
    }

    {
        char up[48];
        snprintf(up, sizeof(up), ",\"uptimeSeconds\":%" PRIu64 ",\"metrics\":{", uptime_seconds);
        if (!json_append_raw(buf, sizeof(buf), &pos, up)) {
            return ESP_ERR_NO_MEM;
        }
    }

    for (size_t i = 0; i < metric_count; ++i) {
        const nova_iot_metric_t *m = &metrics[i];
        if (m->key == NULL || m->key[0] == '\0') {
            return ESP_ERR_INVALID_ARG;
        }
        if (i > 0 && !json_append_raw(buf, sizeof(buf), &pos, ",")) {
            return ESP_ERR_NO_MEM;
        }
        if (!json_append_str(buf, sizeof(buf), &pos, m->key) ||
            !json_append_raw(buf, sizeof(buf), &pos, ":")) {
            return ESP_ERR_NO_MEM;
        }

        char val_buf[48];
        switch (m->type) {
            case NOVA_IOT_METRIC_DOUBLE:
                if (!isfinite(m->value.d)) {
                    return ESP_ERR_INVALID_ARG;
                }
                snprintf(val_buf, sizeof(val_buf), "%.2f", m->value.d);
                if (!json_append_raw(buf, sizeof(buf), &pos, val_buf)) {
                    return ESP_ERR_NO_MEM;
                }
                break;

            case NOVA_IOT_METRIC_INT:
                snprintf(val_buf, sizeof(val_buf), "%" PRId64, m->value.i);
                if (!json_append_raw(buf, sizeof(buf), &pos, val_buf)) {
                    return ESP_ERR_NO_MEM;
                }
                break;

            case NOVA_IOT_METRIC_BOOL:
                if (!json_append_raw(buf, sizeof(buf), &pos, m->value.b ? "true" : "false")) {
                    return ESP_ERR_NO_MEM;
                }
                break;

            case NOVA_IOT_METRIC_STRING:
                if (m->value.s == NULL || !json_append_str(buf, sizeof(buf), &pos, m->value.s)) {
                    return ESP_ERR_NO_MEM;
                }
                break;

            default:
                return ESP_ERR_INVALID_ARG;
        }
    }

    if (!json_append_raw(buf, sizeof(buf), &pos, "},\"recordedAt\":") ||
        !json_append_str(buf, sizeof(buf), &pos, ts) ||
        !json_append_raw(buf, sizeof(buf), &pos, "}")) {
        return ESP_ERR_NO_MEM;
    }

    /* Telemetry is QoS 0, retain=0 per docs/03-contracts/websocket-mqtt-protocol.md */
    return do_publish(ctx, ctx->topic_telemetry, buf, 0, 0);
}
