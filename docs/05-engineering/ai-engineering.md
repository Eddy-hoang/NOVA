# AI Engineering, Providers & Evaluation — NOVA AIoT

> **Trạng thái tài liệu:** Phase 3.1 — Real Hybrid AI Verified (`Gemini 3.5 Flash-Lite` + `Faster-Whisper tiny` + `Piper vi_VN`)  
> **Cập nhật lần cuối:** 2026-12-01

---

## 1. Kiến trúc AI Engine (`apps/ai-engine`) & Ranh giới với Java Backend

Python FastAPI (`apps/ai-engine`, cổng nội bộ `127.0.0.1:8000`) là **AI Engine chuyên biệt duy nhất** trong kiến trúc Option B:

- **Java Spring Boot (`apps/backend`, cổng `8080`)** giữ độc quyền: JWT người dùng cuối, phân tách tenant, lưu `core.conversations` & `core.messages` (`Flyway V3`), `X-Idempotency-Key` chống thực thi lặp đồng thời, `AiToolExecutionGateway` (allowlist 6 tool + ownership + bounded rate limit + audit logs), gửi lệnh MQTT/WebSocket và chờ ACK.
- **Python FastAPI (`apps/ai-engine`)** giữ độc quyền: endpoint `/internal/v1/*` (`X-Internal-Auth` HS256 JWT kiểm tra `iss`, `aud=nova-ai-engine`, `sub`, `exp`), giới hạn HTTP body `<= 2 MB` (kể cả chunked transfer -> `413`), kiểm tra base64 audio trước decode (`<= 1 MB`, 16kHz mono WAV/PCM_S16LE, `<= 30s`), chạy STT/LLM/TTS qua `AIProvider`, chỉ đề xuất `ProposedToolCall`, và tổng hợp câu trả lời trung thực từ `ExecutedToolResultItem`.

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng / PC Mic-WAV
    participant Java as Java Backend (8080)<br/>ConversationService + Gateway
    participant Py as Python AI Engine (8000)<br/>FastAPI + Hybrid Providers
    participant Sim as IoT Simulator / Broker MQTT

    User->>Java: POST /api/v1/conversations/{id}/voice-turn (WAV 16kHz, X-Idempotency-Key)
    Java->>Java: Verify JWT + Tenant & Conv Ownership + Concurrent Idempotency Lock
    Java->>Py: POST /internal/v1/speech/stt (JWT iss+aud, 40s timeout)
    Py-->>Java: transcript (Faster-Whisper tiny CPU INT8 / Mock)
    Java->>Py: POST /internal/v1/orchestrator/turn (40s timeout)
    Py-->>Java: assistantDraftText + ProposedToolCall (Gemini 3.5 Flash-Lite Native Tools)
    Java->>Java: AiToolExecutionGateway: Allowlist + Ownership + Rate-Limit + Audit
    Java->>Sim: MQTT Publish (TURN_ON) -> Wait ACK (up to 2500ms)
    Sim-->>Java: MQTT ACK (SUCCESS, power=ON)
    Java->>Py: POST /internal/v1/orchestrator/respond (ExecutedToolResultItem)
    Py-->>Java: finalText (trung thực theo ACK/TIMEOUT/DENIED)
    Java->>Py: POST /internal/v1/speech/tts (35s timeout)
    Py-->>Java: audioBase64 (Piper vi_VN ONNX -> 16kHz mono WAV)
    Java->>Java: Persist messages + audit_logs
    Java-->>User: 200 OK (transcript, reply, executedTools, audioBase64)
```

---

## 2. Cấu hình Hybrid AI Chính thức & Dự phòng

| Capability | Provider Chính (`hybrid`) | Provider Dự phòng / Test | Trạng thái |
| :--- | :--- | :--- | :--- |
| **LLM** | `gemini` (`gemini-3.5-flash-lite`) | `openai` (`gpt-4o-mini`), `mock` | **Verified Live** *(98.18% intent trên 55 ca)* |
| **STT** | `faster-whisper` (`tiny`, CPU `int8`) | `mock` | **Verified Live** *(RTF `0.819`, WER `0.6429` trên Piper WAV)* |
| **TTS** | `piper` (`vi_VN-vais1000-medium`, ONNX) | `google-cloud-tts`, `mock` | **Verified Live** *(16kHz mono WAV, warm `137.3 ms`)* |

---

## 3. Tổng hợp Kết quả Evaluation & Benchmarks (Mock vs Real Hybrid)

| Hạng mục | Mock Mode (`30 + 30` mẫu) | Real Hybrid Mode (`5 + 5` mẫu + cold) |
| :--- | :--- | :--- |
| **55-Case Vietnamese Eval** | Intent `67.27%`, Tool `57.14%`, Args `73.33%` | Intent **`98.18%`** (`54/55`), Tool **`100%`**, Args **`100%`** |
| **Cold Start (Text / Voice)** | — | `1359.01 ms` / `4156.74 ms` |
| **Warm Text Turn (p50 / p95)** | `76.63 ms` / `223.33 ms` | `1591.92 ms` / `1722.96 ms` |
| **Warm Voice Turn (p50 / p95)** | `124.77 ms` / `186.33 ms` | `4448.85 ms` / `5226.91 ms` |
| **Full Python Tree RAM (`Win32_Process`)** | `75.43 MB` *(worker `66.83 MB`)* | **`434.23 MB`** *(worker `425.61 MB` gồm Whisper + Piper)* |
| **Java Backend / Postgres / Mosquitto** | `399.15 MB` / `42.29 MiB` / `3.738 MiB` | `405.03 MB` / `44.61 MiB` / `3.723 MiB` |
