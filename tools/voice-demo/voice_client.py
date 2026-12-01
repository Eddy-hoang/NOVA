"""
NOVA AIoT Phase 3.1 Push-to-Talk Voice Demo Client (WAV file & optional PC Mic/Speaker).
Sends 16kHz mono 16-bit WAV audio through Java Backend -> Python AI Engine -> MQTT/DB -> Audio playback.
"""

from __future__ import annotations

import argparse
import base64
import io
import math
import secrets
import struct
import wave
from pathlib import Path

import httpx
import numpy as np


def _normalize_wav_to_16khz_mono(wav_bytes: bytes) -> bytes:
    with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
        ch = wf.getnchannels()
        width = wf.getsampwidth()
        rate = wf.getframerate()
        raw = wf.readframes(wf.getnframes())

    if width != 2:
        raise ValueError(f"Expected 16-bit PCM WAV, got {width * 8}-bit")
    samples = np.frombuffer(raw, dtype=np.int16).astype(np.float32)
    if ch > 1:
        samples = samples.reshape(-1, ch).mean(axis=1)
    if rate != 16000 and samples.size > 0:
        new_len = max(1, int(round(samples.size * 16000 / rate)))
        x_old = np.linspace(0.0, 1.0, num=samples.size, endpoint=False)
        x_new = np.linspace(0.0, 1.0, num=new_len, endpoint=False)
        samples = np.interp(x_new, x_old, samples)
    pcm = np.clip(np.rint(samples), -32768, 32767).astype(np.int16).tobytes()

    out = io.BytesIO()
    with wave.open(out, "wb") as out_wf:
        out_wf.setnchannels(1)
        out_wf.setsampwidth(2)
        out_wf.setframerate(16000)
        out_wf.writeframes(pcm)
    return out.getvalue()


def _synthetic_fixture_wav(duration_s: float = 0.4) -> bytes:
    buf = io.BytesIO()
    n = int(16000 * duration_s)
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(16000)
        wf.writeframes(
            b"".join(struct.pack("<h", int(6000 * math.sin(2 * math.pi * 440 * i / 16000))) for i in range(n))
        )
    return buf.getvalue()


def _record_mic_wav(seconds: float) -> bytes:
    try:
        import sounddevice as sd  # type: ignore
    except ImportError as exc:
        raise RuntimeError(
            "PC Microphone recording requires 'sounddevice' (optional). "
            "Pass --wav <path.wav> instead, or install sounddevice into apps/ai-engine/.venv."
        ) from exc
    print(f"Recording {seconds:.1f}s from default microphone (16kHz mono)...")
    recording = sd.rec(int(seconds * 16000), samplerate=16000, channels=1, dtype="int16")
    sd.wait()
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(16000)
        wf.writeframes(recording.tobytes())
    return buf.getvalue()


def main() -> None:
    parser = argparse.ArgumentParser(description="NOVA AIoT Phase 3.1 Voice Demo Client")
    parser.add_argument("--api-base", default="http://127.0.0.1:8080/api/v1")
    parser.add_argument("--wav", help="Path to an existing WAV file to send")
    parser.add_argument("--mic", action="store_true", help="Record from PC microphone")
    parser.add_argument("--seconds", type=float, default=3.5, help="Mic capture duration in seconds")
    parser.add_argument("--utterance-hint", default="Bật đèn học giúp tôi", help="Hint used only by MockSTTProvider")
    parser.add_argument("--out-wav", help="Optional path to save synthesized reply WAV")
    parser.add_argument("--play", action="store_true", help="Play returned WAV via Windows speaker (winsound)")
    args = parser.parse_args()

    if args.wav:
        wav_bytes = _normalize_wav_to_16khz_mono(Path(args.wav).read_bytes())
        mock_hint = None
    elif args.mic:
        wav_bytes = _record_mic_wav(args.seconds)
        mock_hint = None
    else:
        wav_bytes = _synthetic_fixture_wav(0.35)
        mock_hint = args.utterance_hint

    audio_b64 = base64.b64encode(wav_bytes).decode("ascii")
    email = f"voice-demo-{secrets.token_hex(4)}@nova.local"
    pw = "DemoPass123!"

    with httpx.Client(base_url=args.api_base, timeout=35.0) as client:
        reg = client.post("/auth/register", json={"email": email, "password": pw, "displayName": "Voice Demo"})
        reg.raise_for_status()
        headers = {"Authorization": f"Bearer {reg.json()['accessToken']}", "X-Idempotency-Key": secrets.token_hex(8)}
        client.post(
            "/devices",
            headers={"Authorization": headers["Authorization"]},
            json={"deviceCode": f"lamp-{secrets.token_hex(2)}", "name": "Đèn học thông minh", "deviceType": "LIGHT"},
        ).raise_for_status()
        conv = client.post(
            "/conversations",
            headers={"Authorization": headers["Authorization"]},
            json={"title": "Phase 3.1 Voice Demo"},
        )
        conv.raise_for_status()
        cid = conv.json()["id"]

        payload = {
            "audioBase64": audio_b64,
            "format": "WAV",
            "sampleRateHz": 16000,
            "channels": 1,
            "languageHint": "vi",
        }
        if mock_hint is not None:
            payload["mockTranscriptHint"] = mock_hint

        resp = client.post(f"/conversations/{cid}/voice-turn", headers=headers, json=payload)
        if resp.status_code >= 400:
            print(f"ERROR HTTP {resp.status_code}: {resp.text}")
            raise SystemExit(1)

        data = resp.json()
        print("Transcript     :", data["transcript"])
        print("Assistant Reply:", data["assistantReply"])
        print("Executed Tools :", data["executedTools"])
        print(
            f"TTS Audio      : {data['audioFormat']} {data['sampleRateHz']}Hz, "
            f"{data['durationMs']}ms, provider={data['provider']}, simulated={data['simulated']}"
        )

        tts_bytes = base64.b64decode(data["audioBase64"])
        if args.out_wav:
            Path(args.out_wav).write_bytes(tts_bytes)
            print("Saved reply WAV:", args.out_wav)
        if args.play:
            import winsound

            winsound.PlaySound(tts_bytes, winsound.SND_MEMORY)


if __name__ == "__main__":
    main()
