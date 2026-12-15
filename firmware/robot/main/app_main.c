#include <inttypes.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "cJSON.h"
#include "driver/uart.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "esp_mac.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "sdkconfig.h"

#include "nova_audio_io.h"
#include "nova_board_config.h"
#include "nova_camera.h"
#include "nova_config.h"
#include "nova_display.h"
#include "nova_edge_vision.h"
#include "nova_emotion.h"
#include "nova_input.h"
#include "nova_network.h"
#include "nova_ota.h"
#include "esp_system.h"
#include "esp_timer.h"
#include "nova_state_machine.h"
#include "nova_wav.h"
#include "nova_ws_client.h"

static const char *TAG = "nova_main";
static nova_runtime_config_t s_cfg;
static SemaphoreHandle_t s_cfg_mutex = NULL;
static SemaphoreHandle_t s_audio_mutex = NULL;
static SemaphoreHandle_t s_vision_mutex = NULL;
static TaskHandle_t s_ptt_task_handle = NULL;
static volatile bool s_face_track_enabled = false;
static volatile bool s_face_track_paused = false;
static volatile bool s_sw_ptt_trigger = false;

#define PTT_BIT_SW_TALK  (1U << 0)
#define PTT_BIT_PRESS    (1U << 1)
#define PTT_BIT_RELEASE  (1U << 2)
#define PTT_BIT_LONG     (1U << 3)

static void build_hardware_uid(char *out, size_t out_len) {
    uint8_t mac[6] = {0};
    esp_read_mac(mac, ESP_MAC_WIFI_STA);
    snprintf(out, out_len, "nova-esp32s3-%02x%02x%02x%02x%02x%02x",
             mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
}

static void cfg_snapshot(nova_runtime_config_t *out) {
    if (!out) return;
    if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
        *out = s_cfg;
        if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
    } else {
        *out = s_cfg;
    }
}

static void sync_state_and_display(nova_robot_state_t next_state,
                                   const char *reason,
                                   bool mic_active,
                                   bool cam_active) {
    nova_sm_transition(next_state, reason);
    nova_robot_state_t effective = nova_sm_get();
    nova_emotion_t emotion = nova_emotion_from_robot_state(effective);
    nova_emotion_set(emotion);
    nova_emotion_set_privacy(mic_active, cam_active);
    uint32_t step = nova_emotion_tick();
    (void)nova_display_draw_emotion(emotion, mic_active, cam_active, step);
    if (nova_ws_is_connected()) {
        (void)nova_ws_send_heartbeat(nova_sm_name(effective));
    }
}

static const char *on_ws_state_provider(void *user_ctx) {
    (void)user_ctx;
    return nova_sm_name(nova_sm_get());
}

static bool on_ws_net_ready(void *user_ctx) {
    (void)user_ctx;
    return nova_wifi_is_connected();
}

static void on_ws_conn_changed(bool connected, void *user_ctx) {
    (void)user_ctx;
    ESP_LOGI(TAG, "WebSocket link %s (fsm=%s)",
             connected ? "ONLINE" : "OFFLINE",
             nova_sm_name(nova_sm_get()));
}

static bool on_ws_command(const char *command_id, const char *action, int value, void *user_ctx) {
    (void)user_ctx;
    if (!action) {
        return false;
    }

    int clamped = value;
    if (clamped < 0) clamped = 0;
    if (clamped > 100) clamped = 100;

    if (strcmp(action, "SET_VOLUME") == 0) {
        nova_speaker_set_volume(clamped);
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            s_cfg.volume = clamped;
            (void)nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        ESP_LOGI(TAG, "WS command %s SET_VOLUME(%d) -> SUCCESS",
                 command_id ? command_id : "-", clamped);
        return true;
    }

    if (strcmp(action, "SET_BRIGHTNESS") == 0) {
#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789
        if (!nova_display_is_panel_ready()) {
            ESP_LOGW(TAG, "WS command %s SET_BRIGHTNESS(%d) rejected: ST7789 panel not ready",
                     command_id ? command_id : "-", clamped);
            return false;
        }
        esp_err_t err = nova_display_set_brightness(clamped);
        if (err != ESP_OK) {
            ESP_LOGW(TAG, "WS command %s SET_BRIGHTNESS(%d) failed: %s",
                     command_id ? command_id : "-", clamped, esp_err_to_name(err));
            return false;
        }
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            s_cfg.brightness = clamped;
            (void)nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        ESP_LOGI(TAG, "WS command %s SET_BRIGHTNESS(%d) -> SUCCESS",
                 command_id ? command_id : "-", clamped);
        return true;
#else
        ESP_LOGW(TAG,
                 "WS command %s SET_BRIGHTNESS(%d) rejected: LCD ST7789 driver disabled (CONFIG_NOVA_LCD_ENABLE_ST7789=n)",
                 command_id ? command_id : "-", clamped);
        return false;
#endif
    }

    ESP_LOGW(TAG, "WS command %s unsupported action '%s' -> FAILED",
             command_id ? command_id : "-", action);
    return false;
}

static void notify_chime_task(void *arg) {
    (void)arg;
    if (nova_sm_get() == NOVA_STATE_IDLE) {
        (void)nova_speaker_play_tone(880, 110);
        vTaskDelay(pdMS_TO_TICKS(40));
        (void)nova_speaker_play_tone(1175, 160);
    }
    vTaskDelete(NULL);
}

static void trigger_notify_chime(void) {
    (void)xTaskCreate(notify_chime_task, "nova_chime", 2560, NULL, 3, NULL);
}

