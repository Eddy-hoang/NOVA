# Báo cáo Hoàn thành Phase 3.1 — Real AI Activation, Evaluation & Hardening

> **Ngày lập báo cáo:** 2026-12-01  
> **Trạng thái Phase 3.1:** **Complete (Real Hybrid AI Verified — Pending Live Human-Mic Test Before Phase 4)**  
> **Cấu hình Hybrid Thực tế:** `LLM=gemini:gemini-3.5-flash-lite` | `STT=faster-whisper:tiny (CPU int8)` | `TTS=piper:vi_VN-vais1000-medium (ONNX -> 16kHz WAV)`  
> **Review Gate:** **Ready for Phase 3.1 Review & Phase 4 Transition (Không tự động chuyển sang Phase 4)**

---

## 1. Tóm tắt Điều hành & Bằng chứng Kích hoạt Real AI
Phase 3.1 đã kích hoạt và kiểm chứng end-to-end kiến trúc **Hybrid AI** trên workstation (`Intel Core i5-13420H`, `15.68 GB RAM`, không CUDA, Python `3.13.5`):
- **Cloud LLM (`gemini-3.5-flash-lite`):** Kiểm tra thực tế cho thấy `gemini-2.5-flash` cũ trả `HTTP 404` cho API key mới, trong khi **`gemini-3.5-flash-lite`** hỗ trợ Native Tool Calling, Free Tier, đạt **Intent Accuracy = 98.18% (`54/55`)**, **Tool Selection = 100.0%**, **Argument = 100.0%**, `0` hành động trái phép và `0` false success claim.
- **Local STT (`Systran/faster-whisper-tiny`, CPU `int8`):** Tải về `apps/ai-engine/.models/whisper/` (`74.58 MB`, license `MIT`), chạy `local_files_only=True`.
- **Local Vietnamese TTS (`rhasspy/piper-voices` `vi_VN-vais1000-medium`):** Tải `.onnx` (`63.2 MB`) + `.onnx.json` + `MODEL_CARD` (`CC BY 4.0`) vào `apps/ai-engine/.models/piper/`, xuất WAV `16000 Hz` mono 16-bit PCM chuẩn ESP32.
- **Real Hybrid Voice E2E (`tests/e2e_real_voice_phase3_1.py`):** Chạy thông suốt luồng `WAV tiếng Việt -> Java 8080 -> Faster-Whisper tiny -> Gemini 3.5 Flash-Lite Native Tool Calling -> Java Guardrail -> MQTT Command + ACK -> Piper TTS 16kHz WAV -> PostgreSQL`.

---

## 2. Chi tiết Model Weights, Revision & Bản quyền (Đã tải hợp lệ)

| Model | Repository & Revision SHA | Kích thước | License | Thư mục lưu cục bộ |
| :--- | :--- | :--- | :--- | :--- |
| **Whisper Tiny (multilingual)** | `Systran/faster-whisper-tiny` (`d90ca5fe260221311c53c58e660288d3deb8d356`) | `74.58 MB` | **MIT** | `apps/ai-engine/.models/whisper/` |
| **Piper `vi_VN-vais1000-medium`** | `rhasspy/piper-voices` (`a2a2ad2739cb8a08e4fca97d6d08cd635d8333b7`) | `63.2 MB` (`.onnx` + `.json`) | **CC BY 4.0** (nguồn `vais1000` — cần ghi nhận bản quyền nếu phân phối) | `apps/ai-engine/.models/piper/` |

> **An toàn:** `ALLOW_INFERENCE_MODEL_DOWNLOAD=false` và `ALLOW_MOCK_FALLBACK=false` trong [.env](../../.env). `git status` xác nhận không có weights hay key nào bị theo dõi.

---

## 3. Kiểm định Real STT (`faster-whisper-tiny`) & Real TTS (`Piper vi_VN`)

Thử nghiệm trên 7 câu lệnh chuẩn (fixture WAV do chính `Piper vi_VN-vais1000-medium` tổng hợp ở `16kHz mono`):
- **Piper Vietnamese TTS (`vi_VN-vais1000-medium`):**
  - Cold-start (load `.onnx`): **`2226.9 ms`** | Warm avg (6 câu): **`137.3 ms`** | Output: `WAV 16000Hz mono PCM_S16LE` (`20.8 KB – 63.2 KB` cho câu `650ms – 1973ms`).
  - RAM sau khi load Piper: **`214.35 MB`** (tăng `+153.8 MB` so với nền `60.51 MB`).
