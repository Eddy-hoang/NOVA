#include <inttypes.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "driver/uart.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "esp_mac.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"

#include "nova_audio_io.h"
#include "nova_board_config.h"
#include "nova_config.h"
#include "nova_display.h"
#include "nova_network.h"
#include "nova_state_machine.h"
#include "nova_wav.h"

static const char *TAG = "nova_main";
static nova_runtime_config_t s_cfg;

static void build_hardware_uid(char *out, size_t out_len) {
    uint8_t mac[6] = {0};
    esp_read_mac(mac, ESP_MAC_WIFI_STA);
    snprintf(out, out_len, "nova-esp32s3-%02x%02x%02x%02x%02x%02x",
             mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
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
    size_t max_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * duration_ms / 1000ULL);
    int16_t *pcm = heap_caps_malloc(max_samples * sizeof(int16_t), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!pcm) {
        ESP_LOGE(TAG, "PSRAM alloc failed for mic buffer (%u samples)", (unsigned)max_samples);
        return;
    }

    nova_sm_transition(NOVA_STATE_LISTENING, play_loopback ? "uart_loopback" : "uart_mic_test");
    nova_emotion_render_state(nova_sm_get(), true, false);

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
            nova_sm_transition(NOVA_STATE_SPEAKING, "uart_loopback_play");
            nova_emotion_render_state(nova_sm_get(), false, false);
            esp_err_t perr = nova_speaker_play_pcm16(pcm, recorded);
            ESP_LOGI(TAG, "LOOPBACK_PLAY_RESULT err=%s", esp_err_to_name(perr));
        }
    } else {
        ESP_LOGE(TAG, "MIC_TEST_FAILED err=%s", esp_err_to_name(err));
    }

    free(pcm);
    nova_sm_transition(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE, "mic_test_done");
    nova_emotion_render_state(nova_sm_get(), false, false);
}

