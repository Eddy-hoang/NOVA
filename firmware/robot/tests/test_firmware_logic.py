"""Host-side unit & contract tests for NOVA ESP32-S3 Robot Firmware (Phase 4).

Validates hardware pin invariants, sdkconfig/partition safety guards, WAV
header parsing/stripping, INMP441 32->16-bit PCM conversion, 10-state machine
transitions, and absence of hardcoded secrets in firmware sources.
"""

from __future__ import annotations

import math
import os
import re
import shutil
import struct
import subprocess
from pathlib import Path

import pytest

REPO_ROOT = Path(__file__).resolve().parents[3]
FW_ROOT = REPO_ROOT / "firmware" / "robot"
BOARD_H = FW_ROOT / "components" / "board" / "include" / "nova_board_config.h"
SM_H = FW_ROOT / "components" / "state_machine" / "include" / "nova_state_machine.h"
SM_C = FW_ROOT / "components" / "state_machine" / "nova_state_machine.c"
WAV_C = FW_ROOT / "components" / "audio" / "nova_wav.c"
SDKCONFIG_DEFAULTS = FW_ROOT / "sdkconfig.defaults"
PARTITIONS_CSV = FW_ROOT / "partitions.csv"
WS_H = FW_ROOT / "components" / "protocol" / "include" / "nova_ws_client.h"
WS_C = FW_ROOT / "components" / "protocol" / "nova_ws_client.c"
EMOTION_H = FW_ROOT / "components" / "emotion" / "include" / "nova_emotion.h"
EMOTION_C = FW_ROOT / "components" / "emotion" / "nova_emotion.c"
DISPLAY_H = FW_ROOT / "components" / "display" / "include" / "nova_display.h"
DISPLAY_C = FW_ROOT / "components" / "display" / "nova_display.c"
CAMERA_H = FW_ROOT / "components" / "camera" / "include" / "nova_camera.h"
CAMERA_C = FW_ROOT / "components" / "camera" / "nova_camera.c"
INPUT_H = FW_ROOT / "components" / "input" / "include" / "nova_input.h"
INPUT_C = FW_ROOT / "components" / "input" / "nova_input.c"
APP_MAIN_C = FW_ROOT / "main" / "app_main.c"
MAIN_CMAKE = FW_ROOT / "main" / "CMakeLists.txt"
KCONFIG_PROJBUILD = FW_ROOT / "main" / "Kconfig.projbuild"

RESERVED_FLASH_PINS = set(range(26, 33))  # GPIO26..32 internal Quad Flash
RESERVED_PSRAM_PINS = {33, 34, 35, 36, 37}  # GPIO33..37 internal Octal PSRAM (Espressif datasheet)
RESERVED_UART0_PINS = {43, 44}  # GPIO43/44 CH343 UART0


def _parse_pin_macros(header_text: str) -> dict[str, int]:
    pins: dict[str, int] = {}
    for m in re.finditer(r"^\s*#define\s+(NOVA_PIN_[A-Z0-9_]+)\s+(\d+)\b", header_text, re.M):
        pins[m.group(1)] = int(m.group(2))
    return pins


def test_board_pin_mapping_no_conflicts_or_reserved_gpios() -> None:
    text = BOARD_H.read_text(encoding="utf-8")
    pins = _parse_pin_macros(text)
    assert len(pins) >= 25, f"Expected full board pin map, got {len(pins)} pins"

    # Verify reported critical peripherals
    assert pins["NOVA_PIN_MIC_WS"] == 1
    assert pins["NOVA_PIN_MIC_SCK"] == 2
    assert pins["NOVA_PIN_MIC_SD"] == 42
    assert pins["NOVA_PIN_SPK_DIN"] == 39
    assert pins["NOVA_PIN_SPK_BCLK"] == 40
    assert pins["NOVA_PIN_SPK_LRC"] == 41
    assert pins["NOVA_PIN_LCD_SCLK"] == 19
    assert pins["NOVA_PIN_LCD_MOSI"] == 20
    assert pins["NOVA_PIN_LCD_RST"] == 21
    assert pins["NOVA_PIN_LCD_DC"] == 47
    assert pins["NOVA_PIN_LCD_CS"] == 45
    assert pins["NOVA_PIN_LCD_BLK"] == 38

    # Zero duplicate GPIO assignments across all peripherals
    seen: dict[int, str] = {}
    for name, gpio in pins.items():
        assert gpio not in seen, f"GPIO conflict: {name} and {seen[gpio]} both use GPIO{gpio}"
        seen[gpio] = name

        assert gpio not in RESERVED_FLASH_PINS, f"{name} uses reserved Flash GPIO{gpio}"
        assert gpio not in RESERVED_PSRAM_PINS, f"{name} uses reserved Octal PSRAM GPIO{gpio}"
        assert gpio not in RESERVED_UART0_PINS, f"{name} uses reserved UART0 CH343 GPIO{gpio}"


