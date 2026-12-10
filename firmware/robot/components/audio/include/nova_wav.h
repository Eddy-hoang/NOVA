#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define NOVA_WAV_HEADER_SIZE 44

typedef struct {
    uint16_t audio_format;
    uint16_t num_channels;
    uint32_t sample_rate;
    uint16_t bits_per_sample;
    size_t   data_offset;
    size_t   data_size;
} nova_wav_info_t;

/** Parse RIFF/WAVE container and locate raw PCM data chunk (never send WAV header to I2S). */
bool nova_wav_parse(const uint8_t *buf, size_t len, nova_wav_info_t *out_info);

/** Write standard 44-byte RIFF/WAVE PCM header into out_hdr[44]. */
void nova_wav_write_header(uint8_t out_hdr[NOVA_WAV_HEADER_SIZE],
                           uint32_t sample_rate,
                           uint16_t channels,
                           uint16_t bits_per_sample,
                           uint32_t pcm_data_bytes);

/** Convert INMP441 32-bit I2S samples (24-bit MSB-aligned) into signed 16-bit PCM with gain & clamp. */
size_t nova_pcm_convert_inmp441_32_to_16(const int32_t *src,
                                         size_t sample_count,
                                         int16_t *dst,
                                         int shift_right,
                                         float gain,
                                         bool *out_clipped);

/** Compute normalized RMS energy [0.0 .. 1.0] for silence detection. */
float nova_pcm16_rms(const int16_t *samples, size_t sample_count);

#ifdef __cplusplus
}
#endif
