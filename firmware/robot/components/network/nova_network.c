#include "nova_network.h"

#include <stdlib.h>
#include <string.h>
#include "cJSON.h"
#include "esp_event.h"
#include "esp_crt_bundle.h"
#include "esp_heap_caps.h"
#include "esp_http_client.h"
#include "esp_log.h"
#include "esp_netif.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/event_groups.h"
#include "freertos/task.h"
#include "mbedtls/base64.h"

static const char *TAG = "nova_net";
static EventGroupHandle_t s_wifi_ev = NULL;
static const int WIFI_CONNECTED_BIT = BIT0;
static volatile bool s_connected = false;
static volatile bool s_wifi_initialized = false;
static int s_retry_count = 0;

typedef struct {
    char *buf;
    size_t len;
    size_t cap;
    bool overflow;
} psram_http_resp_t;

static esp_err_t http_event_handler(esp_http_client_event_t *evt) {
    if (evt->event_id != HTTP_EVENT_ON_DATA || !evt->user_data || evt->data_len <= 0) {
        return ESP_OK;
    }
    psram_http_resp_t *resp = (psram_http_resp_t *)evt->user_data;
    if (resp->overflow) {
        return ESP_OK;
    }
    if (resp->len + (size_t)evt->data_len + 1 > resp->cap) {
        resp->overflow = true;
        ESP_LOGE(TAG, "HTTP response exceeded buffer cap (%u bytes)", (unsigned)resp->cap);
        return ESP_OK;
    }
    memcpy(resp->buf + resp->len, evt->data, (size_t)evt->data_len);
    resp->len += (size_t)evt->data_len;
    resp->buf[resp->len] = '\0';
    return ESP_OK;
}

static void wifi_event_handler(void *arg, esp_event_base_t base, int32_t id, void *data) {
    if (base == WIFI_EVENT && id == WIFI_EVENT_STA_START) {
        esp_wifi_connect();
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_STA_DISCONNECTED) {
        s_connected = false;
        if (s_wifi_ev) {
            xEventGroupClearBits(s_wifi_ev, WIFI_CONNECTED_BIT);
        }
        int backoff_ms = 1000 << (s_retry_count < 4 ? s_retry_count : 4);
        s_retry_count++;
        ESP_LOGW(TAG, "Wi-Fi disconnected; retry #%d in %d ms", s_retry_count, backoff_ms);
        vTaskDelay(pdMS_TO_TICKS(backoff_ms));
        esp_wifi_connect();
    } else if (base == IP_EVENT && id == IP_EVENT_STA_GOT_IP) {
        s_connected = true;
        s_retry_count = 0;
        if (s_wifi_ev) {
            xEventGroupSetBits(s_wifi_ev, WIFI_CONNECTED_BIT);
        }
        ESP_LOGI(TAG, "Wi-Fi connected and IP assigned");
    }
}

esp_err_t nova_wifi_start(const char *ssid, const char *password) {
    if (!ssid || ssid[0] == '\0') {
        ESP_LOGW(TAG, "Wi-Fi SSID not provisioned in NVS; staying OFFLINE");
        return ESP_ERR_INVALID_STATE;
    }

    bool was_initialized = s_wifi_initialized;
    if (!was_initialized) {
        s_wifi_ev = xEventGroupCreate();
        ESP_ERROR_CHECK(esp_netif_init());
        ESP_ERROR_CHECK(esp_event_loop_create_default());
        esp_netif_create_default_wifi_sta();

        wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
        ESP_ERROR_CHECK(esp_wifi_init(&cfg));
        ESP_ERROR_CHECK(esp_event_handler_register(WIFI_EVENT, ESP_EVENT_ANY_ID, &wifi_event_handler, NULL));
        ESP_ERROR_CHECK(esp_event_handler_register(IP_EVENT, IP_EVENT_STA_GOT_IP, &wifi_event_handler, NULL));
        ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_STA));
        s_wifi_initialized = true;
    } else {
        esp_wifi_disconnect();
    }

    wifi_config_t wifi_cfg = {0};
    strncpy((char *)wifi_cfg.sta.ssid, ssid, sizeof(wifi_cfg.sta.ssid) - 1);
    if (password) {
        strncpy((char *)wifi_cfg.sta.password, password, sizeof(wifi_cfg.sta.password) - 1);
    }
    wifi_cfg.sta.threshold.authmode = (password && password[0] != '\0') ? WIFI_AUTH_WPA2_PSK : WIFI_AUTH_OPEN;

    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_STA, &wifi_cfg));
    return was_initialized ? esp_wifi_connect() : esp_wifi_start();
}

