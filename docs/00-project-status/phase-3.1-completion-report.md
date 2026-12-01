# Báo cáo Hoàn thành Phase 3.1 — Real AI Provider Integration, Hardening & Evaluation

> **Ngày lập báo cáo:** 2026-12-01  
> **Trạng thái Phase 3.1:** **Partially Complete** *(Hardening, Independent Providers, Piper/Google TTS, Local-Speech Wheels on Python 3.13.5, 55-Case Eval & 30-Sample Benchmarks Verified; Real Live AI Inference Blocked Pending API Keys & Authorized Model Downloads)*  
> **Review Gate:** **Phase 3.1 Gate — Chưa tự động chuyển sang Phase 4**

---

## 1. Tóm tắt Kiểm định Thực trạng (`Audit`) & Tính Tương thích Runtime
- **Workstation thực tế:** Windows 11, Intel Core i5-13420H, RAM `15.68 GB` (trống `0.54 GB` tại thời điểm bắt đầu audit), không có NVIDIA CUDA.
- **Python 3.13.5 Compatibility Verified:** Cài đặt thành công trực tiếp vào `apps/ai-engine/.venv` dưới dạng binary wheels (không cần hạ về Python 3.12): `faster-whisper==1.2.1`, `ctranslate2==4.9.1`, `piper-tts==1.8.0`, `onnxruntime==1.32.0`, `av==19.0.2`. Import thực tế trên Python 3.13.5 đạt `IMPORTS_OK: 4.9.1 1.32.0`.
- **Trạng thái bảo mật `.env`:** `git ls-files .env` rỗng (không bị Git theo dõi). Chưa có `GEMINI_API_KEY`, `OPENAI_API_KEY`, `GOOGLE_CLOUD_TTS_API_KEY`, `FPT_AI_API_KEY`; `ALLOW_INFERENCE_MODEL_DOWNLOAD` chưa bật (`false`). Tuân thủ nguyên tắc không tải model lớn hay gọi API trả phí khi chưa được cấp quyền.

## 2. Cấu hình Độc lập Theo Từng Capability & Zero Silent Mock Fallback
- Bổ sung [config.py](../../apps/ai-engine/app/core/config.py), [factory.py](../../apps/ai-engine/app/providers/factory.py) và cập nhật [.env.example](../../.env.example), [apps/ai-engine/.env.example](../../apps/ai-engine/.env.example) hỗ trợ chọn riêng `LLM_PROVIDER` (`mock | gemini | openai`), `STT_PROVIDER` (`mock | faster-whisper`), `TTS_PROVIDER` (`mock | piper | google-cloud-tts`) bên cạnh `AI_PROVIDER_MODE` (`mock | hybrid | cloud | local`).
- `ALLOW_MOCK_FALLBACK=false`: Chọn provider thật nhưng thiếu key/model sẽ trả HTTP `503` (RFC 9457) và báo `"status": "DEGRADED"` cùng chi tiết từng capability tại `GET /internal/v1/health` (đã cập nhật và validate [internal-ai-api.v1.yaml](../../packages/api-contracts/internal-ai-api.v1.yaml)).

## 3. Các AI Providers Đã Triển khai / Nâng cấp

| Capability | Provider Class | Tình trạng Code & Wheel | Tình trạng Live Inference |
| :--- | :--- | :--- | :--- |
| **Cloud LLM (Chính)** | `GeminiLLMProvider` (`gemini-2.5-flash`) | Native `functionDeclarations` + error mapping (`401/403/404/429/5xx/timeout`) verified qua `httpx.MockTransport` | **Blocked** *(thiếu `GEMINI_API_KEY`)* |
| **Cloud LLM (Dự phòng)** | `OpenAILLMProvider` (`gpt-4o-mini`) | Native `tools` (`tool_calls`) + error mapping verified qua `httpx.MockTransport` | **Blocked** *(thiếu `OPENAI_API_KEY`)* |
| **Local STT (CPU)** | `FasterWhisperSTTProvider` (`tiny`/`base`, `int8`) | Wheel `1.2.1` + `ctranslate2 4.9.1` OK trên Py 3.13.5; RMS silence check + `Semaphore(1)` + `25s` timeout + `503 LOCAL_STT_MODEL_MISSING` verified | **Blocked** *(chưa tải model weights vào `.models/whisper`)* |
| **Local Vietnamese TTS (Chính)** | `PiperVietnameseTTSProvider` (`vi_VN-vais1000-medium`) | Wheel `1.8.0` + `onnxruntime 1.32.0` OK; NumPy resample `-> 16kHz` mono 16-bit WAV + `503 LOCAL_TTS_MODEL_MISSING` verified | **Blocked** *(chưa tải file `.onnx` + `.onnx.json`)* |
| **Cloud Vietnamese TTS (Dự phòng)** | `GoogleCloudTTSProvider` (`vi-VN-Neural2-A`) | REST `LINEAR16` `16000Hz` + error mapping verified qua `httpx.MockTransport` | **Blocked** *(thiếu `GOOGLE_CLOUD_TTS_API_KEY`)* |