static bool on_ws_rich_command(const char *command_id,
                                const char *action,
                                const char *params_json,
                                void *user_ctx) {
    (void)user_ctx;
    if (!action || !params_json) {
        return false;
    }

    cJSON *params = cJSON_Parse(params_json);
    if (!cJSON_IsObject(params)) {
        if (params) cJSON_Delete(params);
        return false;
    }

    if (strcmp(action, "SHOW_POMODORO") == 0) {
        const cJSON *status_item = cJSON_GetObjectItemCaseSensitive(params, "status");
        const cJSON *rem_item = cJSON_GetObjectItemCaseSensitive(params, "remainingSeconds");
        const cJSON *tot_item = cJSON_GetObjectItemCaseSensitive(params, "totalSeconds");
        const cJSON *topic_item = cJSON_GetObjectItemCaseSensitive(params, "topic");
        const char *status = cJSON_IsString(status_item) ? status_item->valuestring : "RUNNING";
        uint32_t rem = cJSON_IsNumber(rem_item) && rem_item->valuedouble >= 0 ? (uint32_t)rem_item->valuedouble : 0U;
        uint32_t tot = cJSON_IsNumber(tot_item) && tot_item->valuedouble > 0 ? (uint32_t)tot_item->valuedouble : 1500U;
        const char *topic = cJSON_IsString(topic_item) ? topic_item->valuestring : "FOCUS";

        if (strcmp(status, "RUNNING") == 0) {
            nova_emotion_set_pomodoro(true, false, rem, tot, topic);
        } else if (strcmp(status, "PAUSED") == 0) {
            nova_emotion_set_pomodoro(true, true, rem, tot, topic);
        } else if (strcmp(status, "COMPLETED") == 0) {
            nova_emotion_set_pomodoro(false, false, 0, tot, topic);
            nova_emotion_set_notification("POMODORO", "FOCUS DONE!", 6000);
            nova_emotion_set(NOVA_EMOTION_HAPPY);
            trigger_notify_chime();
        } else {
            nova_emotion_set_pomodoro(false, false, 0, tot, topic);
        }
        ESP_LOGI(TAG, "WS %s SHOW_POMODORO status=%s rem=%u/%u",
                 command_id ? command_id : "-", status, (unsigned)rem, (unsigned)tot);
        cJSON_Delete(params);
        return true;
    }

    if (strcmp(action, "NOTIFY") == 0) {
        const cJSON *kind_item = cJSON_GetObjectItemCaseSensitive(params, "kind");
        const cJSON *title_item = cJSON_GetObjectItemCaseSensitive(params, "title");
        const cJSON *dur_item = cJSON_GetObjectItemCaseSensitive(params, "durationMs");
        const char *kind = cJSON_IsString(kind_item) ? kind_item->valuestring : "REMINDER";
        const char *title = cJSON_IsString(title_item) ? title_item->valuestring : "Reminder!";
        uint32_t dur = cJSON_IsNumber(dur_item) && dur_item->valuedouble > 0 ? (uint32_t)dur_item->valuedouble : 8000U;

        nova_emotion_set_notification(kind, title, dur);
        nova_emotion_set(NOVA_EMOTION_SURPRISED);
        trigger_notify_chime();
        ESP_LOGI(TAG, "WS %s NOTIFY kind=%s title=%s",
                 command_id ? command_id : "-", kind, title);
        cJSON_Delete(params);
        return true;
    }

    cJSON_Delete(params);
    return false;
}

static esp_err_t start_ws_client_if_provisioned(void) {
    nova_runtime_config_t cfg;
    cfg_snapshot(&cfg);
    if (cfg.backend_base_url[0] == '\0' || cfg.device_token[0] == '\0') {
        ESP_LOGI(TAG, "WebSocket client standby (waiting for backend URL & device_token via 'pair <code>')");
        return ESP_ERR_INVALID_STATE;
    }

    nova_ws_client_config_t ws_cfg = {
        .url = cfg.backend_base_url,
        .device_token = cfg.device_token,
        .ca_cert_pem = NULL,
        .skip_tls_cert_verify = false,
        .heartbeat_interval_ms = 0,
        .connect_timeout_ms = 0,
        .task_stack_size = 0,
        .task_priority = 0,
        .command_cb = on_ws_command,
        .rich_command_cb = on_ws_rich_command,
        .conn_cb = on_ws_conn_changed,
        .state_cb = on_ws_state_provider,
        .net_ready_cb = on_ws_net_ready,
        .user_ctx = NULL,
    };
    esp_err_t err = nova_ws_client_start(&ws_cfg);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "nova_ws_client_start failed: %s", esp_err_to_name(err));
    }
    return err;
}

static void on_camera_privacy_change(bool cam_active, void *user_ctx) {
    (void)user_ctx;
    nova_emotion_state_t cur;
    nova_emotion_get_state(&cur);
    uint32_t step = nova_emotion_tick();
    (void)nova_display_draw_emotion(cur.emotion, cur.mic_active, cam_active, step);
}

static uint32_t clamp_record_ms(const char *arg) {
    int ms = arg ? atoi(arg) : 2000;
    if (ms < 300) ms = 300;
    if (ms > NOVA_AUDIO_MAX_RECORD_SEC * 1000) ms = NOVA_AUDIO_MAX_RECORD_SEC * 1000;
    return (uint32_t)ms;
}

static void compute_peak_and_zero_stats(const int16_t *pcm, size_t count, int32_t *out_peak, size_t *out_nonzero) {
    int32_t peak = 0;
    size_t nonzero = 0;
    for (size_t i = 0; i < count; i++) {
        int32_t v = pcm[i] < 0 ? -(int32_t)pcm[i] : (int32_t)pcm[i];
        if (v > peak) peak = v;
        if (v != 0) nonzero++;
    }
    *out_peak = peak;
    *out_nonzero = nonzero;
}

static void cmd_mic_test(uint32_t duration_ms, bool play_loopback) {
    if (s_audio_mutex && xSemaphoreTake(s_audio_mutex, 0) != pdTRUE) {
        ESP_LOGW(TAG, "Audio busy; skipping mic test");
        return;
    }

    size_t max_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * duration_ms / 1000ULL);
    int16_t *pcm = heap_caps_malloc(max_samples * sizeof(int16_t), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!pcm) {
        ESP_LOGE(TAG, "PSRAM alloc failed for mic buffer (%u samples)", (unsigned)max_samples);
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    sync_state_and_display(NOVA_STATE_LISTENING, play_loopback ? "uart_loopback" : "uart_mic_test", true, false);

    size_t recorded = 0;
    float rms = 0.0f;
    esp_err_t err = nova_mic_record_pcm16(pcm, max_samples, duration_ms, &recorded, &rms);
    if (err == ESP_OK) {
        int32_t peak = 0;
        size_t nonzero = 0;
        compute_peak_and_zero_stats(pcm, recorded, &peak, &nonzero);
        ESP_LOGI(TAG, "MIC_TEST_RESULT duration_ms=%u samples=%u nonzero=%u peak=%d rms=%.5f",
                 (unsigned)duration_ms, (unsigned)recorded, (unsigned)nonzero, (int)peak, rms);

        if (play_loopback && recorded > 0) {
            sync_state_and_display(NOVA_STATE_SPEAKING, "uart_loopback_play", false, false);
            esp_err_t perr = nova_speaker_play_pcm16(pcm, recorded);
            ESP_LOGI(TAG, "LOOPBACK_PLAY_RESULT err=%s", esp_err_to_name(perr));
        }
    } else {
        ESP_LOGE(TAG, "MIC_TEST_FAILED err=%s", esp_err_to_name(err));
    }

    free(pcm);
    sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                           "mic_test_done", false, false);
    if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
}