bool nova_wifi_is_connected(void) {
    return s_connected;
}

esp_err_t nova_protocol_provision(const char *backend_base_url,
                                  const char *hardware_uid,
                                  const char *pairing_code,
                                  const char *firmware_version,
                                  nova_runtime_config_t *in_out_cfg) {
    if (!backend_base_url || !hardware_uid || !pairing_code || !in_out_cfg) {
        return ESP_ERR_INVALID_ARG;
    }
    char url[192];
    snprintf(url, sizeof(url), "%s/robots/provision", backend_base_url);

    cJSON *body = cJSON_CreateObject();
    cJSON_AddStringToObject(body, "hardwareUid", hardware_uid);
    cJSON_AddStringToObject(body, "pairingCode", pairing_code);
    cJSON_AddStringToObject(body, "firmwareVersion", firmware_version ? firmware_version : "0.1.0");
    cJSON_AddStringToObject(body, "name", "NOVA Physical Robot");
    char *json_str = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    if (!json_str) return ESP_ERR_NO_MEM;

    const size_t resp_cap = 8192;
    psram_http_resp_t resp_buf = {
        .buf = heap_caps_calloc(1, resp_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT),
        .len = 0,
        .cap = resp_cap,
        .overflow = false,
    };
    if (!resp_buf.buf) {
        free(json_str);
        return ESP_ERR_NO_MEM;
    }

    esp_http_client_config_t http_cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = 10000,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .disable_auto_redirect = true,
        .event_handler = http_event_handler,
        .user_data = &resp_buf,
    };
    esp_http_client_handle_t client = esp_http_client_init(&http_cfg);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_post_field(client, json_str, (int)strlen(json_str));

    esp_err_t err = esp_http_client_perform(client);
    int status = esp_http_client_get_status_code(client);
    free(json_str);
    esp_http_client_cleanup(client);

    if (err != ESP_OK || status != 200 || resp_buf.overflow || resp_buf.len == 0) {
        ESP_LOGE(TAG, "Provision failed (err=%d status=%d len=%u)", (int)err, status, (unsigned)resp_buf.len);
        free(resp_buf.buf);
        return ESP_FAIL;
    }

    cJSON *resp = cJSON_Parse(resp_buf.buf);
    free(resp_buf.buf);
    if (!resp) return ESP_FAIL;

    const cJSON *rid = cJSON_GetObjectItem(resp, "robotId");
    const cJSON *tid = cJSON_GetObjectItem(resp, "tenantId");
    const cJSON *tok = cJSON_GetObjectItem(resp, "deviceToken");
    if (cJSON_IsString(rid) && cJSON_IsString(tid) && cJSON_IsString(tok)) {
        strncpy(in_out_cfg->robot_id, rid->valuestring, sizeof(in_out_cfg->robot_id) - 1);
        strncpy(in_out_cfg->tenant_id, tid->valuestring, sizeof(in_out_cfg->tenant_id) - 1);
        strncpy(in_out_cfg->device_token, tok->valuestring, sizeof(in_out_cfg->device_token) - 1);
        nova_config_save_credentials(in_out_cfg->robot_id, in_out_cfg->tenant_id, in_out_cfg->device_token);
        cJSON_Delete(resp);
        return ESP_OK;
    }
    cJSON_Delete(resp);
    return ESP_FAIL;
}

