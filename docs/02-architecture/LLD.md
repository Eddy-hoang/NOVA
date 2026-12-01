# LLD — Low-Level Design: NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline. Các cấu trúc package và class dưới đây là bản thiết kế mục tiêu để triển khai ở Phase 2–3, **chưa có file source code thực tế**.

---

## 1. Cấu trúc Module Java Spring Boot (`apps/backend`)

### 1.1. Nguyên tắc Feature-first Modular Monolith
Thay vì chia ngang toàn bộ app thành 4 thư mục khổng lồ (`controllers/`, `services/`, `repositories/`, `entities/`), `com.nova` được chia theo **nghiệp vụ dọc (domain modules)**. Các module chỉ giao tiếp với nhau qua **Service Public Interface** hoặc **Spring ApplicationEvent**, không truy cập trực tiếp `Repository` của module khác.

```text
apps/backend/src/main/java/com/nova/
├── NovaApplication.java
├── common/                 # RFC 9457 ProblemDetail handler, BaseEntity, Idempotency, PageResponse
├── config/                 # Jackson, VirtualThreads, OpenAPI, Async, Observability config
├── security/               # JwtTokenProvider, SecurityFilterChain, TenantContext, InternalAuth
├── auth/                   # Đăng ký, đăng nhập, refresh token, logout
├── user/                   # Hồ sơ người dùng, tenant membership
├── robot/                  # Provisioning robot, trạng thái online/emotion/battery, firmware info
├── iot/                    # Thiết bị IoT, phát lệnh MQTT, xử lý ACK/State/Telemetry
├── conversation/           # Phiên hội thoại, tin nhắn, điều phối vòng lặp Voice Turn
├── learning/               # Pomodoro sessions, lịch học, reminders
├── automation/             # Luật tự động hóa trigger -> action
├── notification/           # Đẩy thông báo WebSocket tới Web/Mobile/Robot
└── integration/
    ├── ai/                 # RestClient / WebClient gọi Python /internal/v1 + ToolExecutor
    └── mqtt/               # Spring Integration MQTT outbound/inbound adapters
```

### 1.2. Cấu trúc nội bộ chuẩn của mỗi Domain Module (ví dụ `iot/`)
```text
com/nova/iot/
├── controller/             # IotDeviceController (REST /api/v1/devices)
├── service/                # IotDeviceService, IotCommandDispatcher, ToolExecutor
├── repository/             # IotDeviceRepository, IotCommandRepository (Spring Data JPA)
├── entity/                 # IotDevice, IotCommandLog (mapped to schema "core")
├── dto/                    # DeviceResponse, SendCommandRequest (Java Record + Bean Validation)
├── mapper/                 # DeviceMapper (MapStruct)
├── event/                  # DeviceStateChangedEvent (Spring Domain Event)
└── exception/              # DeviceNotFoundException, DeviceOfflineException
```

---

## 2. Cơ chế Thực thi AI Tool Calling An toàn (Tool Execution Pipeline)

Khi người dùng nói *"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"*, luồng xử lý mức lớp (class-level design) dự kiến như sau:

1. **`VoiceTurnOrchestrationService` (Java `conversation`):**
   - Nhận audio Push-to-Talk từ `RobotAudioWebSocketHandler`.
   - Gọi `AiEngineClient.transcribe(...)` → nhận text *"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"*.
   - Gọi `AiEngineClient.planTurn(...)` kèm danh sách metadata thiết bị mà user đang sở hữu (chỉ id, tên, loại, trạng thái — không gửi dữ liệu user khác).
2. **`TurnOrchestrator` (Python `apps/ai-engine/app/orchestrator`):**
   - Gọi `LLMProvider` với system prompt và tool schemas (`iot.control_device`, `learning.start_pomodoro`).
   - Trả về JSON gồm `assistantDraftText` và mảng `proposedTools`:
     ```json
     [
       { "toolName": "iot.control_device", "arguments": { "deviceId": "dev-lamp-01", "action": "TURN_ON" } },
       { "toolName": "learning.start_pomodoro", "arguments": { "workMinutes": 25, "breakMinutes": 5 } }
     ]
     ```
3. **`AiToolValidationAndExecutionService` (Java `integration/ai`):**
   - Duyệt từng `ProposedToolCall`:
     - **Bước 1 (Allowlist):** Kiểm tra `toolName` có nằm trong `ToolRegistry` được phép cho `userRole` không.
     - **Bước 2 (Bean Validation):** Validate `arguments` (ví dụ `workMinutes` phải từ `5..120`, `action` thuộc enum hợp lệ).
     - **Bước 3 (Ownership Check):** Truy vấn `IotDeviceRepository.existsByIdAndTenantId(deviceId, currentTenantId)`. Nếu `false` → từ chối ngay, ghi `AuditLog(DENIED)`!
     - **Bước 4 (Execute):** Gọi `IotCommandDispatcher.dispatch(...)` (publish MQTT QoS 1) và `PomodoroService.startSession(...)`.
     - **Bước 5 (Audit):** Ghi `core.audit_logs` với nguồn `AI_VOICE`, `requestId`, kết quả `SUCCESS/FAILED`.
4. **Tổng hợp câu trả lời trung thực:**
   - Java gửi kết quả thực tế (ví dụ: đèn đã ACK thành công, Pomodoro 25 phút đã chạy) sang `AiEngineClient.synthesizeResponse(...)` (hoặc Python format + TTS) để đảm bảo Robot **không bao giờ nói dối** rằng đã bật đèn khi thực tế thiết bị đang offline.

---

## 3. Cấu trúc Python AI Engine (`apps/ai-engine`)

```text
apps/ai-engine/
├── pyproject.toml          # Dependencies & lockfile (khuyến nghị Python 3.12)
├── app/
│   ├── main.py             # FastAPI app, lifespan, RFC 9457 exception handlers
│   ├── core/               # Config (Pydantic Settings), Service Auth middleware, Logging
│   ├── api/v1/             # speech.py, orchestrator.py, rag.py, vision.py, health.py
│   ├── providers/          # Abstract interfaces + Mock / Cloud / Local implementations
│   │   ├── base.py         # STTProvider, TTSProvider, LLMProvider, EmbeddingProvider
│   │   ├── mock_provider.py
│   │   ├── cloud_openai.py / cloud_gemini.py
│   │   └── local_whisper.py / local_piper.py
│   ├── speech/             # Audio decoding/resampling (16kHz PCM), Phase A buffer, Phase B VAD
│   ├── orchestrator/       # Prompt templates, Tool proposal parser, Guardrail pre-checks
│   ├── rag/                # Document parser, chunker, pgvector retriever (schema "ai")
│   ├── memory/             # Summarizer & long-term semantic memory
│   └── vision/             # OCR & image analysis pipeline (Phase 8)
└── tests/                  # Pytest unit & contract tests
```