static void cmd_talk_turn(uint32_t duration_ms) {
    if (s_audio_mutex && xSemaphoreTake(s_audio_mutex, 0) != pdTRUE) {
        ESP_LOGW(TAG, "Audio turn already in progress; ignoring trigger");
        return;
    }

    s_face_track_paused = true;
    bool has_vision_lock = (s_vision_mutex && xSemaphoreTake(s_vision_mutex, pdMS_TO_TICKS(4000)) == pdTRUE);

    nova_runtime_config_t cfg;
    cfg_snapshot(&cfg);

    if (!nova_wifi_is_connected()) {
        ESP_LOGW(TAG, "TALK aborted: Wi-Fi is not connected (run: wifi <ssid> <pass> [backend_url])");
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }
    if (cfg.device_token[0] == '\0') {
        ESP_LOGW(TAG, "TALK aborted: Robot not provisioned (run: pair <pairingCode>)");
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    size_t max_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * duration_ms / 1000ULL);
    size_t wav_cap = NOVA_WAV_HEADER_SIZE + max_samples * sizeof(int16_t);
    uint8_t *wav_buf = heap_caps_malloc(wav_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!wav_buf) {
        ESP_LOGE(TAG, "PSRAM alloc failed for WAV capture (%u bytes)", (unsigned)wav_cap);
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    sync_state_and_display(NOVA_STATE_LISTENING, "voice_turn_ptt", true, false);

    size_t recorded = 0;
    float rms = 0.0f;
    int16_t *pcm = (int16_t *)(wav_buf + NOVA_WAV_HEADER_SIZE);
    esp_err_t err = nova_mic_record_pcm16(pcm, max_samples, duration_ms, &recorded, &rms);
    if (err != ESP_OK || recorded == 0) {
        free(wav_buf);
        ESP_LOGE(TAG, "TALK mic capture failed: %s", esp_err_to_name(err));
        sync_state_and_display(NOVA_STATE_ERROR, "mic_error", false, false);
        sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                               "mic_error_recover", false, false);
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    size_t pcm_bytes = recorded * sizeof(int16_t);
    nova_wav_write_header(wav_buf, NOVA_AUDIO_SAMPLE_RATE_HZ, NOVA_AUDIO_CHANNELS,
                          NOVA_AUDIO_BITS_PER_SAMPLE, (uint32_t)pcm_bytes);

    sync_state_and_display(NOVA_STATE_THINKING, "voice_turn_upload", false, false);

    uint8_t *reply_wav = NULL;
    size_t reply_len = 0;
    err = nova_protocol_voice_turn(&cfg, wav_buf, NOVA_WAV_HEADER_SIZE + pcm_bytes, &reply_wav, &reply_len);
    free(wav_buf);

    if (err == ESP_OK && reply_wav && reply_len > NOVA_WAV_HEADER_SIZE) {
        sync_state_and_display(NOVA_STATE_SPEAKING, "voice_turn_reply", false, false);
        nova_speaker_play_wav(reply_wav, reply_len);
        free(reply_wav);
    } else {
        free(reply_wav);
        ESP_LOGE(TAG, "TALK request failed (%s)", esp_err_to_name(err));
        sync_state_and_display(NOVA_STATE_ERROR, "voice_turn_error", false, false);
    }

    sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                           "voice_turn_done", false, false);
    nova_diag_log_resources("post_talk");
    if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
    s_face_track_paused = false;
    if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
}

static void cmd_see_turn(const char *mode, const char *prompt) {
    if (s_audio_mutex && xSemaphoreTake(s_audio_mutex, 0) != pdTRUE) {
        ESP_LOGW(TAG, "Audio/Vision turn already in progress; ignoring trigger");
        return;
    }

    s_face_track_paused = true;
    bool has_vision_lock = (s_vision_mutex && xSemaphoreTake(s_vision_mutex, pdMS_TO_TICKS(4000)) == pdTRUE);

    nova_runtime_config_t cfg;
    cfg_snapshot(&cfg);

    if (!nova_wifi_is_connected()) {
        ESP_LOGW(TAG, "SEE aborted: Wi-Fi is not connected");
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }
    if (cfg.device_token[0] == '\0') {
        ESP_LOGW(TAG, "SEE aborted: Robot not provisioned (run: pair <code>)");
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    sync_state_and_display(NOVA_STATE_LISTENING, "vision_capture", false, true);

    esp_err_t err = nova_camera_init_mode(NOVA_CAMERA_MODE_JPEG);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "SEE camera init failed: %s", esp_err_to_name(err));
        sync_state_and_display(NOVA_STATE_ERROR, "vision_cam_error", false, false);
        sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                               "vision_recover", false, false);
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    uint8_t *jpg = NULL;
    size_t jpg_len = 0;
    err = nova_camera_capture_jpeg(&jpg, &jpg_len);
    (void)nova_camera_deinit();

    if (err != ESP_OK || !jpg || jpg_len == 0) {
        nova_camera_free_buffer(jpg);
        ESP_LOGE(TAG, "SEE capture failed: %s", esp_err_to_name(err));
        sync_state_and_display(NOVA_STATE_ERROR, "vision_capture_error", false, false);
        sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                               "vision_recover", false, false);
        if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
        return;
    }

    ESP_LOGI(TAG, "SEE captured %u-byte JPEG (%s) -> analyzing via Gemini Vision...",
             (unsigned)jpg_len, nova_camera_sensor_name());
    sync_state_and_display(NOVA_STATE_THINKING, "vision_turn_upload", false, false);

    uint8_t *reply_wav = NULL;
    size_t reply_len = 0;
    err = nova_protocol_vision_turn(&cfg, jpg, jpg_len, mode, prompt, &reply_wav, &reply_len);
    nova_camera_free_buffer(jpg);

    if (err == ESP_OK) {
        if (reply_wav && reply_len > NOVA_WAV_HEADER_SIZE) {
            sync_state_and_display(NOVA_STATE_SPEAKING, "vision_turn_reply", false, false);
            nova_speaker_play_wav(reply_wav, reply_len);
        } else {
            sync_state_and_display(NOVA_STATE_EXECUTING, "vision_turn_text_only", false, false);
            vTaskDelay(pdMS_TO_TICKS(1200));
        }
        free(reply_wav);
    } else {
        free(reply_wav);
        ESP_LOGE(TAG, "SEE vision-analyze failed (%s)", esp_err_to_name(err));
        sync_state_and_display(NOVA_STATE_ERROR, "vision_turn_error", false, false);
    }

    sync_state_and_display(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE,
                           "vision_turn_done", false, false);
    nova_diag_log_resources("post_see");
    if (has_vision_lock) xSemaphoreGive(s_vision_mutex);
    s_face_track_paused = false;
    if (s_audio_mutex) xSemaphoreGive(s_audio_mutex);
}

