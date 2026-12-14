#include <math.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "nova_emotion.h"
#include "nova_state_machine.h"
#include "nova_wav.h"
#include "../main/nova_ota_policy.h"

static int g_tests_run = 0;
static int g_assertions_passed = 0;
static int g_assertions_failed = 0;

#define ASSERT_TRUE(cond) do {                                                \
    if (cond) {                                                               \
        g_assertions_passed++;                                                \
    } else {                                                                  \
        g_assertions_failed++;                                                \
        fprintf(stderr, "FAIL %s:%d: assertion failed: %s\n",                 \
                __FILE__, __LINE__, #cond);                                   \
    }                                                                         \
} while (0)

#define ASSERT_FALSE(cond) ASSERT_TRUE(!(cond))

#define ASSERT_EQ_INT(expected, actual) do {                                  \
    long _exp = (long)(expected);                                             \
    long _act = (long)(actual);                                               \
    if (_exp == _act) {                                                       \
        g_assertions_passed++;                                                \
    } else {                                                                  \
        g_assertions_failed++;                                                \
        fprintf(stderr, "FAIL %s:%d: expected %ld, got %ld (%s)\n",           \
                __FILE__, __LINE__, _exp, _act, #actual);                     \
    }                                                                         \
} while (0)

#define ASSERT_EQ_U32(expected, actual) do {                                  \
    uint32_t _exp = (uint32_t)(expected);                                     \
    uint32_t _act = (uint32_t)(actual);                                       \
    if (_exp == _act) {                                                       \
        g_assertions_passed++;                                                \
    } else {                                                                  \
        g_assertions_failed++;                                                \
        fprintf(stderr, "FAIL %s:%d: expected %u, got %u (%s)\n",             \
                __FILE__, __LINE__, (unsigned)_exp, (unsigned)_act, #actual); \
    }                                                                         \
} while (0)

#define ASSERT_EQ_STR(expected, actual) do {                                  \
    const char *_exp = (expected);                                            \
    const char *_act = (actual);                                              \
    if (_exp && _act && strcmp(_exp, _act) == 0) {                            \
        g_assertions_passed++;                                                \
    } else {                                                                  \
        g_assertions_failed++;                                                \
        fprintf(stderr, "FAIL %s:%d: expected \"%s\", got \"%s\"\n",          \
                __FILE__, __LINE__, _exp ? _exp : "(null)",                   \
                _act ? _act : "(null)");                                      \
    }                                                                         \
} while (0)

#define ASSERT_NEAR_FLOAT(expected, actual, eps) do {                         \
    float _exp = (float)(expected);                                           \
    float _act = (float)(actual);                                             \
    if (fabsf(_exp - _act) <= (float)(eps)) {                                 \
        g_assertions_passed++;                                                \
    } else {                                                                  \
        g_assertions_failed++;                                                \
        fprintf(stderr, "FAIL %s:%d: expected %.6f, got %.6f (eps=%.6f)\n",   \
                __FILE__, __LINE__, (double)_exp, (double)_act, (double)(eps)); \
    }                                                                         \
} while (0)

static void run_test(const char *name, void (*fn)(void)) {
    int prev_fail = g_assertions_failed;
    g_tests_run++;
    fn();
    printf("[%s] %s\n", (g_assertions_failed == prev_fail) ? "PASS" : "FAIL", name);
}

/* ============================================================================
 * 1. Audio / WAV Tests (nova_wav.c)
 * ============================================================================ */

static void test_wav_write_and_parse_roundtrip(void) {
    const uint8_t pcm_payload[8] = {0x00, 0x00, 0x00, 0x04, 0x00, 0xFC, 0xFF, 0x7F};
    uint8_t wav[NOVA_WAV_HEADER_SIZE + sizeof(pcm_payload)];

    nova_wav_write_header(wav, 16000, 1, 16, (uint32_t)sizeof(pcm_payload));
    memcpy(wav + NOVA_WAV_HEADER_SIZE, pcm_payload, sizeof(pcm_payload));

    ASSERT_EQ_INT(0, memcmp(wav + 0, "RIFF", 4));
    ASSERT_EQ_INT(0, memcmp(wav + 8, "WAVE", 4));
    ASSERT_EQ_INT(0, memcmp(wav + 12, "fmt ", 4));
    ASSERT_EQ_INT(0, memcmp(wav + 36, "data", 4));

    nova_wav_info_t info;
    ASSERT_TRUE(nova_wav_parse(wav, sizeof(wav), &info));
    ASSERT_EQ_U32(1, info.audio_format);
    ASSERT_EQ_U32(1, info.num_channels);
    ASSERT_EQ_U32(16000, info.sample_rate);
    ASSERT_EQ_U32(16, info.bits_per_sample);
    ASSERT_EQ_U32(NOVA_WAV_HEADER_SIZE, (uint32_t)info.data_offset);
    ASSERT_EQ_U32((uint32_t)sizeof(pcm_payload), (uint32_t)info.data_size);
    ASSERT_EQ_INT(0, memcmp(wav + info.data_offset, pcm_payload, info.data_size));
}