esp_err_t nova_protocol_voice_turn(const nova_runtime_config_t *cfg,
                                   const uint8_t *wav_in,
                                   size_t wav_in_len,
                                   uint8_t **out_wav_reply,
                                   size_t *out_wav_reply_len) {
    if (!cfg || cfg->device_token[0] == '\0' || !wav_in || wav_in_len == 0 || !out_wav_reply || !out_wav_reply_len) {
        return ESP_ERR_INVALID_ARG;
    }
    *out_wav_reply = NULL;
    *out_wav_reply_len = 0;

    size_t b64_cap = ((wav_in_len + 2) / 3) * 4 + 16;
    unsigned char *b64 = heap_caps_malloc(b64_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!b64) return ESP_ERR_NO_MEM;
    size_t b64_len = 0;
    if (mbedtls_base64_encode(b64, b64_cap, &b64_len, wav_in, wav_in_len) != 0) {
        free(b64);
        return ESP_FAIL;
    }
    b64[b64_len] = '\0';

    char url[192];
    snprintf(url, sizeof(url), "%s/robots/voice-turn", cfg->backend_base_url);

    size_t req_cap = b64_len + 256;
    char *req_body = heap_caps_malloc(req_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!req_body) {
        free(b64);
        return ESP_ERR_NO_MEM;
    }
    snprintf(req_body, req_cap,
             "{\"audioBase64\":\"%s\",\"format\":\"WAV\",\"sampleRateHz\":16000,\"channels\":1,\"languageHint\":\"vi\"}",
             (const char *)b64);
    free(b64);

    const size_t resp_cap = 1536 * 1024; /* 1.5 MB PSRAM ceiling for TTS base64 JSON */
    psram_http_resp_t resp_buf = {
        .buf = heap_caps_calloc(1, resp_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT),
        .len = 0,
        .cap = resp_cap,
        .overflow = false,
    };
    if (!resp_buf.buf) {
        free(req_body);
        return ESP_ERR_NO_MEM;
    }

    esp_http_client_config_t http_cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = 45000,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .disable_auto_redirect = true,
        .event_handler = http_event_handler,
        .user_data = &resp_buf,
    };
    esp_http_client_handle_t client = esp_http_client_init(&http_cfg);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_header(client, "X-Device-Token", cfg->device_token);
    esp_http_client_set_post_field(client, req_body, (int)strlen(req_body));

    esp_err_t err = esp_http_client_perform(client);
    int status = esp_http_client_get_status_code(client);
    free(req_body);
    esp_http_client_cleanup(client);

    if (err != ESP_OK || status != 200 || resp_buf.overflow || resp_buf.len == 0) {
        ESP_LOGE(TAG, "Voice turn failed (err=%d status=%d len=%u)", (int)err, status, (unsigned)resp_buf.len);
        free(resp_buf.buf);
        return ESP_FAIL;
    }

    cJSON *resp = cJSON_Parse(resp_buf.buf);
    free(resp_buf.buf);
    if (!resp) {
        ESP_LOGE(TAG, "Failed to parse voice-turn JSON response");
        return ESP_FAIL;
    }

    const cJSON *transcript = cJSON_GetObjectItem(resp, "transcript");
    const cJSON *reply_text = cJSON_GetObjectItem(resp, "assistantReply");
    const cJSON *audio_b64 = cJSON_GetObjectItem(resp, "audioBase64");

    ESP_LOGI(TAG, "STT Transcript: %s", cJSON_IsString(transcript) ? transcript->valuestring : "(none)");
    ESP_LOGI(TAG, "NOVA Reply    : %s", cJSON_IsString(reply_text) ? reply_text->valuestring : "(none)");

    if (!cJSON_IsString(audio_b64) || audio_b64->valuestring[0] == '\0') {
        cJSON_Delete(resp);
        return ESP_FAIL;
    }

    size_t b64_in_len = strlen(audio_b64->valuestring);
    size_t wav_cap = (b64_in_len * 3) / 4 + 16;
    uint8_t *wav_out = heap_caps_malloc(wav_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!wav_out) {
        cJSON_Delete(resp);
        return ESP_ERR_NO_MEM;
    }

    size_t wav_len = 0;
    int dec_rc = mbedtls_base64_decode(wav_out, wav_cap, &wav_len,
                                       (const unsigned char *)audio_b64->valuestring, b64_in_len);
    cJSON_Delete(resp);
    if (dec_rc != 0 || wav_len < 44) {
        free(wav_out);
        ESP_LOGE(TAG, "Base64 decode failed (rc=%d wav_len=%u)", dec_rc, (unsigned)wav_len);
        return ESP_FAIL;
    }

    *out_wav_reply = wav_out;
    *out_wav_reply_len = wav_len;
    return ESP_OK;
}

