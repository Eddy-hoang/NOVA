#include "nova_wav.h"

#include <math.h>
#include <string.h>

static uint16_t rd_u16_le(const uint8_t *p) {
    return (uint16_t)((uint16_t)p[0] | ((uint16_t)p[1] << 8));
}

static uint32_t rd_u32_le(const uint8_t *p) {
    return ((uint32_t)p[0]) | ((uint32_t)p[1] << 8) |
           ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

static void wr_u16_le(uint8_t *p, uint16_t v) {
    p[0] = (uint8_t)(v & 0xFF);
    p[1] = (uint8_t)((v >> 8) & 0xFF);
}

static void wr_u32_le(uint8_t *p, uint32_t v) {
    p[0] = (uint8_t)(v & 0xFF);
    p[1] = (uint8_t)((v >> 8) & 0xFF);
    p[2] = (uint8_t)((v >> 16) & 0xFF);
    p[3] = (uint8_t)((v >> 24) & 0xFF);
}

bool nova_wav_parse(const uint8_t *buf, size_t len, nova_wav_info_t *out_info) {
    if (!buf || !out_info || len < NOVA_WAV_HEADER_SIZE) {
        return false;
    }
    if (memcmp(buf, "RIFF", 4) != 0 || memcmp(buf + 8, "WAVE", 4) != 0) {
        return false;
    }

    bool found_fmt = false;
    bool found_data = false;
    memset(out_info, 0, sizeof(*out_info));

    size_t pos = 12;
    while (pos + 8 <= len) {
        const uint8_t *chunk_id = buf + pos;
        uint32_t chunk_size = rd_u32_le(buf + pos + 4);
        size_t payload_pos = pos + 8;
        if (payload_pos > len || chunk_size > (len - payload_pos)) {
            return false;
        }
        if (memcmp(chunk_id, "fmt ", 4) == 0 && chunk_size >= 16) {
            out_info->audio_format = rd_u16_le(buf + payload_pos);
            out_info->num_channels = rd_u16_le(buf + payload_pos + 2);
            out_info->sample_rate = rd_u32_le(buf + payload_pos + 4);
            out_info->bits_per_sample = rd_u16_le(buf + payload_pos + 14);
            found_fmt = true;
        } else if (memcmp(chunk_id, "data", 4) == 0) {
            out_info->data_offset = payload_pos;
            out_info->data_size = chunk_size;
            found_data = true;
            break;
        }
        pos = payload_pos + chunk_size + (chunk_size & 1U);
    }

    if (!found_fmt || !found_data) {
        return false;
    }
    if (out_info->audio_format != 1 || out_info->num_channels != 1 ||
        out_info->bits_per_sample != 16 || out_info->sample_rate != 16000) {
        return false;
    }
    return true;
}

void nova_wav_write_header(uint8_t out_hdr[NOVA_WAV_HEADER_SIZE],
                           uint32_t sample_rate,
                           uint16_t channels,
                           uint16_t bits_per_sample,
                           uint32_t pcm_data_bytes) {
    uint32_t byte_rate = sample_rate * channels * (bits_per_sample / 8);
    uint16_t block_align = (uint16_t)(channels * (bits_per_sample / 8));
    memcpy(out_hdr + 0, "RIFF", 4);
    wr_u32_le(out_hdr + 4, 36 + pcm_data_bytes);
    memcpy(out_hdr + 8, "WAVE", 4);
    memcpy(out_hdr + 12, "fmt ", 4);
    wr_u32_le(out_hdr + 16, 16);
    wr_u16_le(out_hdr + 20, 1); /* PCM */
    wr_u16_le(out_hdr + 22, channels);
    wr_u32_le(out_hdr + 24, sample_rate);
    wr_u32_le(out_hdr + 28, byte_rate);
    wr_u16_le(out_hdr + 32, block_align);
    wr_u16_le(out_hdr + 34, bits_per_sample);
    memcpy(out_hdr + 36, "data", 4);
    wr_u32_le(out_hdr + 40, pcm_data_bytes);
}

size_t nova_pcm_convert_inmp441_32_to_16(const int32_t *src,
                                         size_t sample_count,
                                         int16_t *dst,
                                         int shift_right,
                                         float gain,
                                         bool *out_clipped) {
    if (!src || !dst || sample_count == 0) {
        return 0;
    }
    if (shift_right < 0) {
        shift_right = 14;
    }
    bool clipped = false;
    for (size_t i = 0; i < sample_count; i++) {
        int32_t shifted = src[i] >> shift_right;
        float scaled = (float)shifted * gain;
        if (scaled > 32767.0f) {
            dst[i] = 32767;
            clipped = true;
        } else if (scaled < -32768.0f) {
            dst[i] = -32768;
            clipped = true;
        } else {
            dst[i] = (int16_t)scaled;
        }
    }
    if (out_clipped) {
        *out_clipped = clipped;
    }
    return sample_count;
}

float nova_pcm16_rms(const int16_t *samples, size_t sample_count) {
    if (!samples || sample_count == 0) {
        return 0.0f;
    }
    double sum_sq = 0.0;
    for (size_t i = 0; i < sample_count; i++) {
        double v = (double)samples[i] / 32768.0;
        sum_sq += v * v;
    }
    return (float)sqrt(sum_sq / (double)sample_count);
}