static void test_wav_parse_skips_non_data_chunks_with_odd_padding(void) {
    /* Build RIFF/WAVE with: fmt (16) + LIST (5 bytes + 1 pad byte) + JUNK (4) + data (4) */
    uint8_t hdr_std[NOVA_WAV_HEADER_SIZE];
    nova_wav_write_header(hdr_std, 16000, 1, 16, 4);

    uint8_t buf[128];
    memset(buf, 0, sizeof(buf));
    /* Copy RIFF..fmt (first 36 bytes) */
    memcpy(buf, hdr_std, 36);
    size_t pos = 36;

    /* Odd-sized LIST chunk (5 bytes payload + 1 byte alignment pad) */
    memcpy(buf + pos, "LIST", 4);
    buf[pos + 4] = 5; buf[pos + 5] = 0; buf[pos + 6] = 0; buf[pos + 7] = 0;
    memcpy(buf + pos + 8, "abcde", 5);
    buf[pos + 13] = 0x00; /* RIFF word-alignment pad */
    pos += 8 + 5 + 1;

    /* JUNK chunk (4 bytes) */
    memcpy(buf + pos, "JUNK", 4);
    buf[pos + 4] = 4; buf[pos + 5] = 0; buf[pos + 6] = 0; buf[pos + 7] = 0;
    memcpy(buf + pos + 8, "1234", 4);
    pos += 8 + 4;

    /* data chunk (4 bytes) */
    memcpy(buf + pos, "data", 4);
    buf[pos + 4] = 4; buf[pos + 5] = 0; buf[pos + 6] = 0; buf[pos + 7] = 0;
    size_t expected_data_off = pos + 8;
    buf[expected_data_off + 0] = 0x11;
    buf[expected_data_off + 1] = 0x22;
    buf[expected_data_off + 2] = 0x33;
    buf[expected_data_off + 3] = 0x44;
    pos += 8 + 4;

    /* Update RIFF chunk size */
    uint32_t riff_sz = (uint32_t)(pos - 8);
    buf[4] = (uint8_t)(riff_sz & 0xFF);
    buf[5] = (uint8_t)((riff_sz >> 8) & 0xFF);
    buf[6] = (uint8_t)((riff_sz >> 16) & 0xFF);
    buf[7] = (uint8_t)((riff_sz >> 24) & 0xFF);

    nova_wav_info_t info;
    ASSERT_TRUE(nova_wav_parse(buf, pos, &info));
    ASSERT_EQ_U32(16000, info.sample_rate);
    ASSERT_EQ_U32(1, info.num_channels);
    ASSERT_EQ_U32(16, info.bits_per_sample);
    ASSERT_EQ_U32((uint32_t)expected_data_off, (uint32_t)info.data_offset);
    ASSERT_EQ_U32(4, (uint32_t)info.data_size);
    ASSERT_EQ_INT(0x11, buf[info.data_offset]);
    ASSERT_EQ_INT(0x44, buf[info.data_offset + 3]);
}