static void ptt_worker_task(void *arg) {
    (void)arg;
    uint32_t bits = 0;
    bool skip_next_release = false;

    while (1) {
        (void)xTaskNotifyWait(0, 0xFFFFFFFFU, &bits, portMAX_DELAY);

        if (bits & PTT_BIT_SW_TALK) {
            ESP_LOGI(TAG, "Software PTT press -> starting voice turn (4000 ms)");
            cmd_talk_turn(4000);
            continue;
        }

        if (bits & PTT_BIT_LONG) {
            ESP_LOGI(TAG, "Long press trigger -> capturing scene for NOVA Vision");
            cmd_see_turn("describe", "Mô tả ngắn gọn những gì bạn thấy trước mặt bằng tiếng Việt.");
            continue;
        }

        if ((bits & PTT_BIT_RELEASE) && skip_next_release) {
            skip_next_release = false;
            bits &= ~PTT_BIT_RELEASE;
            if ((bits & PTT_BIT_PRESS) == 0) {
                continue;
            }
        }

        if (bits & PTT_BIT_PRESS) {
            if (bits & PTT_BIT_RELEASE) {
                ESP_LOGI(TAG, "Physical PTT tap -> starting voice turn (4000 ms)");
                cmd_talk_turn(4000);
                continue;
            }
            if (!nova_input_is_physical_gpio_enabled()) {
                ESP_LOGI(TAG, "PTT press accepted -> starting voice turn (4000 ms)");
                cmd_talk_turn(4000);
                continue;
            }

            uint32_t follow_bits = 0;
            BaseType_t got = xTaskNotifyWait(
                0,
                PTT_BIT_RELEASE | PTT_BIT_LONG,
                &follow_bits,
                pdMS_TO_TICKS(NOVA_INPUT_LONG_PRESS_MS + 150));

            if (got == pdTRUE && (follow_bits & PTT_BIT_LONG)) {
                skip_next_release = nova_input_is_pressed();
                ESP_LOGI(TAG, "Physical BOOT hold (2s) -> NOVA Vision ('see describe')");
                cmd_see_turn("describe", "Mô tả ngắn gọn những gì bạn thấy trước mặt bằng tiếng Việt.");
            } else {
                ESP_LOGI(TAG, "Physical PTT tap -> starting voice turn (4000 ms)");
                cmd_talk_turn(4000);
            }
        }
    }
}

static void nova_anim_task(void *arg) {
    (void)arg;
    while (1) {
        vTaskDelay(pdMS_TO_TICKS(140));
        if (!nova_display_is_panel_ready()) {
            continue;
        }
        nova_emotion_state_t cur;
        nova_emotion_get_state(&cur);
        uint32_t step = nova_emotion_tick();
        (void)nova_display_draw_emotion(cur.emotion, cur.mic_active, cur.cam_active, step);
    }
}

static void on_input_event(nova_input_event_t event) {
    ESP_LOGI(TAG, "Input event: %s (phys_gpio=%d)",
             nova_input_event_name(event),
             nova_input_is_physical_gpio_enabled() ? 1 : 0);
    if (!s_ptt_task_handle) {
        return;
    }
    if (event == NOVA_INPUT_EVENT_PRESS) {
        uint32_t bit = s_sw_ptt_trigger ? PTT_BIT_SW_TALK : PTT_BIT_PRESS;
        s_sw_ptt_trigger = false;
        (void)xTaskNotify(s_ptt_task_handle, bit, eSetBits);
    } else if (event == NOVA_INPUT_EVENT_RELEASE) {
        (void)xTaskNotify(s_ptt_task_handle, PTT_BIT_RELEASE, eSetBits);
    } else if (event == NOVA_INPUT_EVENT_LONG_PRESS) {
        (void)xTaskNotify(s_ptt_task_handle, PTT_BIT_LONG, eSetBits);
    }
}

static void cmd_cam_capture(void) {
    s_face_track_paused = true;
    if (s_vision_mutex && xSemaphoreTake(s_vision_mutex, pdMS_TO_TICKS(3000)) != pdTRUE) {
        s_face_track_paused = false;
        ESP_LOGW(TAG, "CAM_CAPTURE aborted: camera busy");
        return;
    }

    esp_err_t err = nova_camera_init();
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "CAM_CAPTURE aborted at init: %s", esp_err_to_name(err));
        if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        return;
    }

    uint8_t *jpg = NULL;
    size_t jpg_len = 0;
    err = nova_camera_capture_jpeg(&jpg, &jpg_len);
    if (err == ESP_OK && jpg != NULL) {
        ESP_LOGI(TAG, "CAM_CAPTURE_OK sensor=%s jpeg_bytes=%u",
                 nova_camera_sensor_name(), (unsigned)jpg_len);
    } else {
        ESP_LOGW(TAG, "CAM_CAPTURE failed: %s", esp_err_to_name(err));
    }

    nova_camera_free_buffer(jpg);
    esp_err_t derr = nova_camera_deinit();
    if (derr != ESP_OK) {
        ESP_LOGW(TAG, "CAM_CAPTURE deinit: %s", esp_err_to_name(derr));
    }
    if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
    s_face_track_paused = false;
}

