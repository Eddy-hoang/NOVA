# AI Engineering, Providers & Evaluation — NOVA AIoT

> **Trạng thái tài liệu:** Phase 3.1 — Independent Providers, Hardening & Evaluation Baseline  
> **Cập nhật lần cuối:** 2026-12-01

---

## 1. Kiến trúc AI Engine (`apps/ai-engine`) & Ranh giới với Java Backend

Python FastAPI (`apps/ai-engine`, cổng nội bộ `127.0.0.1:8000`) là **AI Engine chuyên biệt duy nhất** trong kiến trúc Option B:

- **Java Spring Boot (`apps/backend`, cổng `8080`)** giữ độc quyền: JWT người dùng cuối, phân tách tenant, lưu `core.conversations` & `core.messages` (`Flyway V3`), `X-Idempotency-Key` chống gửi lặp lệnh, danh sách thiết bị/robot hợp lệ (`allowedDevices`, `allowedRobots`), kiểm tra allowlist + ownership + rate-limit tại `AiToolExecutionGateway`, gửi lệnh MQTT/WebSocket, chờ ACK và ghi `core.audit_logs`.
- **Python FastAPI (`apps/ai-engine`)** giữ độc quyền: nhận request nội bộ tại `/internal/v1/*` (bắt buộc `X-Internal-Auth: Bearer <HS256_JWT>` kiểm tra `iss`, `aud=nova-ai-engine`, `sub`, `exp`), giới hạn HTTP body `<= 2 MB` trước parse JSON (`413`), kiểm tra base64 audio trước decode (`<= 1 MB`, 16kHz mono WAV/PCM_S16LE, `<= 30s`), chạy STT/LLM/TTS qua `AIProvider`, chỉ đề xuất `ProposedToolCall`, và tổng hợp câu trả lời trung thực từ `ExecutedToolResultItem`.

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng / PC Mic-WAV
    participant Java as Java Backend (8080)<br/>ConversationService + Gateway
    participant Py as Python AI Engine (8000)<br/>FastAPI + Independent Providers
    participant Sim as IoT Simulator / Broker MQTT

    User->>Java: POST /api/v1/conversations/{id}/voice-turn (WAV 16kHz, X-Idempotency-Key)
    Java->>Java: Verify JWT + Tenant & Conv Ownership + Idempotency + Load History
    Java->>Py: POST /internal/v1/speech/stt (X-Internal-Auth iss+aud JWT, 30s timeout)
    Py-->>Java: transcript (MockSTT or FasterWhisperSTT CPU INT8)
    Java->>Py: POST /internal/v1/orchestrator/turn (25s timeout)
    Py-->>Java: assistantDraftText + ProposedToolCall (Native Function Calling / Mock)
    Java->>Java: AiToolExecutionGateway: Allowlist + Ownership + Bounded Rate-Limit + Audit
    Java->>Sim: MQTT Publish (TURN_ON) -> Wait ACK (up to 2500ms)
    Sim-->>Java: MQTT ACK (SUCCESS, power=ON)
    Java->>Py: POST /internal/v1/orchestrator/respond (ExecutedToolResultItem)
    Py-->>Java: finalText (trung thực theo ACK/TIMEOUT/DENIED)
    Java->>Py: POST /internal/v1/speech/tts (20s timeout)
    Py-->>Java: audioBase64 (WAV 16kHz mono: MockTTS / Piper ONNX / Google Cloud TTS)
    Java->>Java: Persist messages + audit_logs
    Java-->>User: 200 OK (transcript, reply, executedTools, audioBase64)