static void test_wav_parse_rejects_invalid_and_truncated(void) {
    uint8_t wav[NOVA_WAV_HEADER_SIZE + 8];
    nova_wav_info_t info;

    /* NULL / too short */
    ASSERT_FALSE(nova_wav_parse(NULL, sizeof(wav), &info));
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), NULL));
    nova_wav_write_header(wav, 16000, 1, 16, 8);
    ASSERT_FALSE(nova_wav_parse(wav, NOVA_WAV_HEADER_SIZE - 1, &info));

    /* Truncated data payload (header says 8 bytes, buffer only has 4) */
    ASSERT_FALSE(nova_wav_parse(wav, NOVA_WAV_HEADER_SIZE + 4, &info));

    /* Bad magic */
    memcpy(wav, "JUNK", 4);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));
    nova_wav_write_header(wav, 16000, 1, 16, 8);
    memcpy(wav + 8, "XXXX", 4);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Bad sample rate (44100 Hz) */
    nova_wav_write_header(wav, 44100, 1, 16, 8);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Bad sample rate (8000 Hz) */
    nova_wav_write_header(wav, 8000, 1, 16, 8);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Bad channel count (stereo) */
    nova_wav_write_header(wav, 16000, 2, 16, 8);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Bad bits per sample (8-bit, 24-bit) */
    nova_wav_write_header(wav, 16000, 1, 8, 8);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));
    nova_wav_write_header(wav, 16000, 1, 24, 8);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Non-PCM audio format (e.g., 3 = IEEE float) */
    nova_wav_write_header(wav, 16000, 1, 16, 8);
    wav[20] = 3;
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));

    /* Missing data chunk (only fmt chunk present) */
    nova_wav_write_header(wav, 16000, 1, 16, 8);
    ASSERT_FALSE(nova_wav_parse(wav, 36, &info));

    /* Missing fmt chunk */
    nova_wav_write_header(wav, 16000, 1, 16, 8);
    memcpy(wav + 12, "JUNK", 4);
    ASSERT_FALSE(nova_wav_parse(wav, sizeof(wav), &info));
}

static void test_inmp441_32_to_16_clamp_and_rms(void) {
    /* Guard on NULL / zero count */
    int16_t dummy[2] = {0};
    int32_t dummy_src[2] = {0};
    ASSERT_EQ_U32(0, (uint32_t)nova_pcm_convert_inmp441_32_to_16(NULL, 2, dummy, 11, 1.0f, NULL));
    ASSERT_EQ_U32(0, (uint32_t)nova_pcm_convert_inmp441_32_to_16(dummy_src, 2, NULL, 11, 1.0f, NULL));
    ASSERT_EQ_U32(0, (uint32_t)nova_pcm_convert_inmp441_32_to_16(dummy_src, 0, dummy, 11, 1.0f, NULL));

    /* Normal conversion without clipping */
    const int32_t normal_in[3] = {0, (1000 << 11), -(1000 << 11)};
    int16_t normal_out[3] = {0};
    bool clipped = true;
    size_t n = nova_pcm_convert_inmp441_32_to_16(normal_in, 3, normal_out, 11, 1.0f, &clipped);
    ASSERT_EQ_U32(3, (uint32_t)n);
    ASSERT_FALSE(clipped);
    ASSERT_EQ_INT(0, normal_out[0]);
    ASSERT_EQ_INT(1000, normal_out[1]);
    ASSERT_EQ_INT(-1000, normal_out[2]);

    /* Saturation / clamp test (with extreme 32-bit values and gain) */
    const int32_t clip_in[5] = {0, (500 << 11), -(500 << 11), (1 << 30), -(1 << 30)};
    int16_t clip_out[5] = {0};
    clipped = false;
    n = nova_pcm_convert_inmp441_32_to_16(clip_in, 5, clip_out, 11, 1.0f, &clipped);
    ASSERT_EQ_U32(5, (uint32_t)n);
    ASSERT_TRUE(clipped);
    ASSERT_EQ_INT(0, clip_out[0]);
    ASSERT_EQ_INT(500, clip_out[1]);
    ASSERT_EQ_INT(-500, clip_out[2]);
    ASSERT_EQ_INT(32767, clip_out[3]);
    ASSERT_EQ_INT(-32768, clip_out[4]);

    /* Gain-induced clamp and negative shift_right fallback (defaults to 14) */
    const int32_t gain_in[2] = {(20000 << 14), -(20000 << 14)};
    int16_t gain_out[2] = {0};
    clipped = false;
    n = nova_pcm_convert_inmp441_32_to_16(gain_in, 2, gain_out, -1, 2.0f, &clipped);
    ASSERT_EQ_U32(2, (uint32_t)n);
    ASSERT_TRUE(clipped);
    ASSERT_EQ_INT(32767, gain_out[0]);
    ASSERT_EQ_INT(-32768, gain_out[1]);

    /* RMS calculation */
    ASSERT_NEAR_FLOAT(0.0f, nova_pcm16_rms(NULL, 4), 1e-6f);
    ASSERT_NEAR_FLOAT(0.0f, nova_pcm16_rms(normal_out, 0), 1e-6f);

    const int16_t silence[4] = {0, 0, 0, 0};
    ASSERT_NEAR_FLOAT(0.0f, nova_pcm16_rms(silence, 4), 1e-6f);

    const int16_t half_scale[4] = {16384, -16384, 16384, -16384};
    ASSERT_NEAR_FLOAT(0.5f, nova_pcm16_rms(half_scale, 4), 1e-5f);

    const int16_t full_scale[2] = {32767, -32767};
    ASSERT_NEAR_FLOAT(32767.0f / 32768.0f, nova_pcm16_rms(full_scale, 2), 1e-5f);
}