static void report_face_detection_to_backend(const nova_face_result_t *res) {
    if (!res || !res->detected || !nova_wifi_is_connected()) {
        return;
    }
    nova_runtime_config_t cfg;
    cfg_snapshot(&cfg);
    if (cfg.device_token[0] == '\0') {
        return;
    }

    if (nova_camera_init_mode(NOVA_CAMERA_MODE_JPEG) != ESP_OK) {
        ESP_LOGW(TAG, "FACE_EVENT skipped: could not switch camera to JPEG");
        return;
    }

    uint8_t *jpg = NULL;
    size_t jpg_len = 0;
    esp_err_t cap_err = nova_camera_capture_jpeg(&jpg, &jpg_len);
    (void)nova_camera_deinit();

    if (cap_err == ESP_OK && jpg && jpg_len > 0) {
        char owner_name[64] = {0};
        int box_w = res->x2 > res->x1 ? (res->x2 - res->x1) : 0;
        int box_h = res->y2 > res->y1 ? (res->y2 - res->y1) : 0;
        esp_err_t perr = nova_protocol_face_event(
            &cfg, jpg, jpg_len, 1, res->score, res->x1, res->y1, box_w, box_h,
            owner_name, sizeof(owner_name));
        if (perr == ESP_OK) {
            if (owner_name[0] != '\0') {
                ESP_LOGI(TAG, "FACE_RECOGNIZED owner=%s", owner_name);
            } else {
                ESP_LOGI(TAG, "FACE_UNMATCHED (Unknown)");
            }
        }
    } else {
        ESP_LOGW(TAG, "FACE_EVENT JPEG capture failed: %s", esp_err_to_name(cap_err));
    }
    nova_camera_free_buffer(jpg);
}

static void cmd_face_scan(void) {
    s_face_track_paused = true;
    if (s_vision_mutex && xSemaphoreTake(s_vision_mutex, pdMS_TO_TICKS(3000)) != pdTRUE) {
        s_face_track_paused = false;
        ESP_LOGW(TAG, "FACE_SCAN aborted: vision busy");
        return;
    }

    esp_err_t err = nova_edge_vision_init();
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "FACE_SCAN aborted at edge_vision init: %s", esp_err_to_name(err));
        if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        return;
    }

    err = nova_camera_init_mode(NOVA_CAMERA_MODE_RGB565);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "FACE_SCAN aborted at camera init: %s", esp_err_to_name(err));
        if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
        s_face_track_paused = false;
        return;
    }

    uint16_t *rgb = NULL;
    int w = 0;
    int h = 0;
    err = nova_camera_capture_rgb565(&rgb, &w, &h, 3000);
    (void)nova_camera_deinit();

    if (err == ESP_OK && rgb != NULL) {
        nova_face_result_t res;
        err = nova_edge_vision_detect_rgb565(rgb, w, h, &res);
        nova_camera_free_buffer(rgb);
        if (err == ESP_OK) {
            ESP_LOGI(TAG,
                     "FACE_SCAN sensor=%s frame=%dx%d detected=%d score=%.3f box=(%d,%d,%d,%d) gaze=(%d,%d) infer_ms=%lld",
                     nova_camera_sensor_name(),
                     res.frame_w,
                     res.frame_h,
                     res.detected ? 1 : 0,
                     (double)res.score,
                     res.x1,
                     res.y1,
                     res.x2,
                     res.y2,
                     (int)res.gaze_x,
                     (int)res.gaze_y,
                     (long long)res.infer_ms);
            if (res.detected) {
                nova_emotion_set_gaze(res.gaze_x, res.gaze_y);
                nova_emotion_set(NOVA_EMOTION_HAPPY);
                report_face_detection_to_backend(&res);
                vTaskDelay(pdMS_TO_TICKS(1500));
                nova_emotion_set(nova_emotion_from_robot_state(nova_sm_get()));
            }
        } else {
            ESP_LOGW(TAG, "FACE_SCAN detect failed: %s", esp_err_to_name(err));
        }
    } else {
        nova_camera_free_buffer(rgb);
        ESP_LOGW(TAG, "FACE_SCAN capture failed: %s", esp_err_to_name(err));
    }

    nova_diag_log_resources("post_face_scan");
    if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
    s_face_track_paused = false;
}

