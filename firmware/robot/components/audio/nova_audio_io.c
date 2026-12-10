#include "nova_audio_io.h"
#include "nova_wav.h"
#include "nova_board_config.h"

#include <math.h>
#include <stdlib.h>
#include <string.h>
#include "driver/i2s_std.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

static const char *TAG = "nova_audio";
static i2s_chan_handle_t s_rx_chan = NULL;
static i2s_chan_handle_t s_tx_chan = NULL;
static int s_volume_percent = 70;
static volatile bool s_muted = false;
static volatile bool s_cancel_playback = false;

esp_err_t nova_mic_init(void) {
    if (s_rx_chan != NULL) {
        return ESP_OK;
    }
    i2s_chan_config_t chan_cfg = I2S_CHANNEL_DEFAULT_CONFIG(I2S_NUM_0, I2S_ROLE_MASTER);
    chan_cfg.dma_desc_num = 6;
    chan_cfg.dma_frame_num = 256;
    esp_err_t err = i2s_new_channel(&chan_cfg, NULL, &s_rx_chan);
    if (err != ESP_OK) {
        return err;
    }

    i2s_std_config_t std_cfg = {
        .clk_cfg = I2S_STD_CLK_DEFAULT_CONFIG(NOVA_AUDIO_SAMPLE_RATE_HZ),
        .slot_cfg = I2S_STD_PHILIPS_SLOT_DEFAULT_CONFIG(I2S_DATA_BIT_WIDTH_32BIT, I2S_SLOT_MODE_STEREO),
        .gpio_cfg = {
            .mclk = I2S_GPIO_UNUSED,
            .bclk = NOVA_PIN_MIC_SCK,
            .ws   = NOVA_PIN_MIC_WS,
            .dout = I2S_GPIO_UNUSED,
            .din  = NOVA_PIN_MIC_SD,
            .invert_flags = {false, false, false},
        },
    };
    std_cfg.slot_cfg.slot_mask = I2S_STD_SLOT_BOTH;

    err = i2s_channel_init_std_mode(s_rx_chan, &std_cfg);
    if (err != ESP_OK) {
        i2s_del_channel(s_rx_chan);
        s_rx_chan = NULL;
        return err;
    }
    return i2s_channel_enable(s_rx_chan);
}

typedef struct {
    float prev_x;
    float prev_y;
    double sum_sq;
    float peak;
} dc_block_state_t;

static inline float dc_block_step(dc_block_state_t *st, int32_t raw_i2s_word) {
    float x = (float)(raw_i2s_word >> 8); /* 24-bit signed sample */
    float y = x - st->prev_x + 0.995f * st->prev_y;
    st->prev_x = x;
    st->prev_y = y;
    float ay = y < 0.0f ? -y : y;
    if (ay > st->peak) st->peak = ay;
    st->sum_sq += (double)y * (double)y;
    return y;
}