/* ============================================================================
 * 2. State Machine Tests (nova_state_machine.c)
 * ============================================================================ */

static void test_state_machine_all_10_states_and_transitions(void) {
    nova_sm_init();
    ASSERT_EQ_INT(NOVA_STATE_BOOTING, nova_sm_get());

    static const struct {
        nova_robot_state_t state;
        const char *name;
    } kAllStates[10] = {
        {NOVA_STATE_BOOTING, "BOOTING"},
        {NOVA_STATE_CONNECTING, "CONNECTING"},
        {NOVA_STATE_IDLE, "IDLE"},
        {NOVA_STATE_LISTENING, "LISTENING"},
        {NOVA_STATE_THINKING, "THINKING"},
        {NOVA_STATE_SPEAKING, "SPEAKING"},
        {NOVA_STATE_EXECUTING, "EXECUTING"},
        {NOVA_STATE_SLEEPING, "SLEEPING"},
        {NOVA_STATE_OFFLINE, "OFFLINE"},
        {NOVA_STATE_ERROR, "ERROR"},
    };

    /* Verify all 10 names, self-transitions, and universal ERROR / OFFLINE transitions */
    for (int i = 0; i < 10; i++) {
        ASSERT_EQ_STR(kAllStates[i].name, nova_sm_name(kAllStates[i].state));
        ASSERT_TRUE(nova_sm_can_transition(kAllStates[i].state, kAllStates[i].state));
        ASSERT_TRUE(nova_sm_can_transition(kAllStates[i].state, NOVA_STATE_ERROR));
        ASSERT_TRUE(nova_sm_can_transition(kAllStates[i].state, NOVA_STATE_OFFLINE));
    }
    ASSERT_EQ_STR("UNKNOWN", nova_sm_name((nova_robot_state_t)99));
    ASSERT_FALSE(nova_sm_can_transition((nova_robot_state_t)99, NOVA_STATE_IDLE));

    /* Explicitly rejected invalid transitions */
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_BOOTING, NOVA_STATE_LISTENING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_BOOTING, NOVA_STATE_SPEAKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_CONNECTING, NOVA_STATE_LISTENING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_IDLE, NOVA_STATE_THINKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_IDLE, NOVA_STATE_SPEAKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_LISTENING, NOVA_STATE_SPEAKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_LISTENING, NOVA_STATE_EXECUTING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_SPEAKING, NOVA_STATE_LISTENING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_SPEAKING, NOVA_STATE_THINKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_EXECUTING, NOVA_STATE_LISTENING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_SLEEPING, NOVA_STATE_THINKING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_OFFLINE, NOVA_STATE_LISTENING));
    ASSERT_FALSE(nova_sm_can_transition(NOVA_STATE_ERROR, NOVA_STATE_LISTENING));

    /* Stateful transition walk touching every single state + rejected attempt preservation */
    ASSERT_FALSE(nova_sm_transition(NOVA_STATE_SPEAKING, "invalid boot jump"));
    ASSERT_EQ_INT(NOVA_STATE_BOOTING, nova_sm_get());

    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_CONNECTING, "wifi up"));
    ASSERT_EQ_INT(NOVA_STATE_CONNECTING, nova_sm_get());

    ASSERT_FALSE(nova_sm_transition(NOVA_STATE_LISTENING, "not idle yet"));
    ASSERT_EQ_INT(NOVA_STATE_CONNECTING, nova_sm_get());

    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_IDLE, "ws connected"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_LISTENING, "ptt press"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_THINKING, "audio sent"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_EXECUTING, "tool call"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_SPEAKING, "tts reply"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_IDLE, "tts done"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_SLEEPING, "idle timeout"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_LISTENING, "wake from sleep"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_OFFLINE, "wifi lost"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_CONNECTING, "reconnect"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_ERROR, "fatal err"));
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_IDLE, "recovered"));
    ASSERT_EQ_INT(NOVA_STATE_IDLE, nova_sm_get());
}