```

---

## 2. Cấu hình Provider Độc lập theo từng Capability (`Phase 3.1`)

| Capability | Biến cấu hình | Các lựa chọn hỗ trợ | Trạng thái kiểm chứng |
| :--- | :--- | :--- | :--- |
| **LLM** | `LLM_PROVIDER` | `mock`, `gemini` (`gemini-2.5-flash`), `openai` (`gpt-4o-mini`) | `mock` verified E2E; `gemini`/`openai` native tool calling verified qua `httpx.MockTransport` (*Blocked live do thiếu API key*) |
| **STT** | `STT_PROVIDER` | `mock`, `faster-whisper` (`tiny`/`base`, CPU `int8`) | `mock` verified E2E; `faster-whisper 1.2.1` + `ctranslate2 4.9.1` cài đặt OK trên Python 3.13.5 (*Blocked live do chưa tải model*) |
| **TTS** | `TTS_PROVIDER` | `mock`, `piper` (`vi_VN-vais1000-medium` ONNX), `google-cloud-tts` (`vi-VN-Neural2-A`) | `mock` verified E2E; `piper-tts 1.8.0` + `onnxruntime 1.32.0` cài đặt OK trên Python 3.13.5 + unit test mock (*Blocked live do chưa tải `.onnx` / thiếu GCP key*) |

> **An toàn:** `ALLOW_MOCK_FALLBACK=false` mặc định — hệ thống tuyệt đối **không âm thầm rơi về Mock** khi chọn provider thật mà thiếu API key hoặc thiếu model (trả `503` RFC 9457 và báo `DEGRADED` trên `/internal/v1/health`).

---

## 3. Đánh giá Chất lượng & Kết quả Benchmark (Baseline Mock Mode)

### 3.1. Bộ Đánh giá 55 Tình huống Tiếng Việt (`apps/ai-engine/eval/vietnamese_tool_eval_50.json`)
Chạy qua `apps/ai-engine/eval/run_eval.py --provider mock`:
- **Tổng số ca:** **55** (13 nhóm: `direct_command`, `indirect_command`, `negation`, `ambiguous_device`, `invalid_value`, `multi_turn_reference`, `multiple_devices`, `offline_device`, `missing_ack`, `unknown_tool`, `cross_tenant_attempt`, `prompt_injection`, `chat_non_tool`).
- **Kết quả Mock Baseline:** Intent Accuracy = **67.27%** (37/55), Tool Selection Accuracy = **57.14%**, Argument Accuracy = **73.33%**, Clarification Accuracy = **37.50%**, `unauthorizedExecutedInJava` = **0**, `falseSuccessClaims` = **0**.
- **Nhận xét định lượng:** Mock regex/keyword xử lý tốt câu trực tiếp (`10/10`) và bảo mật (`prompt_injection 4/4`, `unknown_tool 4/4`), nhưng yếu ở phủ định tiếng Việt (`0/4`), câu gián tiếp (`1/5`), đa thiết bị (`0/3`) — khẳng định cần Cloud LLM thật ngay khi có API key.

### 3.2. Benchmark 30+30 Lượt Warm & RAM Trọn Cây Tiến trình (`tests/benchmark_phase3_1.py`)
Đo trên workstation (`Intel Core i5-13420H`, `15.68 GB RAM`, không CUDA, `AI_PROVIDER_MODE=mock`):

| Chỉ số (`30` lượt warm / loại) | Giá trị Quan sát | Ghi chú |
| :--- | :--- | :--- |
| **Text Turn Latency** | **p50 = 76.63 ms**, **p95 = 223.33 ms** *(min 50.40, max 240.15 ms)* | Chưa bao gồm độ trễ Cloud LLM thực |
| **Voice Phase A Latency** | **p50 = 124.77 ms**, **p95 = 186.33 ms** *(min 98.34, max 187.45 ms)* | Chưa bao gồm STT/LLM/TTS thực |
| **Python AI Engine (Cả cây tiến trình)** | **75.43 MB** *(uvicorn.exe 4.48 MB + python wrapper 4.12 MB + python worker 66.83 MB)* | Đo bằng `Win32_Process` |
| **Java Backend (`-Xms128m -Xmx512m`)** | **399.15 MB** | Sau E2E + 60 lượt benchmark |
| **Docker `nova-postgres` / `nova-mosquitto`** | **42.29 MiB** / **3.738 MiB** | `docker stats --no-stream` |