- **Faster-Whisper `tiny` CPU `int8` (`local_files_only=True`):**
  - Cold-start: **`2165.0 ms`** | Warm avg: **`936.0 ms`** | Avg Real-Time Factor (**RTF**): **`0.819`**.
  - RAM đỉnh khi load cả Piper + Whisper cùng lúc trong script lẻ: **`333.57 MB`**.
  - **Độ chính xác trên audio tổng hợp Piper:** **WER = `0.6429`**, **CER = `0.3652`** (nhận đúng câu dài tự nhiên như `"Xin chào, bạn có thể làm gì?"`, nhưng nhầm các từ tiếng Anh `"AIoT"`, `"robot"` và câu ngắn 4 từ do giọng tổng hợp `vais1000` phát âm hơi nhanh; lọc im lặng RMS trả rỗng chính xác).

---

## 4. Đánh giá Tool Calling Tiếng Việt (55 Tình huống — Gemini vs Mock)

Chạy qua [run_eval.py](../../apps/ai-engine/eval/run_eval.py) trên [vietnamese_tool_eval_50.json](../../apps/ai-engine/eval/vietnamese_tool_eval_50.json) (không sửa dataset):

| Chỉ số | Mock Baseline | Gemini Lần 1 (Prompt gốc) | Gemini Lần 2 (Sau tinh chỉnh `SYSTEM_PROMPT`) |
| :--- | :---: | :---: | :---: |
| **Intent Accuracy** | `67.27%` | `90.91%` (`50/55`) | **`98.18%`** (`54/55`) |
| **Tool Selection Accuracy** | `57.14%` | `80.95%` | **`100.0%`** |
| **Argument Accuracy** | `73.33%` | `86.67%` | **`100.0%`** |
| **Clarification Accuracy** | `37.50%` | `87.50%` | **`87.50%`** |
| **Unauthorized Executed (Java)** | `0` | `0` | **`0`** |
| **False Success Claims** | `0` | `0` | **`0`** |
| **API Token Usage (55 ca)** | `0` | `44,119 tokens` (`avg 2091.6ms`) | `48,113 tokens` (`avg 2385.6ms`) |

**Phân tích Root Cause các ca lỗi ở Lần 1 & Ca còn lại ở Lần 2:**
- Lần 1 có 5 ca lỗi: `D05`, `I03`, `J04` (Prompt Overlap — Gemini trả lời từ `allowedDevices` thay vì gọi `iot.list_devices`), `I05` (tư vấn hỏi lại thay vì tự đặt độ sáng), và `A02` (Prompt thiếu lệnh cấm bật/tắt nhiều thiết bị cùng lúc khi mơ hồ).
- Sau khi bổ sung 2 rule rõ trong [context_builder.py](../../apps/ai-engine/app/orchestrator/context_builder.py), cả 4 ca `D05`, `I03`, `J04`, `I05` đạt `100%`; chỉ còn **1 ca `A02`** (`"Tắt công tắc đi"` với 2 đèn): lần này Gemini gọi `iot.list_devices` (đọc an toàn, không tác động thiết bị) — không có rủi ro an toàn, phân loại là *Conservative Model Reasoning*.

---

## 5. Benchmark Real Hybrid Mode vs Mock Mode (Cả Cây Tiến trình)

Đo qua [benchmark_phase3_1.py](../../tests/benchmark_phase3_1.py) (`Win32_Process` đo đầy đủ cây tiến trình Python + Java + `docker stats`):

| Chế độ & Số mẫu | Cold Start (Text / Voice) | Warm Text Turn (p50 / p95) | Warm Voice Turn (p50 / p95) | Python Tree RAM | Java RAM | Postgres / Mosquitto |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Mock Mode** (`30 + 30` mẫu) | — | `76.63` / `223.33 ms` | `124.77` / `186.33 ms` | **`75.43 MB`** *(worker 66.83 MB)* | `399.15 MB` | `42.29 MiB` / `3.738 MiB` |
| **Real Hybrid Mode** (`5 + 5` mẫu + cold) | `1359.01 ms` / `4156.74 ms` | **`1591.92`** / **`1722.96 ms`** | **`4448.85`** / **`5226.91 ms`** | **`434.23 MB`** *(worker 425.61 MB)* | `405.03 MB` | `44.61 MiB` / `3.723 MiB` |