/* ============================================================================
 * 3. Emotion Engine & RGB565 Renderer Tests (nova_emotion.c)
 * ============================================================================ */

static uint64_t fnv1a_pixels(const uint16_t *px, size_t count) {
    uint64_t h = 14695981039346656037ULL;
    for (size_t i = 0; i < count; i++) {
        h ^= (uint64_t)(px[i] & 0xFFU);
        h *= 1099511628211ULL;
        h ^= (uint64_t)((px[i] >> 8) & 0xFFU);
        h *= 1099511628211ULL;
    }
    return h;
}

static void test_emotion_names_mapping_decoupling_and_privacy(void) {
    nova_emotion_init();
    nova_emotion_state_t st;
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(NOVA_EMOTION_IDLE, st.emotion);
    ASSERT_FALSE(st.mic_active);
    ASSERT_FALSE(st.cam_active);
    ASSERT_EQ_U32(0, st.anim_step);
    ASSERT_EQ_INT(9, NOVA_EMOTION_COUNT);

    static const char *kEmotionNames[9] = {
        "IDLE", "LISTENING", "THINKING", "SPEAKING",
        "HAPPY", "SAD", "SURPRISED", "SLEEPING", "ERROR",
    };
    static const char *kLowerNames[9] = {
        "idle", "Listening", "tHiNkInG", "speaking",
        "happy", "sad", "Surprised", "sleeping", "error",
    };
    for (int i = 0; i < NOVA_EMOTION_COUNT; i++) {
        ASSERT_EQ_STR(kEmotionNames[i], nova_emotion_name((nova_emotion_t)i));
        nova_emotion_t parsed = NOVA_EMOTION_ERROR;
        ASSERT_TRUE(nova_emotion_from_name(kLowerNames[i], &parsed));
        ASSERT_EQ_INT(i, parsed);
    }
    ASSERT_EQ_STR("UNKNOWN", nova_emotion_name((nova_emotion_t)99));
    nova_emotion_t bogus = NOVA_EMOTION_IDLE;
    ASSERT_FALSE(nova_emotion_from_name("ANGRY", &bogus));
    ASSERT_FALSE(nova_emotion_from_name(NULL, &bogus));
    ASSERT_FALSE(nova_emotion_from_name("HAPPY", NULL));

    /* Default robot state -> emotion mapping for all 10 FSM states */
    ASSERT_EQ_INT(NOVA_EMOTION_IDLE, nova_emotion_from_robot_state(NOVA_STATE_BOOTING));
    ASSERT_EQ_INT(NOVA_EMOTION_THINKING, nova_emotion_from_robot_state(NOVA_STATE_CONNECTING));
    ASSERT_EQ_INT(NOVA_EMOTION_IDLE, nova_emotion_from_robot_state(NOVA_STATE_IDLE));
    ASSERT_EQ_INT(NOVA_EMOTION_LISTENING, nova_emotion_from_robot_state(NOVA_STATE_LISTENING));
    ASSERT_EQ_INT(NOVA_EMOTION_THINKING, nova_emotion_from_robot_state(NOVA_STATE_THINKING));
    ASSERT_EQ_INT(NOVA_EMOTION_SPEAKING, nova_emotion_from_robot_state(NOVA_STATE_SPEAKING));
    ASSERT_EQ_INT(NOVA_EMOTION_HAPPY, nova_emotion_from_robot_state(NOVA_STATE_EXECUTING));
    ASSERT_EQ_INT(NOVA_EMOTION_SLEEPING, nova_emotion_from_robot_state(NOVA_STATE_SLEEPING));
    ASSERT_EQ_INT(NOVA_EMOTION_SAD, nova_emotion_from_robot_state(NOVA_STATE_OFFLINE));
    ASSERT_EQ_INT(NOVA_EMOTION_ERROR, nova_emotion_from_robot_state(NOVA_STATE_ERROR));

    /* Decoupling: FSM stays IDLE while Emotion is overridden to HAPPY / SURPRISED / SAD */
    nova_sm_init();
    ASSERT_TRUE(nova_sm_transition(NOVA_STATE_IDLE, "ready"));
    nova_emotion_set(NOVA_EMOTION_HAPPY);
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(NOVA_STATE_IDLE, nova_sm_get());
    ASSERT_EQ_INT(NOVA_EMOTION_HAPPY, st.emotion);

    nova_emotion_set(NOVA_EMOTION_SURPRISED);
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(NOVA_STATE_IDLE, nova_sm_get());
    ASSERT_EQ_INT(NOVA_EMOTION_SURPRISED, st.emotion);

    /* Out-of-range emotion clamps safely to IDLE */
    nova_emotion_set((nova_emotion_t)42);
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(NOVA_EMOTION_IDLE, st.emotion);

    /* Independent privacy flags & tick counter */
    nova_emotion_set_privacy(true, false);
    nova_emotion_get_state(&st);
    ASSERT_TRUE(st.mic_active);
    ASSERT_FALSE(st.cam_active);

    nova_emotion_set_cam_active(true);
    nova_emotion_get_state(&st);
    ASSERT_TRUE(st.mic_active);
    ASSERT_TRUE(st.cam_active);

    nova_emotion_set_mic_active(false);
    nova_emotion_get_state(&st);
    ASSERT_FALSE(st.mic_active);
    ASSERT_TRUE(st.cam_active);

    uint32_t t1 = nova_emotion_tick();
    uint32_t t2 = nova_emotion_tick();
    ASSERT_EQ_U32(1, t1);
    ASSERT_EQ_U32(2, t2);
    nova_emotion_get_state(&st);
    ASSERT_EQ_U32(2, st.anim_step);

    nova_emotion_state_t custom = {
        .emotion = NOVA_EMOTION_SAD,
        .mic_active = true,
        .cam_active = false,
        .anim_step = 7,
    };
    nova_emotion_set_state(&custom);
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(NOVA_EMOTION_SAD, st.emotion);
    ASSERT_TRUE(st.mic_active);
    ASSERT_FALSE(st.cam_active);
    ASSERT_EQ_U32(7, st.anim_step);
}