esp_err_t nova_protocol_vision_turn(const nova_runtime_config_t *cfg,
                                    const uint8_t *jpg_in,
                                    size_t jpg_in_len,
                                    const char *mode,
                                    const char *prompt,
                                    uint8_t **out_wav_reply,
                                    size_t *out_wav_reply_len) {
    if (!cfg || cfg->device_token[0] == '\0' || !jpg_in || jpg_in_len == 0 || !out_wav_reply || !out_wav_reply_len) {
        return ESP_ERR_INVALID_ARG;
    }
    *out_wav_reply = NULL;
    *out_wav_reply_len = 0;

    size_t b64_cap = ((jpg_in_len + 2) / 3) * 4 + 16;
    unsigned char *b64 = heap_caps_malloc(b64_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!b64) return ESP_ERR_NO_MEM;
    size_t b64_len = 0;
    if (mbedtls_base64_encode(b64, b64_cap, &b64_len, jpg_in, jpg_in_len) != 0) {
        free(b64);
        return ESP_FAIL;
    }
    b64[b64_len] = '\0';

    cJSON *body = cJSON_CreateObject();
    if (!body) {
        free(b64);
        return ESP_ERR_NO_MEM;
    }
    cJSON_AddStringToObject(body, "imageBase64", (const char *)b64);
    free(b64);
    cJSON_AddStringToObject(body, "mimeType", "image/jpeg");
    cJSON_AddStringToObject(body, "mode", (mode && mode[0] != '\0') ? mode : "describe");
    if (prompt && prompt[0] != '\0') {
        cJSON_AddStringToObject(body, "prompt", prompt);
    }
    cJSON_AddBoolToObject(body, "speakReply", true);

    char *req_body = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    if (!req_body) {
        return ESP_ERR_NO_MEM;
    }

    char url[192];
    snprintf(url, sizeof(url), "%s/robots/vision-analyze", cfg->backend_base_url);

    const size_t resp_cap = 1536 * 1024;
    psram_http_resp_t resp_buf = {
        .buf = heap_caps_calloc(1, resp_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT),
        .len = 0,
        .cap = resp_cap,
        .overflow = false,
    };
    if (!resp_buf.buf) {
        free(req_body);
        return ESP_ERR_NO_MEM;
    }

    esp_http_client_config_t http_cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = 45000,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .disable_auto_redirect = true,
        .event_handler = http_event_handler,
        .user_data = &resp_buf,
    };
    esp_http_client_handle_t client = esp_http_client_init(&http_cfg);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_header(client, "X-Device-Token", cfg->device_token);
    esp_http_client_set_post_field(client, req_body, (int)strlen(req_body));

    esp_err_t err = esp_http_client_perform(client);
    int status = esp_http_client_get_status_code(client);
    free(req_body);
    esp_http_client_cleanup(client);

    if (err != ESP_OK || status != 200 || resp_buf.overflow || resp_buf.len == 0) {
        ESP_LOGE(TAG, "Vision turn failed (err=%d status=%d len=%u body=%.200s)",
                 (int)err, status, (unsigned)resp_buf.len,
                 (resp_buf.buf && resp_buf.len > 0) ? resp_buf.buf : "");
        free(resp_buf.buf);
        return ESP_FAIL;
    }

    cJSON *resp = cJSON_Parse(resp_buf.buf);
    free(resp_buf.buf);
    if (!resp) {
        ESP_LOGE(TAG, "Failed to parse vision-analyze JSON response");
        return ESP_FAIL;
    }

    const cJSON *summary = cJSON_GetObjectItem(resp, "summary");
    const cJSON *extracted = cJSON_GetObjectItem(resp, "extractedText");
    const cJSON *audio_b64 = cJSON_GetObjectItem(resp, "audioBase64");

    ESP_LOGI(TAG, "Vision Summary: %s", cJSON_IsString(summary) ? summary->valuestring : "(none)");
    if (cJSON_IsString(extracted) && extracted->valuestring[0] != '\0') {
        ESP_LOGI(TAG, "Vision OCR    : %s", extracted->valuestring);
    }

    if (!cJSON_IsString(audio_b64) || audio_b64->valuestring[0] == '\0') {
        cJSON_Delete(resp);
        return ESP_OK;
    }

    size_t b64_in_len = strlen(audio_b64->valuestring);
    size_t wav_cap = (b64_in_len * 3) / 4 + 16;
    uint8_t *wav_out = heap_caps_malloc(wav_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!wav_out) {
        cJSON_Delete(resp);
        return ESP_ERR_NO_MEM;
    }

    size_t wav_len = 0;
    int dec_rc = mbedtls_base64_decode(wav_out, wav_cap, &wav_len,
                                       (const unsigned char *)audio_b64->valuestring, b64_in_len);
    cJSON_Delete(resp);
    if (dec_rc != 0 || wav_len < 44) {
        free(wav_out);
        ESP_LOGE(TAG, "Vision TTS Base64 decode failed (rc=%d wav_len=%u)", dec_rc, (unsigned)wav_len);
        return ESP_FAIL;
    }

    *out_wav_reply = wav_out;
    *out_wav_reply_len = wav_len;
    return ESP_OK;
}