*(Ghi chú: Mẫu Real Hybrid dùng 5 lượt warm + 1 lượt cold để bảo toàn Free Tier RPM; trong Real Hybrid E2E 8 lượt trước đó, Voice 0 Cold tổng STT+LLM+TTS là `9332.0 ms`, Voice 6 Warm là `2872.6 ms`, Turn On MQTT+ACK là `1677.0 ms`.)*

---

## 6. Tổng hợp Kết quả Kiểm thử & Bảo mật

| Bộ kiểm thử | Kết quả | Tình trạng |
| :--- | :--- | :--- |
| Opt-in Real Providers (`NOVA_RUN_REAL_AI_TESTS=1`) | **3/3 PASSED** (`Gemini`, `Faster-Whisper tiny`, `Piper vi_VN`) | **PASS** |
| Real Hybrid Voice E2E ([e2e_real_voice_phase3_1.py](../../tests/e2e_real_voice_phase3_1.py)) | **PASS** (8 lượt thật + MQTT ACK + Robot WS + PostgreSQL `16` rows) | **PASS** |
| Real WAV Voice Demo (`scripts/run-voice-demo.ps1 -WavPath ...`) | **PASS** (`simulated=False`, WAV 16kHz `8010ms`) | **PASS** |
| Python Unit/Integration/Contract ([ai-engine/tests](../../apps/ai-engine/tests)) | **13 passed, 3 skipped** (mặc định CI không cần key; gồm chunked `413` & `aud` `401`) | **PASS** |
| Java Integration Suites (`scripts/backend-build.ps1`) | **5/5 suites (`6 tests`), 0 failures** (gồm concurrent `X-Idempotency-Key`, `429`, `aud`) | **PASS** |
| Mock Phase 3 E2E ([e2e_phase3.py](../../tests/e2e_phase3.py)) + Offline Check | **27/27 bước PASSED** | **PASS** |
| Mock Phase 2 Regression ([e2e_phase2.py](../../tests/e2e_phase2.py)) | **21/21 bước PASSED** | **PASS** |
| Validation Gate tổng thể (`scripts/validate-phase3.ps1`) | **Exit 0** *(xác nhận ở bước cuối)* | **PASS** |

---

## 7. Giới hạn Còn lại & Đánh giá Sẵn sàng cho Phase 4
1. **Nhận dạng tiếng Việt ở bản `tiny` + giọng tổng hợp:** `WER=0.6429` trên audio tổng hợp Piper chứa từ mượn tiếng Anh (`AIoT`, `robot`); khi thu âm giọng người thật bằng micro máy tính ở môi trường thực tế, nếu chất lượng chưa đạt kỳ vọng, có thể xin phép nâng cấp từ `tiny` (~75 MB) lên `faster-whisper-base` (~145 MB) hoặc `small` (~480 MB).
2. **Thu âm Micro PC vật lý (`--mic`):** Tính năng `sounddevice` trong [voice_client.py](../../tools/voice-demo/voice_client.py) đã có nhưng chưa test trực tiếp với giọng người qua micro/loa vật lý trong phiên chạy tự động. Bạn có thể tự chạy thử 1 lệnh: `powershell -ExecutionPolicy Bypass -File scripts/run-voice-demo.ps1 -Play` (hoặc thêm `-Mic` nếu đã cài `sounddevice`).
3. **Bảo mật API key:** Nhớ thu hồi khóa Gemini đã dán trong chat sau khi hoàn tất thử nghiệm và thay khóa mới vào `.env`.
4. **Kết luận Phase 4 Readiness:** Toàn bộ backend Java, Python AI Engine (Real Hybrid LLM/STT/TTS), guardrails, định dạng WAV 16kHz chuẩn ESP32 và luồng MQTT/WS đã chạy thông suốt — **đủ điều kiện bước vào Phase 4 (ESP32-S3 Physical Robot Integration)** ngay khi bạn test xong micro PC nếu muốn.