static void test_emotion_render_rgb565_all_9_distinct_non_blank(void) {
    enum { W = 128, H = 128 };
    const size_t px_count = (size_t)W * H;
    uint16_t *frames[NOVA_EMOTION_COUNT];
    uint64_t hashes[NOVA_EMOTION_COUNT];
    const uint16_t bg_px = NOVA_RGB888_TO_RGB565(NOVA_COLOR_BG_HEX);

    /* Error-handling checks */
    nova_emotion_state_t st_err_check = {NOVA_EMOTION_IDLE, false, false, 0, 0, 0};
    uint16_t scratch[64 * 64];
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_frame(NULL, W, H, &st_err_check, false));
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_frame(scratch, W, H, NULL, false));
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_frame(scratch, 63, 64, &st_err_check, false));
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_frame(scratch, 64, 63, &st_err_check, false));
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_band(scratch, 64, 64, 0, 0, &st_err_check, false));
    ASSERT_EQ_INT(ESP_ERR_INVALID_ARG, nova_emotion_render_rgb565_band(scratch, 64, 64, 32, 33, &st_err_check, false));

    for (int i = 0; i < NOVA_EMOTION_COUNT; i++) {
        frames[i] = (uint16_t *)malloc(px_count * sizeof(uint16_t));
        ASSERT_TRUE(frames[i] != NULL);
        memset(frames[i], 0, px_count * sizeof(uint16_t));

        nova_emotion_state_t st = {
            .emotion = (nova_emotion_t)i,
            .mic_active = false,
            .cam_active = false,
            .anim_step = 0,
        };
        esp_err_t rc = nova_emotion_render_rgb565_frame(frames[i], W, H, &st, false);
        ASSERT_EQ_INT(ESP_OK, rc);

        /* Verify frame is non-blank (must have substantial non-background pixels) */
        size_t non_bg = 0;
        for (size_t p = 0; p < px_count; p++) {
            if (frames[i][p] != bg_px) {
                non_bg++;
            }
        }
        ASSERT_TRUE(non_bg > 200);
        hashes[i] = fnv1a_pixels(frames[i], px_count);
    }

    /* Verify every pair among the 9 expressions produces a distinct framebuffer */
    for (int i = 0; i < NOVA_EMOTION_COUNT; i++) {
        for (int j = i + 1; j < NOVA_EMOTION_COUNT; j++) {
            bool differs = (hashes[i] != hashes[j]) ||
                           (memcmp(frames[i], frames[j], px_count * sizeof(uint16_t)) != 0);
            ASSERT_TRUE(differs);
        }
    }

    /* Verify single-band full-height render matches full-frame rendering pixel-for-pixel. */
    uint16_t *banded = (uint16_t *)malloc(px_count * sizeof(uint16_t));
    ASSERT_TRUE(banded != NULL);
    nova_emotion_state_t st_band = {NOVA_EMOTION_HAPPY, true, false, 1, 0, 0};
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(frames[0], W, H, &st_band, false));
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_band(banded, W, H, 0, H, &st_band, false));
    ASSERT_EQ_INT(0, memcmp(frames[0], banded, px_count * sizeof(uint16_t)));

    /* Verify privacy flags visibly alter rendered pixels */
    nova_emotion_state_t st_no_priv = {NOVA_EMOTION_IDLE, false, false, 0, 0, 0};
    nova_emotion_state_t st_mic_priv = {NOVA_EMOTION_IDLE, true, false, 0, 0, 0};
    nova_emotion_state_t st_cam_priv = {NOVA_EMOTION_IDLE, false, true, 0, 0, 0};
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(frames[0], W, H, &st_no_priv, false));
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(frames[1], W, H, &st_mic_priv, false));
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(frames[2], W, H, &st_cam_priv, false));
    ASSERT_TRUE(memcmp(frames[0], frames[1], px_count * sizeof(uint16_t)) != 0);
    ASSERT_TRUE(memcmp(frames[0], frames[2], px_count * sizeof(uint16_t)) != 0);
    ASSERT_TRUE(memcmp(frames[1], frames[2], px_count * sizeof(uint16_t)) != 0);

    /* Verify byte-swapped SPI output matches byte-swapped native pixels */
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(frames[3], W, H, &st_no_priv, true));
    bool all_swapped = true;
    for (size_t p = 0; p < px_count; p++) {
        uint16_t expected_swap = (uint16_t)((frames[0][p] >> 8) | (frames[0][p] << 8));
        if (frames[3][p] != expected_swap) {
            all_swapped = false;
            break;
        }
    }
    ASSERT_TRUE(all_swapped);

    free(banded);
    for (int i = 0; i < NOVA_EMOTION_COUNT; i++) {
        free(frames[i]);
    }
}

