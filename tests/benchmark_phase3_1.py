"""
Reproducible Phase 3.1 Benchmark Script.
Measures warm latency distribution (30 text turns + 30 voice turns by default) plus
FULL Python AI Engine worker process-tree RAM, Java Backend RAM, and Docker stats.
"""

from __future__ import annotations

import argparse
import base64
import io
import json
import math
import secrets
import statistics
import struct
import subprocess
import time
import wave
from pathlib import Path

import httpx


def _percentile(values: list[float], pct: float) -> float:
    ordered = sorted(values)
    idx = min(len(ordered) - 1, max(0, int(math.ceil((pct / 100.0) * len(ordered))) - 1))
    return ordered[idx]


def _make_wav_b64() -> str:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(16000)
        wf.writeframes(
            b"".join(struct.pack("<h", int(7000 * math.sin(2 * math.pi * 440 * i / 16000))) for i in range(4800))
        )
    return base64.b64encode(buf.getvalue()).decode("ascii")


def _process_tree_ram_mb(root_pid: int) -> dict[str, float | list[dict[str, float | int | str]]]:
    ps_cmd = (
        f"$all = Get-CimInstance Win32_Process | Select-Object ProcessId,ParentProcessId,Name,WorkingSetSize; "
        f"$pids = @({root_pid}); $changed = $true; "
        f"while ($changed) {{ $changed = $false; foreach ($p in $all) {{ "
        f"if ($pids -contains $p.ParentProcessId -and -not ($pids -contains $p.ProcessId)) {{ $pids += $p.ProcessId; $changed = $true }} }} }}; "
        f"$rows = $all | Where-Object {{ $pids -contains $_.ProcessId }} | ForEach-Object {{ "
        f"[PSCustomObject]@{{ pid=$_.ProcessId; name=$_.Name; mb=[math]::Round($_.WorkingSetSize/1MB, 2) }} }}; "
        f"$rows | ConvertTo-Json -Compress"
    )
    res = subprocess.run(["powershell", "-NoProfile", "-Command", ps_cmd], capture_output=True, text=True, check=True)
    raw = res.stdout.strip()
    if not raw:
        return {"totalMb": 0.0, "processes": []}
    parsed = json.loads(raw)
    if isinstance(parsed, dict):
        parsed = [parsed]
    total = round(sum(float(r["mb"]) for r in parsed), 2)
    return {"totalMb": total, "processes": parsed}


def main() -> None:
    parser = argparse.ArgumentParser(description="NOVA AIoT Phase 3.1 Reproducible Benchmark")
    parser.add_argument("--api-base", default="http://127.0.0.1:8080/api/v1")
    parser.add_argument("--ai-base", default="http://127.0.0.1:8000/internal/v1")
    parser.add_argument("--samples", type=int, default=30)
    parser.add_argument("--delay-ms", type=int, default=0)
    parser.add_argument("--wav-file", default="")
    parser.add_argument("--py-pid", type=int, default=0)
    parser.add_argument("--java-pid", type=int, default=0)
    args = parser.parse_args()

    if args.wav_file and Path(args.wav_file).exists():
        wav_b64 = base64.b64encode(Path(args.wav_file).read_bytes()).decode("ascii")
    else:
        wav_b64 = _make_wav_b64()
    text_e2e_ms: list[float] = []
    voice_e2e_ms: list[float] = []

    with httpx.Client(base_url=args.api_base, timeout=60.0) as client:
        ai_health = httpx.get(f"{args.ai_base}/health", timeout=5.0).json()
        suffix = secrets.token_hex(4)
        reg = client.post(
            "/auth/register",
            json={"email": f"bench-{suffix}@nova.local", "password": "BenchPass123!", "displayName": "Bench"},
        )
        reg.raise_for_status()
        headers = {"Authorization": f"Bearer {reg.json()['accessToken']}"}
        conv = client.post("/conversations", headers=headers, json={"title": "Benchmark"})
        conv.raise_for_status()
        cid = conv.json()["id"]

        # Cold-start turn (loads lazy models if real)
        t_cold_t = time.perf_counter()
        client.post(f"/conversations/{cid}/messages", headers=headers, json={"content": "Xin chào NOVA"}).raise_for_status()
        cold_text_ms = (time.perf_counter() - t_cold_t) * 1000.0

        t_cold_v = time.perf_counter()
        client.post(
            f"/conversations/{cid}/voice-turn",
            headers=headers,
            json={"audioBase64": wav_b64, "format": "WAV", "sampleRateHz": 16000, "channels": 1, "languageHint": "vi", "mockTranscriptHint": "Xin chào"},
        ).raise_for_status()
        cold_voice_ms = (time.perf_counter() - t_cold_v) * 1000.0

        for i in range(args.samples):
            if args.delay_ms > 0:
                time.sleep(args.delay_ms / 1000.0)
            t0 = time.perf_counter()
            r_t = client.post(
                f"/conversations/{cid}/messages",
                headers=headers,
                json={"content": f"Chào NOVA lượt {i}"},
            )
            r_t.raise_for_status()
            text_e2e_ms.append((time.perf_counter() - t0) * 1000.0)

            if args.delay_ms > 0:
                time.sleep(args.delay_ms / 1000.0)
            t1 = time.perf_counter()
            r_v = client.post(
                f"/conversations/{cid}/voice-turn",
                headers=headers,
                json={
                    "audioBase64": wav_b64,
                    "format": "WAV",
                    "sampleRateHz": 16000,
                    "channels": 1,
                    "languageHint": "vi",
                    "mockTranscriptHint": f"Xin chào NOVA lượt {i}",
                },
            )
            r_v.raise_for_status()
            voice_e2e_ms.append((time.perf_counter() - t1) * 1000.0)

    report: dict[str, object] = {
        "providerMode": ai_health.get("providerMode"),
        "llmProvider": ai_health.get("llmProvider"),
        "sttProvider": ai_health.get("sttProvider"),
        "ttsProvider": ai_health.get("ttsProvider"),
        "samplesPerType": args.samples,
        "coldStartMs": {
            "textTurn": round(cold_text_ms, 2),
            "voiceTurn": round(cold_voice_ms, 2),
        },
        "textTurnMs": {
            "p50": round(statistics.median(text_e2e_ms), 2),
            "p95": round(_percentile(text_e2e_ms, 95), 2),
            "min": round(min(text_e2e_ms), 2),
            "max": round(max(text_e2e_ms), 2),
        },
        "voiceTurnMs": {
            "p50": round(statistics.median(voice_e2e_ms), 2),
            "p95": round(_percentile(voice_e2e_ms, 95), 2),
            "min": round(min(voice_e2e_ms), 2),
            "max": round(max(voice_e2e_ms), 2),
        },
    }
    if args.py_pid > 0:
        report["pythonProcessTreeRam"] = _process_tree_ram_mb(args.py_pid)
    if args.java_pid > 0:
        report["javaProcessTreeRam"] = _process_tree_ram_mb(args.java_pid)

    print(json.dumps(report, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