esp_err_t nova_protocol_face_event(const nova_runtime_config_t *cfg,
                                   const uint8_t *jpg_in,
                                   size_t jpg_in_len,
                                   int face_count,
                                   float score,
                                   int box_x,
                                   int box_y,
                                   int box_w,
                                   int box_h,
                                   char *out_recognized_name,
                                   size_t out_name_len) {
    if (out_recognized_name && out_name_len > 0) {
        out_recognized_name[0] = '\0';
    }
    if (!cfg || cfg->device_token[0] == '\0' || !jpg_in || jpg_in_len == 0) {
        return ESP_ERR_INVALID_ARG;
    }

    size_t b64_cap = ((jpg_in_len + 2) / 3) * 4 + 16;
    unsigned char *b64 = heap_caps_malloc(b64_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!b64) return ESP_ERR_NO_MEM;
    size_t b64_len = 0;
    if (mbedtls_base64_encode(b64, b64_cap, &b64_len, jpg_in, jpg_in_len) != 0) {
        free(b64);
        return ESP_FAIL;
    }
    b64[b64_len] = '\0';

    cJSON *body = cJSON_CreateObject();
    if (!body) {
        free(b64);
        return ESP_ERR_NO_MEM;
    }
    cJSON_AddNumberToObject(body, "faceCount", face_count);
    cJSON_AddNumberToObject(body, "score", (double)score);
    cJSON_AddNumberToObject(body, "boxX", box_x);
    cJSON_AddNumberToObject(body, "boxY", box_y);
    cJSON_AddNumberToObject(body, "boxW", box_w);
    cJSON_AddNumberToObject(body, "boxH", box_h);
    cJSON_AddStringToObject(body, "imageBase64", (const char *)b64);
    free(b64);
    cJSON_AddStringToObject(body, "mimeType", "image/jpeg");

    char *req_body = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    if (!req_body) {
        return ESP_ERR_NO_MEM;
    }

    char url[192];
    snprintf(url, sizeof(url), "%s/robots/face-event", cfg->backend_base_url);

    const size_t resp_cap = 16 * 1024;
    psram_http_resp_t resp_buf = {
        .buf = heap_caps_calloc(1, resp_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT),
        .len = 0,
        .cap = resp_cap,
        .overflow = false,
    };
    if (!resp_buf.buf) {
        free(req_body);
        return ESP_ERR_NO_MEM;
    }

    esp_http_client_config_t http_cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = 20000,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .disable_auto_redirect = true,
        .event_handler = http_event_handler,
        .user_data = &resp_buf,
    };
    esp_http_client_handle_t client = esp_http_client_init(&http_cfg);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_header(client, "X-Device-Token", cfg->device_token);
    esp_http_client_set_post_field(client, req_body, (int)strlen(req_body));

    esp_err_t err = esp_http_client_perform(client);
    int status = esp_http_client_get_status_code(client);
    free(req_body);
    esp_http_client_cleanup(client);

    if (err != ESP_OK || (status != 200 && status != 201) || resp_buf.overflow || resp_buf.len == 0) {
        ESP_LOGW(TAG, "Face event failed (err=%d status=%d body=%.160s)",
                 (int)err, status, (resp_buf.buf && resp_buf.len > 0) ? resp_buf.buf : "");
        free(resp_buf.buf);
        return ESP_FAIL;
    }

    cJSON *resp = cJSON_Parse(resp_buf.buf);
    free(resp_buf.buf);
    if (!resp) {
        return ESP_FAIL;
    }

    const cJSON *names = cJSON_GetObjectItem(resp, "recognizedNames");
    const cJSON *summary = cJSON_GetObjectItem(resp, "summary");
    if (cJSON_IsArray(names) && cJSON_GetArraySize(names) > 0) {
        const cJSON *first = cJSON_GetArrayItem(names, 0);
        if (cJSON_IsString(first) && first->valuestring && first->valuestring[0] != '\0') {
            if (out_recognized_name && out_name_len > 0) {
                snprintf(out_recognized_name, out_name_len, "%s", first->valuestring);
            }
            ESP_LOGI(TAG, "FACE_EVENT recognized=%s summary=%s",
                     first->valuestring,
                     cJSON_IsString(summary) ? summary->valuestring : "-");
            cJSON_Delete(resp);
            return ESP_OK;
        }
    }

    ESP_LOGI(TAG, "FACE_EVENT recognized=Unknown summary=%s",
             cJSON_IsString(summary) ? summary->valuestring : "-");
    cJSON_Delete(resp);
    return ESP_OK;
}

void nova_diag_log_resources(const char *phase_label) {
    size_t int_free = heap_caps_get_free_size(MALLOC_CAP_INTERNAL);
    size_t int_min = heap_caps_get_minimum_free_size(MALLOC_CAP_INTERNAL);
    size_t psram_free = heap_caps_get_free_size(MALLOC_CAP_SPIRAM);
    UBaseType_t stack_hwm = uxTaskGetStackHighWaterMark(NULL);
    ESP_LOGI(TAG, "[DIAG %s] internal_free=%u min=%u psram_free=%u stack_hwm=%u",
             phase_label ? phase_label : "-",
             (unsigned)int_free, (unsigned)int_min, (unsigned)psram_free, (unsigned)stack_hwm);
}