static void test_emotion_render_rgb565_multiband_strip_parity(void) {
    enum { W = 240, H = 240, STRIP_H = 40, CANARY_PX = 16 };
    const size_t full_px = (size_t)W * H;
    const size_t strip_px = (size_t)W * STRIP_H;

    uint16_t *full_fb = (uint16_t *)malloc(full_px * sizeof(uint16_t));
    uint16_t *banded_fb = (uint16_t *)malloc(full_px * sizeof(uint16_t));
    uint16_t *strip_guard = (uint16_t *)malloc((strip_px + 2 * CANARY_PX) * sizeof(uint16_t));
    ASSERT_TRUE(full_fb != NULL);
    ASSERT_TRUE(banded_fb != NULL);
    ASSERT_TRUE(strip_guard != NULL);

    uint16_t *strip_buf = strip_guard + CANARY_PX;

    for (int e = 0; e < NOVA_EMOTION_COUNT; e++) {
        for (int swap = 0; swap <= 1; swap++) {
            nova_emotion_state_t st = {
                .emotion = (nova_emotion_t)e,
                .mic_active = ((e & 1) == 0),
                .cam_active = ((e % 3) == 0),
                .anim_step = (uint32_t)(e * 3 + swap),
            };

            memset(full_fb, 0x5A, full_px * sizeof(uint16_t));
            memset(banded_fb, 0xA5, full_px * sizeof(uint16_t));

            ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(full_fb, W, H, &st, swap != 0));

            for (uint16_t y = 0; y < H; y += STRIP_H) {
                for (size_t k = 0; k < CANARY_PX; k++) {
                    strip_guard[k] = 0xBEEF;
                    strip_guard[CANARY_PX + strip_px + k] = 0xCAFE;
                }
                memset(strip_buf, 0x3C, strip_px * sizeof(uint16_t));

                ASSERT_EQ_INT(ESP_OK,
                              nova_emotion_render_rgb565_band(strip_buf, W, H, y, STRIP_H, &st, swap != 0));

                for (size_t k = 0; k < CANARY_PX; k++) {
                    ASSERT_EQ_U32(0xBEEF, strip_guard[k]);
                    ASSERT_EQ_U32(0xCAFE, strip_guard[CANARY_PX + strip_px + k]);
                }

                memcpy(banded_fb + (size_t)y * W, strip_buf, strip_px * sizeof(uint16_t));
            }

            ASSERT_EQ_INT(0, memcmp(full_fb, banded_fb, full_px * sizeof(uint16_t)));
        }
    }

    free(strip_guard);
    free(banded_fb);
    free(full_fb);
}