static void nova_face_track_task(void *arg) {
    (void)arg;
    bool session_open = false;
    bool face_present = false;
    int64_t last_seen_ms = 0;
    int64_t last_greet_ms = 0;
    int64_t greet_until_ms = 0;
    int smooth_x = 0;
    int smooth_y = 0;

    while (1) {
        nova_robot_state_t fsm = nova_sm_get();
        bool state_ok = (fsm == NOVA_STATE_IDLE || fsm == NOVA_STATE_SLEEPING || fsm == NOVA_STATE_EXECUTING);
        bool should_run = s_face_track_enabled && !s_face_track_paused && state_ok;

        if (!should_run) {
            if (session_open) {
                nova_camera_set_privacy_hold(false);
                (void)nova_camera_deinit();
                nova_emotion_set_gaze(0, 0);
                if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
                session_open = false;
                face_present = false;
                greet_until_ms = 0;
                smooth_x = 0;
                smooth_y = 0;
                ESP_LOGI(TAG, "Face tracking paused/stopped (camera closed)");
            }
            vTaskDelay(pdMS_TO_TICKS(250));
            continue;
        }

        if (!session_open) {
            if (s_vision_mutex && xSemaphoreTake(s_vision_mutex, pdMS_TO_TICKS(200)) != pdTRUE) {
                vTaskDelay(pdMS_TO_TICKS(200));
                continue;
            }
            if (nova_edge_vision_init() != ESP_OK || nova_camera_init_mode(NOVA_CAMERA_MODE_RGB565) != ESP_OK) {
                ESP_LOGW(TAG, "Face tracking could not start camera/edge_vision; disabling");
                s_face_track_enabled = false;
                if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
                vTaskDelay(pdMS_TO_TICKS(500));
                continue;
            }
            nova_camera_set_privacy_hold(true);
            session_open = true;
            ESP_LOGI(TAG, "Face tracking active (sensor=%s, 330ms cadence, cam_active=ON)",
                     nova_camera_sensor_name());
        }

        uint16_t *rgb = NULL;
        int w = 0;
        int h = 0;
        if (nova_camera_capture_rgb565(&rgb, &w, &h, 1500) == ESP_OK && rgb != NULL) {
            nova_face_result_t res;
            esp_err_t derr = nova_edge_vision_detect_rgb565(rgb, w, h, &res);
            nova_camera_free_buffer(rgb);

            int64_t now_ms = esp_timer_get_time() / 1000;
            if (derr == ESP_OK && res.detected) {
                smooth_x = (smooth_x * 2 + (int)res.gaze_x) / 3;
                smooth_y = (smooth_y * 2 + (int)res.gaze_y) / 3;
                nova_emotion_set_gaze((int8_t)smooth_x, (int8_t)smooth_y);
                last_seen_ms = now_ms;

                if (!face_present && (now_ms - last_greet_ms) > 15000) {
                    face_present = true;
                    last_greet_ms = now_ms;
                    if (nova_sm_get() == NOVA_STATE_SLEEPING) {
                        nova_sm_transition(NOVA_STATE_IDLE, "face_wake");
                    }
                    nova_emotion_set(NOVA_EMOTION_HAPPY);
                    greet_until_ms = now_ms + 2400;
                    ESP_LOGI(TAG, "Face detected -> greeting (score=%.2f gaze=%d,%d infer_ms=%lld)",
                             (double)res.score, smooth_x, smooth_y, (long long)res.infer_ms);
                    (void)nova_camera_deinit();
                    report_face_detection_to_backend(&res);
                    if (s_face_track_enabled && nova_camera_init_mode(NOVA_CAMERA_MODE_RGB565) != ESP_OK) {
                        ESP_LOGW(TAG, "Face tracking could not restore RGB565 camera; disabling");
                        nova_camera_set_privacy_hold(false);
                        s_face_track_enabled = false;
                        if (s_vision_mutex) xSemaphoreGive(s_vision_mutex);
                        session_open = false;
                    }
                }
            } else {
                if (face_present && (now_ms - last_seen_ms) > 1500) {
                    face_present = false;
                }
                if ((now_ms - last_seen_ms) > 3000 && (smooth_x != 0 || smooth_y != 0)) {
                    smooth_x = 0;
                    smooth_y = 0;
                    nova_emotion_set_gaze(0, 0);
                }
            }

            if (greet_until_ms > 0 && now_ms >= greet_until_ms) {
                greet_until_ms = 0;
                nova_emotion_set(nova_emotion_from_robot_state(nova_sm_get()));
            }
        } else {
            nova_camera_free_buffer(rgb);
        }

        vTaskDelay(pdMS_TO_TICKS(330));
    }
}

static char *next_arg(char **cursor) {
    char *s = *cursor;
    if (!s) return NULL;
    while (*s == ' ' || *s == '\t' || *s == '\r' || *s == '\n') s++;
    if (*s == '\0') {
        *cursor = s;
        return NULL;
    }
    if (*s == '"') {
        s++;
        char *start = s;
        while (*s && *s != '"') s++;
        if (*s == '"') {
            *s = '\0';
            s++;
        }
        *cursor = s;
        return start;
    }
    char *start = s;
    while (*s && *s != ' ' && *s != '\t' && *s != '\r' && *s != '\n') s++;
    if (*s) {
        *s = '\0';
        s++;
    }
    *cursor = s;
    return start;
}

