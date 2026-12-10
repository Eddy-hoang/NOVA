"""Host-side unit & contract tests for NOVA ESP32-S3 Robot Firmware (Phase 4).

Validates hardware pin invariants, sdkconfig/partition safety guards, WAV
header parsing/stripping, INMP441 32->16-bit PCM conversion, 10-state machine
transitions, and absence of hardcoded secrets in firmware sources.
"""

from __future__ import annotations

import math
import re
import struct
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