static void test_emotion_gaze_clamping_and_render_shift(void) {
    nova_emotion_init();
    nova_emotion_set_gaze((int8_t)-127, (int8_t)127);
    nova_emotion_state_t st;
    nova_emotion_get_state(&st);
    ASSERT_EQ_INT(-100, st.gaze_x);
    ASSERT_EQ_INT(100, st.gaze_y);

    enum { W = 240, H = 240 };
    const size_t px_count = (size_t)W * H;
    uint16_t *left_fb = (uint16_t *)malloc(px_count * sizeof(uint16_t));
    uint16_t *right_fb = (uint16_t *)malloc(px_count * sizeof(uint16_t));
    uint16_t *banded_fb = (uint16_t *)malloc(px_count * sizeof(uint16_t));
    ASSERT_TRUE(left_fb != NULL);
    ASSERT_TRUE(right_fb != NULL);
    ASSERT_TRUE(banded_fb != NULL);

    nova_emotion_state_t st_left = {NOVA_EMOTION_IDLE, false, true, 1, -100, 0};
    nova_emotion_state_t st_right = {NOVA_EMOTION_IDLE, false, true, 1, 100, 0};
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(left_fb, W, H, &st_left, false));
    ASSERT_EQ_INT(ESP_OK, nova_emotion_render_rgb565_frame(right_fb, W, H, &st_right, false));
    ASSERT_TRUE(memcmp(left_fb, right_fb, px_count * sizeof(uint16_t)) != 0);

    for (uint16_t y = 0; y < H; y += 40) {
        ASSERT_EQ_INT(ESP_OK,
                      nova_emotion_render_rgb565_band(banded_fb + (size_t)y * W, W, H, y, 40, &st_right, false));
    }
    ASSERT_EQ_INT(0, memcmp(right_fb, banded_fb, px_count * sizeof(uint16_t)));

    free(banded_fb);
    free(right_fb);
    free(left_fb);
    nova_emotion_set_gaze(0, 0);
}

static void test_ota_pending_boot(void) {
    ASSERT_EQ_INT(NOVA_OTA_WAIT, nova_ota_decide(false, false, 90000000));
    ASSERT_EQ_INT(NOVA_OTA_WAIT, nova_ota_decide(false, true, 10000000));
    ASSERT_EQ_INT(NOVA_OTA_WAIT, nova_ota_decide(true, false, 89999999));
    ASSERT_EQ_INT(NOVA_OTA_ROLLBACK, nova_ota_decide(true, false, 90000000));
    ASSERT_EQ_INT(NOVA_OTA_ACCEPT, nova_ota_decide(true, true, 90000000));
}

int main(void) {
    run_test("ota_pending_boot", test_ota_pending_boot);
    run_test("wav_write_and_parse_roundtrip", test_wav_write_and_parse_roundtrip);
    run_test("wav_parse_skips_non_data_chunks_with_odd_padding", test_wav_parse_skips_non_data_chunks_with_odd_padding);
    run_test("wav_parse_rejects_invalid_and_truncated", test_wav_parse_rejects_invalid_and_truncated);
    run_test("inmp441_32_to_16_clamp_and_rms", test_inmp441_32_to_16_clamp_and_rms);
    run_test("state_machine_all_10_states_and_transitions", test_state_machine_all_10_states_and_transitions);
    run_test("emotion_names_mapping_decoupling_and_privacy", test_emotion_names_mapping_decoupling_and_privacy);
    run_test("emotion_render_rgb565_all_9_distinct_non_blank", test_emotion_render_rgb565_all_9_distinct_non_blank);
    run_test("emotion_render_rgb565_multiband_strip_parity", test_emotion_render_rgb565_multiband_strip_parity);
    run_test("emotion_gaze_clamping_and_render_shift", test_emotion_gaze_clamping_and_render_shift);

    printf("[C_UNIT_SUMMARY] tests=%d assertions_passed=%d assertions_failed=%d\n",
           g_tests_run, g_assertions_passed, g_assertions_failed);
    return g_assertions_failed == 0 ? 0 : 1;
}
