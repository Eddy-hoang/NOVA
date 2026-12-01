# NOVA AIoT — Python AI Engine (`apps/ai-engine`)

> **Trạng thái:** Phase 3 (Voice Assistant MVP — Phase A Push-to-Talk & Tool Proposals)  
> **Runtime:** Python 3.12+ (`3.13.5` trên workstation hiện tại) + FastAPI + Uvicorn + Pydantic v2

## 1. Vai trò & Ranh giới Kiến trúc

`apps/ai-engine` là dịch vụ AI chuyên biệt trong kiến trúc lai **Option B (Java + Python)**:

- **Độc quyền thực hiện:** Speech-to-Text (STT), Text-to-Speech (TTS), LLM Inference, Orchestration và đề xuất công cụ có cấu trúc (`ProposedToolCall`).
- **Cấm tuyệt đối:** Không xác thực người dùng cuối, không tự ý publish lệnh MQTT tới thiết bị IoT, không ghi vào schema `core.*` của Java.
- **Giao tiếp nội bộ:** Chỉ nhận request từ Java Spring Boot tại `/internal/v1/*` qua `X-Internal-Auth: Bearer <HS256_JWT>`. Mọi phản hồi lỗi đều chuẩn hóa theo **RFC 9457 (`application/problem+json`)**.

## 2. Cấu trúc Thư mục

```text
apps/ai-engine/
├── app/
│   ├── api/v1/          # /internal/v1/health, /speech/stt, /speech/tts, /orchestrator/*
│   ├── core/            # config, structured JSON logging, HS256 JWT guard, RFC 9457 exceptions
│   ├── orchestrator/    # bounded context builder, agent pipeline, honest response builder
│   ├── providers/       # AIProvider interfaces + Mock / Gemini / OpenAI / faster-whisper adapters
│   ├── schemas/         # Pydantic v2 models khớp internal-ai-api.v1.yaml
│   ├── speech/          # In-memory WAV/PCM_S16LE validator (16kHz, mono, <= 1MB, <= 30s)
│   └── tools/           # Allowlist 6 Phase-3 tools & strict JSON schema validators
├── tests/               # unit, integration & OpenAPI contract alignment tests
├── pyproject.toml
├── requirements.lock
└── .env.example
```

## 3. Cài đặt & Chạy Local

Từ thư mục gốc repo `d:\AIOT`:

```powershell
# 1. Tạo venv riêng cho AI Engine & cài core + test (0 API cost)
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-setup.ps1

# 2. (Tùy chọn) Cài Cloud SDK khi có API key
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-setup.ps1 -Extras cloud

# 3. (Tùy chọn) Cài faster-whisper CPU INT8 cho STT local
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-setup.ps1 -Extras local-speech

# 4. Chạy pytest cho AI Engine
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-test.ps1

# 5. Khởi động dịch vụ nội bộ trên 127.0.0.1:8000 (nạp từ .env gốc)
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-run.ps1
```

## 4. Provider Modes

| Biến môi trường | Giá trị | Hành vi |
| :--- | :--- | :--- |
| `AI_PROVIDER_MODE` | `mock` *(mặc định dev/CI)* | Dùng `MockLLMProvider`, `MockSTTProvider`, `MockTTSProvider` (`simulated=true`, không gọi API ngoài). |
| `AI_PROVIDER_MODE` | `cloud` | Dùng `GeminiLLMProvider` (hoặc `OpenAILLMProvider` nếu `AI_LLM_PROVIDER=openai`). Thiếu API key trả `503 AI_PROVIDER_NOT_CONFIGURED` (không tự động trừ tiền). |
| `AI_PROVIDER_MODE` | `local` | Cho phép bật `AI_STT_PROVIDER=faster_whisper` (CPU `int8`, lazy-load). |
| `ALLOW_INFERENCE_MODEL_DOWNLOAD` | `false` *(mặc định)* | Chặn tự động tải model local lớn khi chưa được cho phép. |
