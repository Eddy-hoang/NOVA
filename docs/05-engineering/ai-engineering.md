# AI Engineering, Providers & Evaluation — NOVA AIoT

> **Trạng thái tài liệu:** Phase 3 — Voice Assistant MVP (Phase A Push-to-Talk & Mock Mode Verified)  
> **Cập nhật lần cuối:** 2026-12-01

---

## 1. Kiến trúc AI Engine (`apps/ai-engine`) & Ranh giới với Java Backend

Python FastAPI (`apps/ai-engine`, cổng nội bộ `127.0.0.1:8000`) là **AI Engine chuyên biệt duy nhất** trong kiến trúc Option B:

- **Java Spring Boot (`apps/backend`, cổng `8080`)** giữ độc quyền: JWT người dùng cuối, phân tách tenant, lưu `core.conversations` & `core.messages` (`Flyway V3`), danh sách thiết bị/robot hợp lệ (`allowedDevices`, `allowedRobots`), kiểm tra allowlist + ownership + rate-limit tại `AiToolExecutionGateway`, gửi lệnh MQTT/WebSocket, chờ ACK và ghi `core.audit_logs`.
- **Python FastAPI (`apps/ai-engine`)** giữ độc quyền: nhận request nội bộ tại `/internal/v1/*` (bắt buộc `X-Internal-Auth: Bearer <HS256_JWT>` với `iss=nova-aiot-backend`), validate audio (16kHz mono WAV/PCM_S16LE, <= 1 MB, <= 30s, không lưu đĩa), chạy STT/LLM/TTS qua `AIProvider`, chỉ đề xuất `ProposedToolCall`, và tổng hợp câu trả lời trung thực từ kết quả thực thi thực tế của Java (`/internal/v1/orchestrator/respond`).

### Luồng Voice Phase A & Tool Calling Guardrails (Thực tế Phase 3)

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng / Client
    participant Java as Java Backend (8080)<br/>ConversationService + Gateway
    participant Py as Python AI Engine (8000)<br/>FastAPI + TurnOrchestrator
    participant Sim as IoT Simulator / Broker MQTT

    User->>Java: POST /api/v1/conversations/{id}/voice-turn (WAV 16kHz)
    Java->>Java: Verify JWT + Tenant & Conversation Ownership + Load History
    Java->>Py: POST /internal/v1/speech/stt (X-Internal-Auth JWT)
    Py-->>Java: transcript ("Bật đèn học giúp tôi")
    Java->>Py: POST /internal/v1/orchestrator/turn (allowedDevices + allowedRobots)
    Py-->>Java: assistantDraftText + ProposedToolCall(iot.set_power)
    Java->>Java: AiToolExecutionGateway: Allowlist + Ownership + Rate-Limit + Audit
    Java->>Sim: MQTT Publish (TURN_ON) -> Wait ACK (up to 2500ms)
    Sim-->>Java: MQTT ACK (SUCCESS, power=ON)
    Java->>Py: POST /internal/v1/orchestrator/respond (ExecutedToolResultItem)
    Py-->>Java: finalText ("Mình đã bật Đèn học... (đã nhận ACK)")
    Java->>Py: POST /internal/v1/speech/tts (finalText, 16kHz WAV)
    Py-->>Java: audioBase64 (RIFF/WAVE 16kHz mono)
    Java->>Java: Persist user & assistant messages + audit_logs
    Java-->>User: 200 OK (transcript, reply, executedTools, audioBase64)
```

---

## 2. Chiến lược Provider Abstraction (Implemented in Phase 3)

| Provider Mode | Thành phần | Trạng thái Phase 3 | Ghi chú |
| :--- | :--- | :--- | :--- |
| `mock` *(mặc định dev/CI)* | `MockLLMProvider`, `MockSTTProvider`, `MockTTSProvider` | **Verified E2E** | `simulated=true`, chi phí `$0`, không gọi mạng ngoài |
| `cloud` | `GeminiLLMProvider`, `OpenAILLMProvider` | **Implemented / Blocked** | Chưa kiểm thử live do chưa nạp `GEMINI_API_KEY` / `OPENAI_API_KEY` |
| `local` | `FasterWhisperSTTProvider` (`CPU int8`, lazy-load) | **Implemented / Blocked** | Mặc định `ALLOW_INFERENCE_MODEL_DOWNLOAD=false`; chưa tải model `faster-whisper` |
| TTS Local | — | **Deferred / Mock** | Phase 3 chưa tích hợp TTS local; dùng `MockTTSProvider` hoặc Cloud ở pha sau |

---

## 3. Bảo mật Tool Calling & Phòng vệ Prompt Injection

1. **Tách quyền tuyệt đối:** Python không nhận lệnh tạo `tenantId` hay publish MQTT. Danh sách `allowedDevices` và `allowedRobots` do Java truy vấn theo `tenantId` xác thực.
2. **Allowlist 2 lớp:** Python (`app/tools/registry.py`) và Java (`AiToolExecutionGateway`) cùng giới hạn đúng 6 công cụ Phase 3:
   `iot.list_devices`, `iot.get_device_status`, `iot.set_power`, `robot.get_status`, `robot.set_volume`, `robot.set_brightness`.
3. **Từ chối công cụ lạ & ép UUID chéo tenant:** Bất kỳ tool ngoài danh sách hoặc UUID không thuộc `tenantId` của người gọi đều bị chặn (`DENIED`), không gửi MQTT và ghi `audit_logs`.
4. **Tính khả dụng khi AI Engine tắt:** `AiEngineClient` có timeout cấu hình (`connect 2s`, `read 15s`); khi AI Engine ngưng hoạt động, API hội thoại trả `503 AI_ENGINE_UNAVAILABLE` (RFC 9457), trong khi các API thiết bị IoT/Robot (`/api/v1/devices`, `/api/v1/robots`) vẫn hoạt động bình thường (`200 OK`).

---

## 4. Kết quả Benchmark Quan sát Thực tế (Mock Mode — Phase 3 E2E)

Đo trên workstation (`Intel Core i5-13420H`, `15.68 GB RAM`, không có NVIDIA CUDA, `AI_PROVIDER_MODE=mock`):

| Chỉ số | Kết quả quan sát | Phạm vi đo |
| :--- | :--- | :--- |
| **Text Turn Latency (5 lượt warm E2E)** | **p50 = 59.5 ms**, **p95 = 67.8 ms** | Java REST -> Python `/orchestrator/turn` -> Postgres |
| **Voice Phase A Latency (5 lượt warm E2E)** | **p50 = 95.7 ms**, **p95 = 108.1 ms** | Java REST -> Python STT + Turn + TTS WAV -> Postgres |
| **Java Backend RAM (`java -Xms128m -Xmx512m`)** | **401.6 MB** WorkingSet | Sau chạy `e2e_phase3.py` |
| **Docker Postgres (`nova-postgres`)** | **40.86 MiB** / 512 MiB | `docker stats --no-stream` |
| **Docker Mosquitto (`nova-mosquitto`)** | **3.605 MiB** / 128 MiB | `docker stats --no-stream` |

> **Lưu ý:** Đây là số liệu đo trực tiếp ở chế độ `mock`. Độ trễ với Cloud LLM/STT/TTS hoặc `faster-whisper` CPU chưa được đo do chưa có API key / cho phép tải model.