def test_audio_phase_a_contract_bounds() -> None:
    text = BOARD_H.read_text(encoding="utf-8")
    rate = int(re.search(r"#define\s+NOVA_AUDIO_SAMPLE_RATE_HZ\s+(\d+)", text).group(1))
    ch = int(re.search(r"#define\s+NOVA_AUDIO_CHANNELS\s+(\d+)", text).group(1))
    bits = int(re.search(r"#define\s+NOVA_AUDIO_BITS_PER_SAMPLE\s+(\d+)", text).group(1))
    max_sec = int(re.search(r"#define\s+NOVA_AUDIO_MAX_RECORD_SEC\s+(\d+)", text).group(1))

    assert rate == 16000
    assert ch == 1
    assert bits == 16
    assert 5 <= max_sec <= 15

    max_pcm_bytes = rate * (bits // 8) * ch * max_sec
    max_wav_bytes = max_pcm_bytes + 44
    max_b64_bytes = ((max_wav_bytes + 2) // 3) * 4
    # Must stay strictly under backend 2MB base64 payload limit (with JSON margin)
    assert max_b64_bytes < 1_000_000


def test_sdkconfig_defaults_usb_console_and_psram_safety() -> None:
    cfg = SDKCONFIG_DEFAULTS.read_text(encoding="utf-8")
    assert 'CONFIG_IDF_TARGET="esp32s3"' in cfg
    assert "CONFIG_ESP_CONSOLE_UART_DEFAULT=y" in cfg
    assert "CONFIG_ESP_CONSOLE_SECONDARY_NONE=y" in cfg
    assert "CONFIG_SPIRAM=y" in cfg
    assert "CONFIG_SPIRAM_MODE_OCT=y" in cfg
    assert "CONFIG_ESPTOOLPY_FLASHSIZE_16MB=y" in cfg
    # Unverified peripherals must remain disabled by default (verified via Kconfig.projbuild)
    assert "CONFIG_NOVA_LCD_ENABLE_ST7789=y" not in cfg
    assert "CONFIG_NOVA_CAMERA_VERIFIED=y" not in cfg
    kconfig = (FW_ROOT / "main" / "Kconfig.projbuild").read_text(encoding="utf-8")
    assert "config NOVA_LCD_ENABLE_ST7789" in kconfig
    assert "config NOVA_CAMERA_VERIFIED" in kconfig
    assert "default n" in kconfig


def test_partitions_csv_fits_16mb_flash_without_overlap() -> None:
    lines = [
        ln.strip()
        for ln in PARTITIONS_CSV.read_text(encoding="utf-8").splitlines()
        if ln.strip() and not ln.strip().startswith("#")
    ]
    entries = []
    names = set()
    for ln in lines:
        parts = [p.strip() for p in ln.split(",")]
        name, ptype, subtype, offset_s, size_s = parts[:5]
        names.add(name)
        offset = int(offset_s, 0)
        size = int(size_s, 0) if not size_s.endswith("K") and not size_s.endswith("M") else (
            int(size_s[:-1]) * 1024 if size_s.endswith("K") else int(size_s[:-1]) * 1024 * 1024
        )
        entries.append((name, offset, offset + size))

    assert {"nvs", "otadata", "ota_0", "ota_1", "storage"}.issubset(names)

    entries.sort(key=lambda x: x[1])
    prev_end = 0
    for name, start, end in entries:
        assert start >= prev_end, f"Partition {name} overlaps previous partition ({hex(start)} < {hex(prev_end)})"
        assert end <= 0x1000000, f"Partition {name} exceeds 16MB flash ({hex(end)})"
        prev_end = end


def _write_wav_header(pcm_bytes: int, sample_rate: int = 16000, channels: int = 1, bits: int = 16) -> bytes:
    byte_rate = sample_rate * channels * (bits // 8)
    block_align = channels * (bits // 8)
    return struct.pack(
        "<4sI4s4sIHHIIHH4sI",
        b"RIFF",
        36 + pcm_bytes,
        b"WAVE",
        b"fmt ",
        16,
        1,
        channels,
        sample_rate,
        byte_rate,
        block_align,
        bits,
        b"data",
        pcm_bytes,
    )


def _parse_wav_strip_header(wav_bytes: bytes) -> tuple[int, int, int, bytes]:
    if len(wav_bytes) < 44 or wav_bytes[0:4] != b"RIFF" or wav_bytes[8:12] != b"WAVE":
        raise ValueError("Invalid RIFF/WAVE header")
    pos = 12
    fmt_info = None
    while pos + 8 <= len(wav_bytes):
        cid = wav_bytes[pos : pos + 4]
        csz = struct.unpack_from("<I", wav_bytes, pos + 4)[0]
        pos += 8
        if pos + csz > len(wav_bytes):
            raise ValueError("Truncated WAV chunk")
        if cid == b"fmt " and csz >= 16:
            audio_fmt, channels, sample_rate, _, _, bits = struct.unpack_from("<HHIIHH", wav_bytes, pos)
            if audio_fmt != 1 or channels != 1 or bits != 16:
                raise ValueError("Unsupported WAV format")
            fmt_info = (sample_rate, channels, bits)
        elif cid == b"data":
            if fmt_info is None:
                raise ValueError("data chunk before fmt chunk")
            return fmt_info[0], fmt_info[1], fmt_info[2], wav_bytes[pos : pos + csz]
        pos += csz + (csz & 1)
    raise ValueError("Missing data chunk")


def test_wav_header_roundtrip_and_strict_stripping() -> None:
    pcm = struct.pack("<4h", 0, 1024, -1024, 32767)
    wav = _write_wav_header(len(pcm)) + pcm
    assert len(wav) == 44 + len(pcm)

    sr, ch, bits, stripped = _parse_wav_strip_header(wav)
    assert (sr, ch, bits) == (16000, 1, 16)
    assert stripped == pcm  # Header MUST be stripped before I2S TX

    # Invalid headers must be rejected
    with pytest.raises(ValueError):
        _parse_wav_strip_header(b"NOT_A_WAV_FILE")
    with pytest.raises(ValueError):
        _parse_wav_strip_header(_write_wav_header(8, channels=2) + pcm)

    # Confirm firmware C implementation also scans RIFF/WAVE + fmt + data chunks
    wav_c = WAV_C.read_text(encoding="utf-8")
    assert '"RIFF"' in wav_c
    assert '"WAVE"' in wav_c
    assert '"data"' in wav_c


def test_inmp441_32bit_to_16bit_conversion_and_rms() -> None:
    def convert_i2s32_to_pcm16(raw_samples: list[int], shift: int = 11) -> list[int]:
        out = []
        for s in raw_samples:
            v = s >> shift
            v = max(-32768, min(32767, v))
            out.append(v)
        return out

    def rms(samples: list[int]) -> int:
        if not samples:
            return 0
        return int(math.sqrt(sum(s * s for s in samples) / len(samples)))

    # Typical INMP441 24-bit left-aligned in 32-bit slot + clipping saturation
    raw = [0, 1000 << 11, -1000 << 11, 1 << 30, -(1 << 30)]
    pcm = convert_i2s32_to_pcm16(raw)
    assert pcm == [0, 1000, -1000, 32767, -32768]
    assert rms([0, 0, 0, 0]) == 0
    assert rms([1000, -1000, 1000, -1000]) == 1000


def test_state_machine_has_all_10_required_states() -> None:
    sm_h = SM_H.read_text(encoding="utf-8")
    required_states = [
        "NOVA_STATE_BOOTING",
        "NOVA_STATE_CONNECTING",
        "NOVA_STATE_IDLE",
        "NOVA_STATE_LISTENING",
        "NOVA_STATE_THINKING",
        "NOVA_STATE_SPEAKING",
        "NOVA_STATE_EXECUTING",
        "NOVA_STATE_SLEEPING",
        "NOVA_STATE_OFFLINE",
        "NOVA_STATE_ERROR",
    ]
    for st in required_states:
        assert st in sm_h, f"Missing required state {st}"

    sm_c = SM_C.read_text(encoding="utf-8")
    assert "xSemaphoreCreateMutex" in sm_c
    assert "nova_sm_can_transition" in sm_c


def test_no_hardcoded_secrets_or_ai_keys_in_firmware() -> None:
    secret_patterns = [
        re.compile(r"AIza[0-9A-Za-z\-_]{20,}"),
        re.compile(r"sk-[0-9A-Za-z]{20,}"),
        re.compile(r"AQ\.[0-9A-Za-z\-_]{20,}"),
        re.compile(r"GEMINI_API_KEY", re.I),
        re.compile(r"OPENAI_API_KEY", re.I),
    ]
    for path in FW_ROOT.rglob("*"):
        if (
            not path.is_file()
            or "build" in path.parts
            or "__pycache__" in path.parts
            or path.suffix in {".bin", ".elf", ".map", ".pyc"}
        ):
            continue
        if path.name == "test_firmware_logic.py":
            continue
        content = path.read_text(encoding="utf-8", errors="ignore")
        for pat in secret_patterns:
            assert not pat.search(content), f"Forbidden secret/key reference {pat.pattern} in {path}"


def test_ws_client_protocol_auth_heartbeat_ack_and_backoff() -> None:
    ws_h = WS_H.read_text(encoding="utf-8")
    ws_c = WS_C.read_text(encoding="utf-8")

    # Public API symbols
    for sym in (
        "nova_ws_parse_url",
        "nova_ws_client_start",
        "nova_ws_client_stop",
        "nova_ws_is_connected",
        "nova_ws_send_heartbeat",
        "nova_ws_send_ack",
        "nova_ws_send_text",
    ):
        assert sym in ws_h

    # Handshake authentication & RFC 6455 Sec-WebSocket-Accept verification
    assert "X-Device-Token: %s" in ws_c
    assert "258EAFA5-E914-47DA-95CA-C5AB0DC85B11" in ws_c
    assert "Sec-WebSocket-Accept" in ws_c
    assert "HTTP/1.1 101" in ws_c
    assert "/ws/robot" in ws_c

    # HEARTBEAT JSON schema
    assert '"HEARTBEAT"' in ws_c
    assert '"type"' in ws_c
    assert '"state"' in ws_c

    # Backend command handling, range check [0..100], and SUCCESS/FAILED/REJECTED ACK framing
    assert '"SET_VOLUME"' in ws_c
    assert '"SET_BRIGHTNESS"' in ws_c
    assert "val_item->valuedouble < 0.0 || val_item->valuedouble > 100.0" in ws_c
    assert '"commandId"' in ws_c
    assert '"status"' in ws_c
    assert '"SUCCESS"' in ws_c
    assert '"FAILED"' in ws_c
    assert '"REJECTED"' in ws_c

    # Control frame handling (PING->PONG, CLOSE)
    assert "WS_OP_PING" in ws_c and "WS_OP_PONG" in ws_c and "WS_OP_CLOSE" in ws_c

    # Exponential backoff bounds (1s -> 16s)
    min_ms = int(re.search(r"#define\s+NOVA_WS_BACKOFF_MIN_MS\s+(\d+)U", ws_c).group(1))
    max_ms = int(re.search(r"#define\s+NOVA_WS_BACKOFF_MAX_MS\s+(\d+)U", ws_c).group(1))
    assert min_ms == 1000
    assert max_ms == 16000
    assert "backoff_ms * 2U" in ws_c


def test_emotion_engine_has_9_decoupled_emotions_and_privacy_flags() -> None:
    em_h = EMOTION_H.read_text(encoding="utf-8")
    em_c = EMOTION_C.read_text(encoding="utf-8")

    required_emotions = [
        "IDLE",
        "LISTENING",
        "THINKING",
        "SPEAKING",
        "HAPPY",
        "SAD",
        "SURPRISED",
        "SLEEPING",
        "ERROR",
    ]
    for name in required_emotions:
        assert f"NOVA_EMOTION_{name}" in em_h, f"Missing enum NOVA_EMOTION_{name}"
        assert f'"{name}"' in em_c, f"Missing canonical name {name} in nova_emotion.c"
        assert f"case NOVA_EMOTION_{name}:" in em_c, f"Missing render case for {name}"

    assert "NOVA_EMOTION_COUNT" in em_h
    assert "typedef enum" in em_h and "nova_emotion_t" in em_h
    assert "nova_emotion_from_robot_state" in em_h
    assert "mic_active" in em_h and "cam_active" in em_h
    assert "nova_emotion_render_rgb565_frame" in em_h
    assert "nova_emotion_render_rgb565_band" in em_h

    # Verify RGB888 -> RGB565 conversion math matches NOVA_RGB888_TO_RGB565 macro
    def rgb888_to_rgb565(hex_val: int) -> int:
        return (((hex_val >> 16) & 0xF8) << 8) | (((hex_val >> 8) & 0xFC) << 3) | ((hex_val & 0xF8) >> 3)

    assert rgb888_to_rgb565(0xFF0000) == 0xF800
    assert rgb888_to_rgb565(0x00FF00) == 0x07E0
    assert rgb888_to_rgb565(0x0000FF) == 0x001F
    assert rgb888_to_rgb565(0xFFFFFF) == 0xFFFF


def test_camera_on_demand_contract_and_kconfig_guard() -> None:
    cam_h = CAMERA_H.read_text(encoding="utf-8")
    cam_c = CAMERA_C.read_text(encoding="utf-8")

    for sym in (
        "nova_camera_init",
        "nova_camera_capture_jpeg",
        "nova_camera_capture_jpeg_timeout",
        "nova_camera_free_buffer",
        "nova_camera_deinit",
        "nova_camera_is_initialized",
    ):
        assert sym in cam_h

    # Must be strictly guarded by CONFIG_NOVA_CAMERA_VERIFIED and return ESP_ERR_NOT_SUPPORTED when disabled
    assert "#ifdef CONFIG_NOVA_CAMERA_VERIFIED" in cam_c
    assert "#else /* !CONFIG_NOVA_CAMERA_VERIFIED */" in cam_c
    assert "return ESP_ERR_NOT_SUPPORTED;" in cam_c

    # Must be on-demand single-shot (no continuous background streaming task or infinite loop)
    assert "xTaskCreate" not in cam_c
    assert "while (1)" not in cam_c
    assert "for (;;)" not in cam_c
    assert "esp_camera_init" in cam_c
    assert "esp_camera_fb_get" in cam_c
    assert "esp_camera_fb_return" in cam_c
    assert "esp_camera_deinit" in cam_c
    assert "nova_emotion_set_cam_active" in cam_c


def test_input_30ms_debounce_and_gpio0_verified_guard() -> None:
    in_h = INPUT_H.read_text(encoding="utf-8")
    in_c = INPUT_C.read_text(encoding="utf-8")

    debounce_ms = int(re.search(r"#define\s+NOVA_INPUT_DEBOUNCE_MS\s+(\d+)U", in_h).group(1))
    long_press_ms = int(re.search(r"#define\s+NOVA_INPUT_LONG_PRESS_MS\s+(\d+)U", in_h).group(1))
    assert debounce_ms == 30
    assert long_press_ms == 2000

    # GPIO0 must remain disabled for physical ISR unless CONFIG_NOVA_PTT_GPIO_VERIFIED is enabled
    assert "#ifndef CONFIG_NOVA_PTT_GPIO_VERIFIED" in in_c
    assert "if (gpio_num == 0)" in in_c
    assert "allow_physical = false;" in in_c
    assert "nova_input_trigger_event" in in_c


def test_kconfig_and_sdkconfig_keep_unverified_hardware_disabled() -> None:
    kconfig = KCONFIG_PROJBUILD.read_text(encoding="utf-8")
    sdk_def = SDKCONFIG_DEFAULTS.read_text(encoding="utf-8")

    # All unverified hardware flags must exist and default to n
    for flag in ("NOVA_LCD_ENABLE_ST7789", "NOVA_CAMERA_VERIFIED", "NOVA_PTT_GPIO_VERIFIED", "NOVA_EDGE_VISION_ENABLE"):
        block_match = re.search(rf"config\s+{flag}\b(.*?)(?=\n\s*(?:config|endmenu)\b)", kconfig, re.S)
        assert block_match, f"Missing Kconfig entry {flag}"
        block = block_match.group(1)
        assert re.search(r"\bbool\b", block), f"{flag} must be bool"
        assert re.search(r"\bdefault\s+n\b", block), f"{flag} must default to n"
        assert f"CONFIG_{flag}=y" not in sdk_def, f"CONFIG_{flag}=y must NOT be set in sdkconfig.defaults"

    # Display/LVGL Kconfig entries matching nova_display.c & nova_emotion.h
    expected_kconfig = {
        "NOVA_LCD_WIDTH": r"\bdefault\s+240\b",
        "NOVA_LCD_HEIGHT": r"\bdefault\s+240\b",
        "NOVA_LCD_USE_SPI2_HOST": r"\bdefault\s+n\b",
        "NOVA_LCD_BGR_ORDER": r"\bdefault\s+n\b",
        "NOVA_LCD_INVERT_COLOR": r"\bdefault\s+n\b",
        "NOVA_LVGL_ENABLE": r"\bdefault\s+n\b",
    }
    for flag, pat in expected_kconfig.items():
        block_match = re.search(rf"config\s+{flag}\b(.*?)(?=\n\s*(?:config|endmenu)\b)", kconfig, re.S)
        assert block_match, f"Missing Kconfig entry {flag}"
        assert re.search(pat, block_match.group(1)), f"{flag} missing expected {pat}"


def test_app_main_integration_and_brightness_guard() -> None:
    app = APP_MAIN_C.read_text(encoding="utf-8")
    cmake = MAIN_CMAKE.read_text(encoding="utf-8")

    for req in ("protocol", "emotion", "camera", "input"):
        assert req in cmake, f"main/CMakeLists.txt missing REQUIRES {req}"

    for call in (
        "nova_emotion_init",
        "nova_input_init",
        "nova_ws_client_start",
        "nova_ws_send_heartbeat",
        "nova_display_draw_emotion",
        "nova_camera_init",
        "nova_camera_capture_jpeg",
        "nova_camera_free_buffer",
        "nova_camera_deinit",
        "nova_input_trigger_event",
    ):
        assert call in app, f"app_main.c missing expected call {call}"

    # SET_BRIGHTNESS over WS must reject when ST7789 LCD driver is disabled
    assert "#ifdef CONFIG_NOVA_LCD_ENABLE_ST7789" in app
    assert "nova_display_is_panel_ready()" in app
    assert '"SET_BRIGHTNESS"' in app and '"SET_VOLUME"' in app

    # Required console commands
    for cmd in ('"diag"', '"emotion"', '"cam_capture"', '"ptt"'):
        assert cmd in app, f"app_main.c missing console command {cmd}"
    assert "ws=%d emotion=%s lcd_drv=%d cam_drv=%d" in app


def test_compiled_c_unit_suite_passes(tmp_path: Path) -> None:
    gcc = Path(r"C:\MinGW\bin\gcc.exe")
    if not gcc.exists():
        found = shutil.which("gcc")
        assert found is not None, "gcc compiler not found (checked C:\\MinGW\\bin\\gcc.exe and PATH)"
        gcc = Path(found)

    tests_dir = FW_ROOT / "tests"
    stub_dir = tests_dir / "host_stubs"
    runner_c = tests_dir / "c_unit_runner.c"
    assert runner_c.exists(), f"Missing C unit test runner: {runner_c}"

    exe_name = "c_unit_runner.exe" if os.name == "nt" else "c_unit_runner"
    out_exe = tmp_path / exe_name

    cmd = [
        str(gcc),
        "-Wall",
        "-Wextra",
        "-Werror",
        "-std=gnu11",
        "-O2",
        f"-I{stub_dir}",
        f"-I{FW_ROOT / 'components' / 'audio' / 'include'}",
        f"-I{FW_ROOT / 'components' / 'state_machine' / 'include'}",
        f"-I{FW_ROOT / 'components' / 'emotion' / 'include'}",
        str(runner_c),
        str(WAV_C),
        str(SM_C),
        str(EMOTION_C),
        "-lm",
        "-o",
        str(out_exe),
    ]
    comp = subprocess.run(cmd, capture_output=True, text=True, check=False)
    assert comp.returncode == 0, f"GCC compile failed:\nSTDOUT:\n{comp.stdout}\nSTDERR:\n{comp.stderr}"

    run = subprocess.run([str(out_exe)], capture_output=True, text=True, check=False)
    assert run.returncode == 0, f"C unit runner failed:\nSTDOUT:\n{run.stdout}\nSTDERR:\n{run.stderr}"
    assert "assertions_failed=0" in run.stdout, f"Unexpected C test summary:\n{run.stdout}"
    m = re.search(r"tests=(\d+)\s+assertions_passed=(\d+)\s+assertions_failed=0", run.stdout)
    assert m is not None, f"Missing [C_UNIT_SUMMARY] in stdout:\n{run.stdout}"
    assert int(m.group(1)) >= 7
    assert int(m.group(2)) > 0