esp_err_t nova_mic_record_pcm16(int16_t *out_pcm,
                                size_t max_samples,
                                uint32_t duration_ms,
                                size_t *out_recorded_samples,
                                float *out_rms) {
    if (!s_rx_chan || !out_pcm || max_samples == 0) {
        return ESP_ERR_INVALID_STATE;
    }
    size_t target_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * duration_ms / 1000ULL);
    if (target_samples > max_samples) {
        target_samples = max_samples;
    }

    float *left_ac = heap_caps_malloc(target_samples * sizeof(float), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    float *right_ac = heap_caps_malloc(target_samples * sizeof(float), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    const size_t chunk_frames = 256;
    int32_t *dma_buf = heap_caps_malloc(chunk_frames * 2 * sizeof(int32_t), MALLOC_CAP_INTERNAL | MALLOC_CAP_DMA);
    if (!left_ac || !right_ac || !dma_buf) {
        free(left_ac);
        free(right_ac);
        free(dma_buf);
        return ESP_ERR_NO_MEM;
    }

    /* Discard ~100 ms (1600 stereo frames) of INMP441 startup transient */
    const size_t warmup_frames = 1600;
    size_t discarded = 0;
    while (discarded < warmup_frames) {
        size_t need = warmup_frames - discarded;
        if (need > chunk_frames) need = chunk_frames;
        size_t bytes_read = 0;
        esp_err_t err = i2s_channel_read(s_rx_chan, dma_buf, need * 2 * sizeof(int32_t), &bytes_read, pdMS_TO_TICKS(500));
        if (err != ESP_OK) {
            free(left_ac);
            free(right_ac);
            free(dma_buf);
            return err;
        }
        discarded += bytes_read / (2 * sizeof(int32_t));
    }

    dc_block_state_t st_l = {0};
    dc_block_state_t st_r = {0};
    size_t total = 0;
    while (total < target_samples) {
        size_t need = target_samples - total;
        if (need > chunk_frames) need = chunk_frames;
        size_t bytes_read = 0;
        esp_err_t err = i2s_channel_read(s_rx_chan, dma_buf, need * 2 * sizeof(int32_t), &bytes_read, pdMS_TO_TICKS(500));
        if (err != ESP_OK) {
            free(left_ac);
            free(right_ac);
            free(dma_buf);
            return err;
        }
        size_t got_frames = bytes_read / (2 * sizeof(int32_t));
        for (size_t i = 0; i < got_frames && total < target_samples; i++) {
            left_ac[total] = dc_block_step(&st_l, dma_buf[2 * i]);
            right_ac[total] = dc_block_step(&st_r, dma_buf[2 * i + 1]);
            total++;
        }
    }
    free(dma_buf);

    float left_rms_16 = total > 0 ? (float)sqrt(st_l.sum_sq / (double)total) / 256.0f : 0.0f;
    float right_rms_16 = total > 0 ? (float)sqrt(st_r.sum_sq / (double)total) / 256.0f : 0.0f;
    bool use_right = (right_rms_16 > left_rms_16 * 1.2f);
    const float *chosen_ac = use_right ? right_ac : left_ac;
    float chosen_peak_16 = (use_right ? st_r.peak : st_l.peak) / 256.0f;

    float norm_gain = (chosen_peak_16 > 1.0f) ? (22000.0f / chosen_peak_16) : 1.0f;
    if (norm_gain > 16.0f) norm_gain = 16.0f;

    bool any_clipped = false;
    int32_t out_peak = 0;
    for (size_t i = 0; i < total; i++) {
        float s = (chosen_ac[i] / 256.0f) * norm_gain;
        if (s > 32767.0f) {
            out_pcm[i] = 32767;
            any_clipped = true;
        } else if (s < -32768.0f) {
            out_pcm[i] = -32768;
            any_clipped = true;
        } else {
            out_pcm[i] = (int16_t)s;
        }
        int32_t av = out_pcm[i] < 0 ? -(int32_t)out_pcm[i] : (int32_t)out_pcm[i];
        if (av > out_peak) out_peak = av;
    }

    free(left_ac);
    free(right_ac);

    float rms = nova_pcm16_rms(out_pcm, total);
    if (out_recorded_samples) {
        *out_recorded_samples = total;
    }
    if (out_rms) {
        *out_rms = rms;
    }
    ESP_LOGI(TAG,
             "INMP441 stats: chosen=%c L_rms16=%.1f R_rms16=%.1f gain=%.2fx -> samples=%u out_rms=%.4f peak=%d clipped=%d",
             use_right ? 'R' : 'L', left_rms_16, right_rms_16, norm_gain,
             (unsigned)total, rms, (int)out_peak, any_clipped ? 1 : 0);
    return ESP_OK;
}

esp_err_t nova_speaker_init(void) {
    if (s_tx_chan != NULL) {
        return ESP_OK;
    }
    i2s_chan_config_t chan_cfg = I2S_CHANNEL_DEFAULT_CONFIG(I2S_NUM_1, I2S_ROLE_MASTER);
    chan_cfg.dma_desc_num = 6;
    chan_cfg.dma_frame_num = 256;
    chan_cfg.auto_clear = true;
    esp_err_t err = i2s_new_channel(&chan_cfg, &s_tx_chan, NULL);
    if (err != ESP_OK) {
        return err;
    }

    i2s_std_config_t std_cfg = {
        .clk_cfg = I2S_STD_CLK_DEFAULT_CONFIG(NOVA_AUDIO_SAMPLE_RATE_HZ),
        .slot_cfg = I2S_STD_PHILIPS_SLOT_DEFAULT_CONFIG(I2S_DATA_BIT_WIDTH_16BIT, I2S_SLOT_MODE_MONO),
        .gpio_cfg = {
            .mclk = I2S_GPIO_UNUSED,
            .bclk = NOVA_PIN_SPK_BCLK,
            .ws   = NOVA_PIN_SPK_LRC,
            .dout = NOVA_PIN_SPK_DIN,
            .din  = I2S_GPIO_UNUSED,
            .invert_flags = {false, false, false},
        },
    };
    err = i2s_channel_init_std_mode(s_tx_chan, &std_cfg);
    if (err != ESP_OK) {
        i2s_del_channel(s_tx_chan);
        s_tx_chan = NULL;
        return err;
    }
    return i2s_channel_enable(s_tx_chan);
}

void nova_speaker_set_volume(int volume_percent) {
    if (volume_percent < 0) volume_percent = 0;
    if (volume_percent > 100) volume_percent = 100;
    s_volume_percent = volume_percent;
}

int nova_speaker_get_volume(void) {
    return s_volume_percent;
}

void nova_speaker_set_muted(bool muted) {
    s_muted = muted;
}

void nova_speaker_cancel(void) {
    s_cancel_playback = true;
}

esp_err_t nova_speaker_play_pcm16(const int16_t *pcm, size_t total_samples) {
    if (!s_tx_chan || !pcm) {
        return ESP_ERR_INVALID_STATE;
    }
    s_cancel_playback = false;
    const size_t chunk_samples = 256;
    int16_t *tx_buf = heap_caps_malloc(chunk_samples * sizeof(int16_t), MALLOC_CAP_INTERNAL | MALLOC_CAP_DMA);
    if (!tx_buf) {
        return ESP_ERR_NO_MEM;
    }

    size_t offset = 0;
    while (offset < total_samples && !s_cancel_playback) {
        size_t n = total_samples - offset;
        if (n > chunk_samples) {
            n = chunk_samples;
        }
        float scale = s_muted ? 0.0f : ((float)s_volume_percent / 100.0f);
        for (size_t i = 0; i < n; i++) {
            tx_buf[i] = (int16_t)((float)pcm[offset + i] * scale);
        }
        size_t written = 0;
        esp_err_t err = i2s_channel_write(s_tx_chan, tx_buf, n * sizeof(int16_t), &written, pdMS_TO_TICKS(500));
        if (err != ESP_OK) {
            free(tx_buf);
            return err;
        }
        offset += n;
    }
    /* Flush all 6 DMA descriptors with zeros so MAX98357A stops cleanly without looping */
    memset(tx_buf, 0, chunk_samples * sizeof(int16_t));
    for (int z = 0; z < 6; z++) {
        size_t written = 0;
        i2s_channel_write(s_tx_chan, tx_buf, chunk_samples * sizeof(int16_t), &written, pdMS_TO_TICKS(100));
    }
    free(tx_buf);
    return ESP_OK;
}

esp_err_t nova_speaker_play_tone(int freq_hz, int duration_ms) {
    if (!s_tx_chan) {
        return ESP_ERR_INVALID_STATE;
    }
    if (freq_hz < 100) freq_hz = 100;
    if (freq_hz > 4000) freq_hz = 4000;
    if (duration_ms < 50) duration_ms = 50;
    if (duration_ms > 5000) duration_ms = 5000;

    size_t total_samples = (size_t)((uint64_t)NOVA_AUDIO_SAMPLE_RATE_HZ * (uint64_t)duration_ms / 1000ULL);
    int16_t *tone_buf = heap_caps_malloc(total_samples * sizeof(int16_t), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!tone_buf) {
        return ESP_ERR_NO_MEM;
    }
    const double phase_inc = 2.0 * M_PI * (double)freq_hz / (double)NOVA_AUDIO_SAMPLE_RATE_HZ;
    for (size_t i = 0; i < total_samples; i++) {
        /* 30% peak amplitude before volume scaling for speaker safety */
        tone_buf[i] = (int16_t)(9800.0 * sin(phase_inc * (double)i));
    }
    ESP_LOGI(TAG, "Playing %d Hz sine test tone for %d ms (volume=%d%%)", freq_hz, duration_ms, s_volume_percent);
    esp_err_t err = nova_speaker_play_pcm16(tone_buf, total_samples);
    free(tone_buf);
    return err;
}

esp_err_t nova_speaker_play_wav(const uint8_t *wav_bytes, size_t wav_len) {
    if (!s_tx_chan || !wav_bytes) {
        return ESP_ERR_INVALID_STATE;
    }
    nova_wav_info_t info;
    if (!nova_wav_parse(wav_bytes, wav_len, &info)) {
        ESP_LOGE(TAG, "Invalid WAV container (expected 16kHz mono PCM16)");
        return ESP_ERR_INVALID_ARG;
    }
    const int16_t *pcm = (const int16_t *)(wav_bytes + info.data_offset);
    size_t total_samples = info.data_size / sizeof(int16_t);
    return nova_speaker_play_pcm16(pcm, total_samples);
}