static void handle_console_line(char *line) {
    char *saveptr = line;
    char *cmd = next_arg(&saveptr);
    if (!cmd) {
        return;
    }

    if (strcmp(cmd, "help") == 0) {
        ESP_LOGI(TAG,
                 "Commands: help | diag | tone [hz] [ms] | mic [ms] | loopback [ms] | vol <0-100> | bright <0-100> | "
                 "emotion <name> | cam_capture | face_scan | face_track <on|off> | see [mode] [prompt] | "
                 "ptt [press|release|long] | wifi <ssid> <pass> [backend_url] | pair <code> | talk [ms] | factory_reset CONFIRM");
    } else if (strcmp(cmd, "diag") == 0) {
        char uid[40];
        build_hardware_uid(uid, sizeof(uid));
        nova_runtime_config_t cfg;
        cfg_snapshot(&cfg);
        nova_emotion_state_t em_state;
        nova_emotion_get_state(&em_state);
        ESP_LOGI(TAG,
                 "DIAG state=%s wifi=%d provisioned=%d ws=%d emotion=%s lcd_drv=%d cam_drv=%d "
                 "hardwareUid=%s backend=%s vol=%d bright=%d",
                 nova_sm_name(nova_sm_get()),
                 nova_wifi_is_connected() ? 1 : 0,
                 cfg.device_token[0] != '\0' ? 1 : 0,
                 nova_ws_is_connected() ? 1 : 0,
                 nova_emotion_name(em_state.emotion),
                 nova_display_is_panel_ready() ? 1 : 0,
                 nova_camera_is_initialized() ? 1 : 0,
                 uid,
                 cfg.backend_base_url,
                 cfg.volume,
                 cfg.brightness);
        nova_diag_log_resources("cmd_diag");
    } else if (strcmp(cmd, "tone") == 0) {
        char *a1 = next_arg(&saveptr);
        char *a2 = next_arg(&saveptr);
        int hz = a1 ? atoi(a1) : 440;
        int ms = a2 ? atoi(a2) : 600;
        esp_err_t err = nova_speaker_play_tone(hz, ms);
        ESP_LOGI(TAG, "TONE_RESULT hz=%d ms=%d err=%s", hz, ms, esp_err_to_name(err));
    } else if (strcmp(cmd, "mic") == 0) {
        char *a1 = next_arg(&saveptr);
        cmd_mic_test(clamp_record_ms(a1), false);
    } else if (strcmp(cmd, "loopback") == 0) {
        char *a1 = next_arg(&saveptr);
        cmd_mic_test(clamp_record_ms(a1), true);
    } else if (strcmp(cmd, "vol") == 0) {
        char *a1 = next_arg(&saveptr);
        if (!a1) {
            ESP_LOGI(TAG, "Current volume=%d", nova_speaker_get_volume());
            return;
        }
        int v = atoi(a1);
        if (v < 0) v = 0;
        if (v > 100) v = 100;
        nova_speaker_set_volume(v);
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            s_cfg.volume = v;
            nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        ESP_LOGI(TAG, "VOLUME_SET value=%d", v);
    } else if (strcmp(cmd, "bright") == 0) {
        char *a1 = next_arg(&saveptr);
        if (!a1) {
            nova_runtime_config_t cfg;
            cfg_snapshot(&cfg);
            ESP_LOGI(TAG, "Current brightness=%d (lcd_drv=%d)",
                     cfg.brightness, nova_display_is_panel_ready() ? 1 : 0);
            return;
        }
        int b = atoi(a1);
        if (b < 0) b = 0;
        if (b > 100) b = 100;
        esp_err_t berr = nova_display_set_brightness(b);
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            s_cfg.brightness = b;
            nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        ESP_LOGI(TAG, "BRIGHTNESS_SET value=%d err=%s lcd_drv=%d",
                 b, esp_err_to_name(berr), nova_display_is_panel_ready() ? 1 : 0);
    } else if (strcmp(cmd, "emotion") == 0) {
        char *a1 = next_arg(&saveptr);
        nova_emotion_t em = NOVA_EMOTION_IDLE;
        if (!a1 || !nova_emotion_from_name(a1, &em)) {
            ESP_LOGW(TAG, "Usage: emotion <IDLE|LISTENING|THINKING|SPEAKING|HAPPY|SAD|SURPRISED|SLEEPING|ERROR>");
            return;
        }
        nova_emotion_state_t cur;
        nova_emotion_get_state(&cur);
        nova_emotion_set(em);
        uint32_t step = nova_emotion_tick();
        esp_err_t err = nova_display_draw_emotion(em, cur.mic_active, cur.cam_active, step);
        ESP_LOGI(TAG, "EMOTION_SET emotion=%s fsm=%s err=%s",
                 nova_emotion_name(em),
                 nova_sm_name(nova_sm_get()),
                 esp_err_to_name(err));
    } else if (strcmp(cmd, "cam_capture") == 0) {
        cmd_cam_capture();
    } else if (strcmp(cmd, "face_scan") == 0) {
        cmd_face_scan();
    } else if (strcmp(cmd, "face_track") == 0) {
        char *a1 = next_arg(&saveptr);
        if (!a1 || (strcmp(a1, "on") != 0 && strcmp(a1, "off") != 0)) {
            ESP_LOGW(TAG, "Usage: face_track <on|off> (currently=%s)", s_face_track_enabled ? "ON" : "OFF");
            return;
        }
        s_face_track_enabled = (strcmp(a1, "on") == 0);
        ESP_LOGI(TAG, "FACE_TRACK %s", s_face_track_enabled ? "ON" : "OFF");
    } else if (strcmp(cmd, "see") == 0) {
        char *a1 = next_arg(&saveptr);
        const char *mode = a1 ? a1 : "describe";
        while (*saveptr == ' ' || *saveptr == '\t') saveptr++;
        const char *prompt = (saveptr && *saveptr != '\0')
                                 ? saveptr
                                 : "Mô tả ngắn gọn những gì bạn thấy trước mặt bằng tiếng Việt.";
        cmd_see_turn(mode, prompt);
    } else if (strcmp(cmd, "ptt") == 0) {
        char *a1 = next_arg(&saveptr);
        nova_input_event_t ev = NOVA_INPUT_EVENT_PRESS;
        if (a1) {
            if (strcmp(a1, "press") == 0) {
                ev = NOVA_INPUT_EVENT_PRESS;
            } else if (strcmp(a1, "release") == 0) {
                ev = NOVA_INPUT_EVENT_RELEASE;
            } else if (strcmp(a1, "long") == 0) {
                ev = NOVA_INPUT_EVENT_LONG_PRESS;
            } else {
                ESP_LOGW(TAG, "Usage: ptt [press|release|long]");
                return;
            }
        }
        if (ev == NOVA_INPUT_EVENT_PRESS) {
            s_sw_ptt_trigger = true;
        }
        esp_err_t err = nova_input_trigger_event(ev);
        ESP_LOGI(TAG, "PTT_TRIGGER event=%s err=%s",
                 nova_input_event_name(ev), esp_err_to_name(err));
    } else if (strcmp(cmd, "ota") == 0) {
        char *url = next_arg(&saveptr);
        char *bytes = next_arg(&saveptr);
        char *sha = next_arg(&saveptr);
        char *confirm = next_arg(&saveptr);
        if (!confirm || strcmp(confirm, "CONFIRM") || next_arg(&saveptr)) {
            ESP_LOGW(TAG, "Usage: ota <https_url> <bytes> <sha256> CONFIRM");
            return;
        }
        esp_err_t err = nova_ota_install(url, bytes, sha);
        ESP_LOGI(TAG, "OTA install: %s", esp_err_to_name(err));
        if (err == ESP_OK) esp_restart();
    } else if (strcmp(cmd, "wifi") == 0) {
        char *ssid = next_arg(&saveptr);
        char *pass = next_arg(&saveptr);
        char *url = next_arg(&saveptr);
        if (!ssid || !pass) {
            ESP_LOGW(TAG, "Usage: wifi <ssid> <password> [backend_base_url]");
            return;
        }
        const char *target_pass = strcmp(pass, "-") == 0 ? "" : pass;
        nova_config_save_wifi(ssid, target_pass, url);
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            nova_config_load(&s_cfg);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        nova_runtime_config_t cfg;
        cfg_snapshot(&cfg);
        sync_state_and_display(NOVA_STATE_CONNECTING, "wifi_provisioned", false, false);
        nova_wifi_start(cfg.wifi_ssid, cfg.wifi_password);
        if (cfg.device_token[0] != '\0') {
            (void)start_ws_client_if_provisioned();
        }
    } else if (strcmp(cmd, "pair") == 0) {
        char *code = next_arg(&saveptr);
        if (!code) {
            ESP_LOGW(TAG, "Usage: pair <pairingCode>");
            return;
        }
        if (!nova_wifi_is_connected()) {
            ESP_LOGW(TAG, "PAIR aborted: connect Wi-Fi first");
            return;
        }
        char uid[40];
        build_hardware_uid(uid, sizeof(uid));
        nova_runtime_config_t cfg;
        cfg_snapshot(&cfg);
        esp_err_t err = nova_protocol_provision(cfg.backend_base_url, uid, code, "0.1.0", &cfg);
        if (err == ESP_OK) {
            if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
                s_cfg = cfg;
                if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
            }
            (void)start_ws_client_if_provisioned();
        }
        ESP_LOGI(TAG, "PAIR_RESULT err=%s robotId=%s",
                 esp_err_to_name(err),
                 cfg.robot_id[0] != '\0' ? cfg.robot_id : "(none)");
    } else if (strcmp(cmd, "talk") == 0) {
        char *a1 = next_arg(&saveptr);
        cmd_talk_turn(a1 ? clamp_record_ms(a1) : 4000);
    } else if (strcmp(cmd, "factory_reset") == 0) {
        char *confirm = next_arg(&saveptr);
        if (!confirm || strcmp(confirm, "CONFIRM") != 0) {
            ESP_LOGW(TAG, "Usage: factory_reset CONFIRM");
            return;
        }
        (void)nova_ws_client_stop();
        nova_config_factory_reset();
        if (!s_cfg_mutex || xSemaphoreTake(s_cfg_mutex, pdMS_TO_TICKS(500)) == pdTRUE) {
            nova_config_load(&s_cfg);
            if (s_cfg_mutex) xSemaphoreGive(s_cfg_mutex);
        }
        sync_state_and_display(NOVA_STATE_OFFLINE, "factory_reset", false, false);
        ESP_LOGW(TAG, "FACTORY_RESET_DONE (reboot recommended)");
    } else {
        ESP_LOGW(TAG, "Unknown command '%s'. Type 'help'.", cmd);
    }
}