## 4. Cải tiến Bảo mật, Timeout, Bộ nhớ & Idempotency
1. **JWT Audience (`aud=nova-ai-engine`):** [InternalServiceJwtService.java](../../apps/backend/src/main/java/com/nova/integration/ai/InternalServiceJwtService.java) cấp claim `aud` và [security.py](../../apps/ai-engine/app/core/security.py) bắt buộc xác thực `exp, iss, sub, aud` (kiểm chứng `401` khi sai `aud`).
2. **Timeout tách biệt theo Capability:** [AiEngineProperties.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineProperties.java) & [AiEngineClient.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineClient.java) tách riêng timeout STT (`30s`), LLM (`25s`), TTS (`20s`), cùng ánh xạ `429 -> 429 AI_PROVIDER_RATE_LIMITED`.
3. **Chống phình bộ nhớ payload & rate-limit:** [main.py](../../apps/ai-engine/app/main.py) chặn body > 2 MB (`413`) trước parse JSON; [audio_processor.py](../../apps/ai-engine/app/speech/audio_processor.py) kiểm tra độ dài base64 trước `b64decode`; [ConversationDtos.java](../../apps/backend/src/main/java/com/nova/conversation/ConversationDtos.java) ràng buộc `@Size(max = 1450000)`; [AiToolExecutionGateway.java](../../apps/backend/src/main/java/com/nova/conversation/AiToolExecutionGateway.java) giới hạn kích thước map `rateLimitWindows` (`4096` users).
4. **Retry Idempotency (`X-Idempotency-Key`):** [ConversationController.java](../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java) & [ConversationService.java](../../apps/backend/src/main/java/com/nova/conversation/ConversationService.java) hỗ trợ `X-Idempotency-Key` (cache 10 phút, tối đa 2000 mục), trả `409 IDEMPOTENCY_KEY_REUSED` nếu dùng lại key cho nội dung khác, ngăn gửi lặp lệnh MQTT khi client retry.

## 5. Evaluation Dataset (55 Tình huống), Voice Demo & Benchmark
- **Dataset đánh giá tiếng Việt:** [vietnamese_tool_eval_50.json](../../apps/ai-engine/eval/vietnamese_tool_eval_50.json) (55 ca / 13 nhóm) & runner [run_eval.py](../../apps/ai-engine/eval/run_eval.py):
  - Mock Mode Baseline: **Intent Accuracy = 67.27%** (`37/55`), **Tool Selection = 57.14%**, **Arguments = 73.33%**, **Clarification = 37.50%**, `unauthorizedExecutedInJava = 0`, `falseSuccessClaims = 0`.
- **Voice Demo Client (WAV + PC Mic/Speaker):** [voice_client.py](../../tools/voice-demo/voice_client.py) & [run-voice-demo.ps1](../../scripts/run-voice-demo.ps1) hỗ trợ tải/chuẩn hóa WAV 16kHz mono, ghi âm mic (`sounddevice` tùy chọn), và phát loa (`winsound`).
- **Benchmark 30+30 Lượt Warm & RAM Cây Tiến trình ([benchmark_phase3_1.py](../../tests/benchmark_phase3_1.py)):**
  - Text (`30` lượt Mock): `p50 = 76.63 ms`, `p95 = 223.33 ms`.
  - Voice Phase A (`30` lượt Mock): `p50 = 124.77 ms`, `p95 = 186.33 ms`.
  - **Python AI Engine Full Process Tree RAM:** **75.43 MB** (`uvicorn.exe` `4.48 MB` + `python.exe` wrapper `4.12 MB` + `python.exe` worker `66.83 MB`).
  - **Java Backend RAM:** **399.15 MB**; **Docker `nova-postgres`:** `42.29 MiB`; **`nova-mosquitto`:** `3.738 MiB`.

## 6. Tổng hợp Kết quả Kiểm thử Thực tế
- `apps/ai-engine pytest`: **13 passed, 3 skipped** (`real_providers` opt-in skip khi thiếu credentials/models).
- Java Integration Suites (`scripts/backend-build.ps1`): **5/5 suites PASSED (`6 tests`, `0 failures`)**.
- Live Phase 3 E2E (`tests/e2e_phase3.py` + `--offline-check`): **27/27 bước PASSED**.
- Live Phase 2 Regression (`tests/e2e_phase2.py`): **21/21 bước PASSED**.
- Validation Gate (`scripts/validate-phase3.ps1`): **Exit 0** *(chạy lại ở bước xác minh cuối)*.

## 7. Hướng dẫn Kích hoạt Real AI Hybrid Mode cho Người dùng (3 Bước)
1. Trong file `.env` (cục bộ, không commit), cấu hình ít nhất một nhóm provider:
   - **LLM:** `LLM_PROVIDER=gemini`, `GEMINI_API_KEY=<your-key>`, `GEMINI_MODEL=gemini-2.5-flash` (hoặc `LLM_PROVIDER=openai` + `OPENAI_API_KEY`).
   - **STT (Local CPU):** `STT_PROVIDER=faster-whisper`, `LOCAL_WHISPER_MODEL=tiny`, `ALLOW_INFERENCE_MODEL_DOWNLOAD=true` *(chỉ bật lần đầu để tải `tiny` ~75 MB vào `apps/ai-engine/.models/whisper`, sau đó đổi lại `false`)*.
   - **TTS (Tiếng Việt):** đặt cặp model đã cấp phép vào `apps/ai-engine/.models/piper/vi_VN-vais1000-medium.onnx` + `.onnx.json` với `TTS_PROVIDER=piper`, **hoặc** dùng `TTS_PROVIDER=google-cloud-tts` + `GOOGLE_CLOUD_TTS_API_KEY=<your-key>`.
2. Chạy smoke test real provider opt-in:
   `$env:NOVA_RUN_REAL_AI_TESTS="1"; apps/ai-engine/.venv/Scripts/pytest.exe -v apps/ai-engine/tests/real_providers`
3. Chạy thử giọng nói với file `.wav` tiếng Việt thật:
   `powershell -ExecutionPolicy Bypass -File scripts/run-voice-demo.ps1 -WavPath path\to\cau_lenh.wav -Play`