static void cmd_talk_turn(uint32_t duration_ms) {
    if (!nova_wifi_is_connected()) {
        ESP_LOGW(TAG, "TALK aborted: Wi-Fi is not connected (run: wifi <ssid> <pass> [backend_url])");
        return;
    }
    if (s_cfg.device_token[0] == '\0') {
        ESP_LOGW(TAG, "TALK aborted: Robot not provisioned (run: pair <pairingCode>)");
        return;
    }

    size_t max_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * duration_ms / 1000ULL);
    size_t wav_cap = NOVA_WAV_HEADER_SIZE + max_samples * sizeof(int16_t);
    uint8_t *wav_buf = heap_caps_malloc(wav_cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!wav_buf) {
        ESP_LOGE(TAG, "PSRAM alloc failed for WAV capture (%u bytes)", (unsigned)wav_cap);
        return;
    }

    nova_sm_transition(NOVA_STATE_LISTENING, "voice_turn_ptt");
    nova_emotion_render_state(nova_sm_get(), true, false);

    size_t recorded = 0;
    float rms = 0.0f;
    int16_t *pcm = (int16_t *)(wav_buf + NOVA_WAV_HEADER_SIZE);
    esp_err_t err = nova_mic_record_pcm16(pcm, max_samples, duration_ms, &recorded, &rms);
    if (err != ESP_OK || recorded == 0) {
        free(wav_buf);
        ESP_LOGE(TAG, "TALK mic capture failed: %s", esp_err_to_name(err));
        nova_sm_transition(NOVA_STATE_ERROR, "mic_error");
        return;
    }

    size_t pcm_bytes = recorded * sizeof(int16_t);
    nova_wav_write_header(wav_buf, NOVA_AUDIO_SAMPLE_RATE_HZ, NOVA_AUDIO_CHANNELS,
                          NOVA_AUDIO_BITS_PER_SAMPLE, (uint32_t)pcm_bytes);

    nova_sm_transition(NOVA_STATE_THINKING, "voice_turn_upload");
    nova_emotion_render_state(nova_sm_get(), false, false);

    uint8_t *reply_wav = NULL;
    size_t reply_len = 0;
    err = nova_protocol_voice_turn(&s_cfg, wav_buf, NOVA_WAV_HEADER_SIZE + pcm_bytes, &reply_wav, &reply_len);
    free(wav_buf);

    if (err == ESP_OK && reply_wav && reply_len > NOVA_WAV_HEADER_SIZE) {
        nova_sm_transition(NOVA_STATE_SPEAKING, "voice_turn_reply");
        nova_emotion_render_state(nova_sm_get(), false, false);
        nova_speaker_play_wav(reply_wav, reply_len);
        free(reply_wav);
    } else {
        free(reply_wav);
        ESP_LOGE(TAG, "TALK request failed (%s)", esp_err_to_name(err));
    }

    nova_sm_transition(nova_wifi_is_connected() ? NOVA_STATE_IDLE : NOVA_STATE_OFFLINE, "voice_turn_done");
    nova_emotion_render_state(nova_sm_get(), false, false);
    nova_diag_log_resources("post_talk");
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
        ESP_LOGI(TAG, "Commands: help | diag | tone [hz] [ms] | mic [ms] | loopback [ms] | vol <0-100> | bright <0-100> | wifi <ssid> <pass> [backend_url] | pair <code> | talk [ms] | factory_reset CONFIRM");
    } else if (strcmp(cmd, "diag") == 0) {
        char uid[40];
        build_hardware_uid(uid, sizeof(uid));
        ESP_LOGI(TAG, "DIAG state=%s wifi=%d provisioned=%d hardwareUid=%s backend=%s vol=%d bright=%d",
                 nova_sm_name(nova_sm_get()),
                 nova_wifi_is_connected() ? 1 : 0,
                 s_cfg.device_token[0] != '\0' ? 1 : 0,
                 uid,
                 s_cfg.backend_base_url,
                 s_cfg.volume,
                 s_cfg.brightness);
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
        s_cfg.volume = v;
        nova_speaker_set_volume(v);
        nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
        ESP_LOGI(TAG, "VOLUME_SET value=%d", s_cfg.volume);
    } else if (strcmp(cmd, "bright") == 0) {
        char *a1 = next_arg(&saveptr);
        if (!a1) {
            ESP_LOGI(TAG, "Current brightness=%d", s_cfg.brightness);
            return;
        }
        int b = atoi(a1);
        if (b < 0) b = 0;
        if (b > 100) b = 100;
        s_cfg.brightness = b;
        nova_display_set_brightness(b);
        nova_config_save_settings(s_cfg.volume, s_cfg.brightness);
        ESP_LOGI(TAG, "BRIGHTNESS_SET value=%d", s_cfg.brightness);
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
        nova_config_load(&s_cfg);
        nova_sm_transition(NOVA_STATE_CONNECTING, "wifi_provisioned");
        nova_wifi_start(s_cfg.wifi_ssid, s_cfg.wifi_password);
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
        esp_err_t err = nova_protocol_provision(s_cfg.backend_base_url, uid, code, "0.1.0", &s_cfg);
        ESP_LOGI(TAG, "PAIR_RESULT err=%s robotId=%s",
                 esp_err_to_name(err),
                 s_cfg.robot_id[0] != '\0' ? s_cfg.robot_id : "(none)");
    } else if (strcmp(cmd, "talk") == 0) {
        char *a1 = next_arg(&saveptr);
        cmd_talk_turn(a1 ? clamp_record_ms(a1) : 4000);
    } else if (strcmp(cmd, "factory_reset") == 0) {
        char *confirm = next_arg(&saveptr);
        if (!confirm || strcmp(confirm, "CONFIRM") != 0) {
            ESP_LOGW(TAG, "Usage: factory_reset CONFIRM");
            return;
        }
        nova_config_factory_reset();
        nova_config_load(&s_cfg);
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

    char line[256];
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
    ESP_LOGI(TAG, "=== NOVA AIoT Robot Firmware v0.1.0 (Phase 4B/4C/4D) ===");
    nova_sm_init();
    nova_diag_log_resources("boot");

    ESP_ERROR_CHECK(nova_config_init());
    nova_config_load(&s_cfg);

    if (nova_display_init() == ESP_OK) {
        nova_display_set_brightness(s_cfg.brightness);
    }
    nova_emotion_render_state(NOVA_STATE_BOOTING, false, false);

    if (nova_mic_init() == ESP_OK) {
        ESP_LOGI(TAG, "INMP441 I2S RX initialized (WS=%d SCK=%d SD=%d)",
                 NOVA_PIN_MIC_WS, NOVA_PIN_MIC_SCK, NOVA_PIN_MIC_SD);
    } else {
        ESP_LOGE(TAG, "INMP441 I2S RX init failed");
    }

    if (nova_speaker_init() == ESP_OK) {
        nova_speaker_set_volume(s_cfg.volume);
        ESP_LOGI(TAG, "MAX98357A I2S TX initialized (DIN=%d BCLK=%d LRC=%d)",
                 NOVA_PIN_SPK_DIN, NOVA_PIN_SPK_BCLK, NOVA_PIN_SPK_LRC);
    } else {
        ESP_LOGE(TAG, "MAX98357A I2S TX init failed");
    }

    nova_sm_transition(NOVA_STATE_CONNECTING, "starting_wifi");
    if (nova_wifi_start(s_cfg.wifi_ssid, s_cfg.wifi_password) != ESP_OK) {
        nova_sm_transition(NOVA_STATE_OFFLINE, "wifi_not_provisioned");
    }
    nova_emotion_render_state(nova_sm_get(), false, false);

    xTaskCreate(nova_console_task, "nova_console", 8192, NULL, 5, NULL);
    nova_diag_log_resources("ready");

    while (1) {
        vTaskDelay(pdMS_TO_TICKS(10000));
        if (nova_wifi_is_connected() && nova_sm_get() == NOVA_STATE_CONNECTING) {
            nova_sm_transition(NOVA_STATE_IDLE, "wifi_connected");
            nova_emotion_render_state(NOVA_STATE_IDLE, false, false);
        }
        nova_diag_log_resources("heartbeat");
    }
}