static void nova_console_task(void *arg) {
    (void)arg;
    if (!uart_is_driver_installed(UART_NUM_0)) {
        esp_err_t err = uart_driver_install(UART_NUM_0, 1024, 0, 0, NULL, 0);
        if (err != ESP_OK) {
            ESP_LOGE(TAG, "UART0 console driver install failed: %s", esp_err_to_name(err));
            vTaskDelete(NULL);
            return;
        }
    }
    ESP_LOGI(TAG, "UART0 interactive console ready (type 'help')");

    char line[768];
    size_t pos = 0;
    uint8_t ch = 0;
    while (1) {
        int n = uart_read_bytes(UART_NUM_0, &ch, 1, pdMS_TO_TICKS(100));
        if (n > 0) {
            if (ch == '\r' || ch == '\n') {
                if (pos > 0) {
                    line[pos] = '\0';
                    handle_console_line(line);
                    pos = 0;
                }
            } else if (ch == '\b' || ch == 0x7F) {
                if (pos > 0) pos--;
            } else if (pos + 1 < sizeof(line) && ch >= 0x20 && ch < 0x7F) {
                line[pos++] = (char)ch;
            }
        }
    }
}

void app_main(void) {
    ESP_LOGI(TAG, "=== NOVA AIoT Robot Firmware v0.1.0 (Phase 4B/4C/4D/4E) ===");
    s_cfg_mutex = xSemaphoreCreateMutex();
    s_audio_mutex = xSemaphoreCreateMutex();
    s_vision_mutex = xSemaphoreCreateMutex();

    nova_sm_init();
    nova_emotion_init();
    nova_camera_set_privacy_cb(on_camera_privacy_change, NULL);
    nova_diag_log_resources("boot");

    ESP_ERROR_CHECK(nova_config_init());
    nova_config_load(&s_cfg);

    if (nova_display_init() == ESP_OK) {
        nova_display_set_brightness(s_cfg.brightness);
        if (nova_display_is_panel_ready()) {
            xTaskCreate(nova_anim_task, "nova_anim", 4096, NULL, 3, NULL);
        }
    }
    sync_state_and_display(NOVA_STATE_BOOTING, "boot_init", false, false);

    bool mic_ready = nova_mic_init() == ESP_OK;
    if (mic_ready) {
        ESP_LOGI(TAG, "INMP441 I2S RX initialized (WS=%d SCK=%d SD=%d)",
                 NOVA_PIN_MIC_WS, NOVA_PIN_MIC_SCK, NOVA_PIN_MIC_SD);
    } else {
        ESP_LOGE(TAG, "INMP441 I2S RX init failed");
    }

    bool speaker_ready = nova_speaker_init() == ESP_OK;
    if (speaker_ready) {
        nova_speaker_set_volume(s_cfg.volume);
        ESP_LOGI(TAG, "MAX98357A I2S TX initialized (DIN=%d BCLK=%d LRC=%d)",
                 NOVA_PIN_SPK_DIN, NOVA_PIN_SPK_BCLK, NOVA_PIN_SPK_LRC);
    } else {
        ESP_LOGE(TAG, "MAX98357A I2S TX init failed");
    }

    xTaskCreate(ptt_worker_task, "nova_ptt", 8192, NULL, 5, &s_ptt_task_handle);
    xTaskCreatePinnedToCore(nova_face_track_task, "nova_face_track", 8192, NULL, 3, NULL, 1);
    if (nova_input_init(NOVA_PIN_PTT_BUTTON, true, on_input_event) != ESP_OK) {
        ESP_LOGW(TAG, "nova_input_init failed; software PTT disabled");
    }

    sync_state_and_display(NOVA_STATE_CONNECTING, "starting_wifi", false, false);
    if (nova_wifi_start(s_cfg.wifi_ssid, s_cfg.wifi_password) != ESP_OK) {
        sync_state_and_display(NOVA_STATE_OFFLINE, "wifi_not_provisioned", false, false);
    }

    (void)start_ws_client_if_provisioned();

    xTaskCreate(nova_console_task, "nova_console", 8192, NULL, 5, NULL);
    nova_diag_log_resources("ready");

    while (1) {
        vTaskDelay(pdMS_TO_TICKS(10000));
        nova_robot_state_t cur_state = nova_sm_get();
        bool wifi_up = nova_wifi_is_connected();
        nova_ota_check_boot(mic_ready && speaker_ready && wifi_up && nova_ws_is_connected());
        if (wifi_up && (cur_state == NOVA_STATE_CONNECTING || cur_state == NOVA_STATE_OFFLINE)) {
            sync_state_and_display(NOVA_STATE_IDLE, "wifi_connected", false, false);
        } else if (!wifi_up && cur_state == NOVA_STATE_IDLE) {
            sync_state_and_display(NOVA_STATE_OFFLINE, "wifi_disconnected", false, false);
        }
        nova_diag_log_resources("heartbeat");
    }
}
