# NOVA AIoT — Python AI Engine (`apps/ai-engine`)

> **Trạng thái:** Phase 3.1 (Independent Real Providers, Guardrails & Vietnamese Eval)  
> **Runtime:** Python 3.13.5 (`>=3.12`) + FastAPI + Uvicorn + Pydantic v2

## 1. Vai trò & Ranh giới Kiến trúc

`apps/ai-engine` là dịch vụ AI chuyên biệt trong kiến trúc **Option B (Java + Python)**:

- **Độc quyền thực hiện:** Speech-to-Text (`mock`, `faster-whisper`), LLM + Native Tool Calling (`mock`, `gemini`, `openai`), Vietnamese Text-to-Speech (`mock`, `piper`, `google-cloud-tts`), Orchestration và đề xuất `ProposedToolCall`.
- **Cấm tuyệt đối:** Không xác thực người dùng cuối, không tự ý publish lệnh MQTT tới thiết bị IoT, không ghi vào schema `core.*` của Java.
- **Giao tiếp nội bộ:** Chỉ nhận request từ Java Spring Boot tại `/internal/v1/*` qua `X-Internal-Auth: Bearer <HS256_JWT>` (kiểm tra `iss`, `aud=nova-ai-engine`, `sub`, `exp`). Mọi phản hồi lỗi tuân thủ **RFC 9457 (`application/problem+json`)**.

## 2. Cấu hình Độc lập Theo Từng Capability (Phase 3.1)

Hệ thống cho phép chọn riêng từng provider và **không âm thầm fallback về Mock** khi thiếu key/model:

| Biến môi trường | Lựa chọn | Mặc định dev |
| :--- | :--- | :--- |
| `LLM_PROVIDER` | `mock \| gemini \| openai` | `mock` (`gemini-2.5-flash` / `gpt-4o-mini`) |
| `STT_PROVIDER` | `mock \| faster-whisper` | `mock` (`tiny` / `base` CPU `int8`) |
| `TTS_PROVIDER` | `mock \| piper \| google-cloud-tts` | `mock` (`vi_VN-vais1000-medium` / `vi-VN-Neural2-A`) |

Kiểm tra trạng thái sẵn sàng từng capability tại `GET /internal/v1/health` (`status: UP | DEGRADED`).

## 3. Lệnh Chạy, Kiểm thử & Đánh giá

Từ thư mục gốc `d:\AIOT`:

```powershell
# Chạy kiểm thử unit, integration & contract (bỏ qua real_providers nếu thiếu key/model)
powershell -ExecutionPolicy Bypass -File scripts/ai-engine-test.ps1

# Chạy bộ đánh giá 55 tình huống tiếng Việt (Mock baseline hoặc --provider gemini)
apps/ai-engine/.venv/Scripts/python.exe apps/ai-engine/eval/run_eval.py --provider mock

# Chạy demo giọng nói WAV / Mic / Loa (cần Java 8080 & AI Engine 8000 đang chạy)
powershell -ExecutionPolicy Bypass -File scripts/run-voice-demo.ps1 -Utterance "Bật đèn học giúp tôi"

# Chạy smoke test real provider (chỉ khi đã nạp API key / model thực tế)
$env:NOVA_RUN_REAL_AI_TESTS="1"; apps/ai-engine/.venv/Scripts/pytest.exe -v apps/ai-engine/tests/real_providers
```
