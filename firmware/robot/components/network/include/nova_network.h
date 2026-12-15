#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include "esp_err.h"
#include "nova_config.h"

#ifdef __cplusplus
extern "C" {
#endif

/** Start or reconfigure Wi-Fi STA with exponential backoff reconnect. */
esp_err_t nova_wifi_start(const char *ssid, const char *password);
bool nova_wifi_is_connected(void);

/** Provision robot via POST /api/v1/robots/provision using one-time pairingCode. */
esp_err_t nova_protocol_provision(const char *backend_base_url,
                                  const char *hardware_uid,
                                  const char *pairing_code,
                                  const char *firmware_version,
                                  nova_runtime_config_t *in_out_cfg);

/** Upload recorded 16kHz mono WAV to /api/v1/robots/voice-turn via X-Device-Token and decode reply WAV. */
esp_err_t nova_protocol_voice_turn(const nova_runtime_config_t *cfg,
                                   const uint8_t *wav_in,
                                   size_t wav_in_len,
                                   uint8_t **out_wav_reply,
                                   size_t *out_wav_reply_len);

/** Upload JPEG snapshot to /api/v1/robots/vision-analyze via X-Device-Token and decode reply WAV (if present). */
esp_err_t nova_protocol_vision_turn(const nova_runtime_config_t *cfg,
                                    const uint8_t *jpg_in,
                                    size_t jpg_in_len,
                                    const char *mode,
                                    const char *prompt,
                                    uint8_t **out_wav_reply,
                                    size_t *out_wav_reply_len);

/** Upload JPEG snapshot + ESP-WHO detection box to /api/v1/robots/face-event for owner recognition. */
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
                                   size_t out_name_len);

/** Log internal heap, min free heap, PSRAM free bytes, and task stack high-water mark. */
void nova_diag_log_resources(const char *phase_label);

#ifdef __cplusplus
}
#endif
