#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include "esp_err.h"

#ifdef __cplusplus
extern "C" {
#endif

/** Initialize INMP441 I2S RX channel (16kHz mono 32-bit slot -> converted to PCM_S16LE). */
esp_err_t nova_mic_init(void);

/** Record bounded PCM_S16LE 16kHz mono audio into caller PSRAM buffer. */
esp_err_t nova_mic_record_pcm16(int16_t *out_pcm,
                                size_t max_samples,
                                uint32_t duration_ms,
                                size_t *out_recorded_samples,
                                float *out_rms);

/** Initialize MAX98357A I2S TX channel (16kHz mono 16-bit PCM). */
esp_err_t nova_speaker_init(void);

/** Set playback volume [0..100] and mute state. */
void nova_speaker_set_volume(int volume_percent);
int nova_speaker_get_volume(void);
void nova_speaker_set_muted(bool muted);
void nova_speaker_cancel(void);

/** Play raw 16kHz mono PCM_S16LE samples via MAX98357A I2S TX. */
esp_err_t nova_speaker_play_pcm16(const int16_t *pcm, size_t total_samples);

/** Generate and play a safe 16kHz mono sine test tone via MAX98357A I2S TX. */
esp_err_t nova_speaker_play_tone(int freq_hz, int duration_ms);

/** Parse RIFF/WAVE header, strip container header, and play raw PCM_S16LE samples. */
esp_err_t nova_speaker_play_wav(const uint8_t *wav_bytes, size_t wav_len);

#ifdef __cplusplus
}
#endif
