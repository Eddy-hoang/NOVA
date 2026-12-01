# Báo cáo Hoàn thành Phase 3 — Python AI Engine & Voice Assistant MVP (Phase A)

> **Ngày lập báo cáo:** 2026-12-01  
> **Trạng thái Phase 3:** **Partially Complete** *(Mock Mode E2E & Guardrails Verified; Real Cloud/Local AI Providers Blocked Pending API Keys / Model Download)*  
> **Review Gate:** **Phase 3 Review Gate — Ready for Review (Không tự động chuyển sang Phase 4)**

---

## 1. Tóm tắt Điều hành (Executive Summary)
Phase 3 đã triển khai hoàn chỉnh dịch vụ **Python AI Engine (`apps/ai-engine`)** sử dụng kiến trúc **Provider Abstraction**, kết nối an toàn với **Java Spring Boot Backend (`apps/backend`)** qua giao thức nội bộ `/internal/v1/*` (`X-Internal-Auth` HS256 JWT) và lưu trữ hội thoại vào PostgreSQL (`core.conversations`, `core.messages` qua `Flyway V3`).

Luồng **Voice Assistant Phase A (Push-to-Talk, half-duplex)** và **AI Tool Calling Guardrails** đã được kiểm chứng end-to-end trong **Mock Mode** với `Robot Simulator` (WebSocket), `IoT Simulator` (MQTT Mosquitto), và `PostgreSQL`. Vì workstation chưa được cấu hình `GEMINI_API_KEY` / `OPENAI_API_KEY` và chưa bật tải model local lớn, Phase 3 được báo cáo trung thực là **`Partially Complete`**.

## 2. Tuân thủ Ranh giới Kiến trúc (`AGENTS.md` / Option B)
- **Java Backend (`apps/backend`)** giữ toàn quyền xác thực JWT, phân tách tenant, lưu lịch sử hội thoại, kiểm soát `AiToolExecutionGateway`, gửi lệnh MQTT/WebSocket, chờ ACK và ghi `core.audit_logs`.
- **Python AI Engine (`apps/ai-engine`)** chỉ xử lý AI (`STT`, `LLM`, `TTS`, `Orchestrator`) và đề xuất `ProposedToolCall`; tuyệt đối không publish MQTT, không ghi trực tiếp vào schema `core.*`.
- Không chạy song song Spring AI, không bật Redis, không cài PyTorch/CUDA/LangChain/LangGraph/OpenCV.

## 3. Đồng bộ Hợp đồng OpenAPI 3.1
- [internal-ai-api.v1.yaml](../../packages/api-contracts/internal-ai-api.v1.yaml): Bổ sung `POST /internal/v1/orchestrator/respond`, `allowedRobots` (`RobotContextSummary`), `ExecutedToolResultItem`, và các trường metadata (`simulated`, `latencyMs`, `channels`, `contentType`, `usage`).
- [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml): Bổ sung `GET /api/v1/conversations/{conversationId}/messages`, `POST /api/v1/conversations/{conversationId}/voice-turn`, và các schema phản hồi tương ứng.
- Cả hai file đều vượt qua `openapi-spec-validator --schema 3.1.0` (`exit code 0`).

## 4. Môi trường Python AI Engine (`apps/ai-engine`)
- Khởi tạo môi trường ảo tách biệt tại `apps/ai-engine/.venv` trên **Python 3.13.5** (giữ nguyên `.venv-tools` và `tools/.venv-sim`).
- Khai báo phụ thuộc rõ ràng trong [pyproject.toml](../../apps/ai-engine/pyproject.toml) (`core`, `test`, `cloud`, `local-speech`, `dev`) và khóa phiên bản tại [requirements.lock](../../apps/ai-engine/requirements.lock).
- Thêm `apps/ai-engine/.venv/` vào `.gitignore`.

## 5. Cấu trúc & Chức năng `apps/ai-engine`
- `app/core/`: [config.py](../../apps/ai-engine/app/core/config.py), [security.py](../../apps/ai-engine/app/core/security.py) (HS256 JWT + `_decode_secret`), [logging.py](../../apps/ai-engine/app/core/logging.py), [exceptions.py](../../apps/ai-engine/app/core/exceptions.py) (RFC 9457 `application/problem+json`).
- `app/speech/audio_processor.py`: Kiểm tra base64, dung lượng <= 1 MB, định dạng `WAV` / `PCM_S16LE` 16kHz mono 16-bit, thời lượng <= 30s, xử lý hoàn toàn trên RAM.
- `app/tools/`: Allowlist 6 công cụ Phase 3 (`iot.list_devices`, `iot.get_device_status`, `iot.set_power`, `robot.get_status`, `robot.set_volume`, `robot.set_brightness`).
- `app/orchestrator/`: Giới hạn lịch sử (`ai_max_history_messages`), lọc bỏ tool ngoài allowlist, tổng hợp phản hồi trung thực từ `ExecutedToolResultItem`.

## 6. Trạng thái các AI Providers
| Capability | Mock Mode | Cloud Adapter | Local Adapter |
| :--- | :--- | :--- | :--- |
| **LLM / Tool Calling** | **Verified** (`MockLLMProvider`) | Implemented (`GeminiLLMProvider`, `OpenAILLMProvider`) — *Blocked: thiếu API key* | Deferred |
| **STT (Phase A)** | **Verified** (`MockSTTProvider`) | Planned / Future | Implemented (`FasterWhisperSTTProvider`, CPU `int8`) — *Blocked: `ALLOW_INFERENCE_MODEL_DOWNLOAD=false`* |
| **TTS (Phase A)** | **Verified** (`MockTTSProvider`, WAV 16kHz) | Planned / Future | Deferred |

## 7. Database Migration (`V3`) & Mô hình Dữ liệu
- Thêm [V3__add_conversations_and_messages.sql](../../apps/backend/src/main/resources/db/migration/V3__add_conversations_and_messages.sql) tạo `core.conversations` và `core.messages` với khóa ngoại cô lập theo `(tenant_id, id)`.
- Không sửa `V1` hoặc `V2`. Không tạo bảng trong schema `ai.*` ở Phase 3.

## 8. Tích hợp Java ↔ Python (`com.nova.integration.ai`)
- [AiEngineProperties.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineProperties.java) & cấu hình `nova.ai` trong [application.yml](../../apps/backend/src/main/resources/application.yml).
- [InternalServiceJwtService.java](../../apps/backend/src/main/java/com/nova/integration/ai/InternalServiceJwtService.java) cấp JWT HS256 (`iss=nova-aiot-backend`, `sub=nova-backend`, TTL 120s).
- [AiEngineClient.java](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineClient.java) dùng `RestClient` HTTP/1.1 với connect timeout (`2000ms`), read timeout (`15000ms`), và chuyển đổi lỗi mạng/5xx thành `503 AI_ENGINE_UNAVAILABLE` / `504 AI_ENGINE_TIMEOUT`.

## 9. Cổng Bảo vệ Tool Calling (`AiToolExecutionGateway`)
Triển khai đủ 5 bước bảo mật tại [AiToolExecutionGateway.java](../../apps/backend/src/main/java/com/nova/conversation/AiToolExecutionGateway.java):
1. Chỉ dùng `userId` & `tenantId` từ `CurrentUser` (Spring Security JWT).
2. Kiểm tra allowlist độc lập phía Java + chặn vượt quá `maxToolCallsPerTurn` (`3`).
3. Validate chặt kiểu UUID / boolean / khoảng `[0, 100]` và kiểm tra quyền sở hữu qua `IotDeviceService` / `RobotService`.
4. Giới hạn tần suất theo user (60 calls / 60s).
5. Với `iot.set_power`: gửi lệnh MQTT qua `IotDeviceService.sendCommand` và chờ ACK tới `ackWaitMs` (`2500ms`), ghi `core.audit_logs` cho mọi outcome (`ACKNOWLEDGED`, `PENDING_ACK`, `DENIED`, `FAILED`, `TIMEOUT`).

## 10. Endpoints Hội thoại & Thoại Phase A (`com.nova.conversation`)
- `GET /api/v1/conversations`
- `POST /api/v1/conversations`
- `GET /api/v1/conversations/{conversationId}/messages`
- `POST /api/v1/conversations/{conversationId}/messages`
- `POST /api/v1/conversations/{conversationId}/voice-turn`
- Sử dụng `TransactionTemplate` ở `ConversationService` để không giữ PostgreSQL connection trong lúc chờ HTTP AI Engine hay MQTT ACK.

## 11. Scripts & Tự động hóa (`scripts/`)
- [ai-engine-setup.ps1](../../scripts/ai-engine-setup.ps1)
- [ai-engine-run.ps1](../../scripts/ai-engine-run.ps1)
- [ai-engine-test.ps1](../../scripts/ai-engine-test.ps1)
- [run-voice-demo.ps1](../../scripts/run-voice-demo.ps1)
- [validate-phase3.ps1](../../scripts/validate-phase3.ps1)

## 12. Kết quả Kiểm thử Python AI Engine (`pytest`)
- Lệnh chạy: `apps/ai-engine/.venv/Scripts/pytest.exe -v apps/ai-engine/tests`
- Kết quả: **8/8 test cases PASSED** (`unit`, `integration`, `contract`).

## 13. Kết quả Kiểm thử Tích hợp Java (`Testcontainers`)
- Lệnh chạy: `scripts/backend-build.ps1` (`./mvnw test`, `pgvector/pgvector:pg16`).
- Kết quả: **5/5 test suites PASSED** (`6 test methods`, `0 failures`, `0 errors`):
  - `TenantMigrationTest` (cập nhật xác nhận Flyway tới `V3`)
  - `AuthIntegrationTest`
  - `IotCommandIntegrationTest`
  - `RobotAndSecurityIntegrationTest`
  - `ConversationAndAiToolIntegrationTest`

## 14. Kết quả Kiểm thử E2E 27 Bước (`tests/e2e_phase3.py`)
Chạy thực tế trên Docker `nova-postgres` + `nova-mosquitto`, Java Backend (`8080`), Python AI Engine (`8000`, `mock`), Robot Simulator (WS) và IoT Simulator (MQTT):
- **27/27 bước PASSED**: sức khỏe hệ thống, từ chối `/speech/tts` thiếu internal JWT (`401`), đăng ký/cô lập tenant, ghép đôi Robot (`ONLINE`), kết nối Smart Light MQTT, tạo & liệt kê conversation, chặn cross-tenant conversation (`404`), chat đa lượt + lưu DB, bật/tắt đèn qua ngôn ngữ tự nhiên + nhận MQTT ACK (`power=ON`/`OFF`), điều chỉnh âm lượng Robot qua ngôn ngữ tự nhiên (`volume=65`), chặn unknown tool (`[SIMULATE_UNKNOWN_TOOL]`), từ chối Prompt Injection nhắm UUID tenant B (`DENIED`), **Voice Turn Phase A** (WAV 16kHz -> STT -> Tool + ACK -> TTS WAV hợp lệ), từ chối audio lỗi (`400`), kiểm chứng `core.*` qua `nova_core_app`, và **Step 27 Resilience** (tắt AI Engine -> chat trả `503 AI_ENGINE_UNAVAILABLE` trong khi `/api/v1/devices` vẫn trả `200`).

## 15. Kiểm thử Hồi quy Phase 2 (`tests/e2e_phase2.py`)
- Chạy ngay trên cùng cụm dịch vụ đã tích hợp Phase 3.
- Kết quả: **21/21 bước PASSED** — không phát hiện hồi quy.

## 16. Đo lường Độ trễ & Tài nguyên (Benchmarks)
Đo ở chế độ `AI_PROVIDER_MODE=mock` (5 lượt warm text + 5 lượt warm voice E2E):
- **Text Turn Latency:** `p50 = 59.5 ms`, `p95 = 67.8 ms`
- **Voice Turn Phase A Latency:** `p50 = 95.7 ms`, `p95 = 108.1 ms`
- **RAM Process Snapshot:** Java Backend (`-Xms128m -Xmx512m`) = **401.6 MB**; tiến trình launcher `uvicorn.exe` = **4.5 MB**; Docker `nova-postgres` = **40.86 MiB / 512 MiB**; `nova-mosquitto` = **3.605 MiB / 128 MiB**.

## 17. Kiểm chứng Bảo mật Thực tế
- Thiếu `X-Internal-Auth` vào `/internal/v1/speech/tts` -> `401 Unauthorized`.
- Truy cập conversation của tenant khác -> `404 CONVERSATION_NOT_FOUND`.
- Prompt injection chèn UUID thiết bị tenant khác -> Java `AiToolExecutionGateway` trả `DENIED`, không phát sinh lệnh MQTT tới thiết bị B, ghi `audit_logs`.
- Công cụ ngoài allowlist (`system.exec_shell`) -> bị chặn ở cả Python và Java (`DENIED` + `audit_logs`).

## 18. Danh sách Thành phần Chưa kiểm thử / Blocked
- **Cloud LLM (`Gemini` / `OpenAI`) Live Inference & Tool Accuracy:** **Not Verified / Blocked** *(chưa có API key hợp lệ trong `.env`)*.
- **Local STT (`faster-whisper` CPU INT8):** **Not Verified / Blocked** *(chưa cài extra `local-speech` và `ALLOW_INFERENCE_MODEL_DOWNLOAD=false`)*.
- **Real Vietnamese TTS Audio Quality:** **Not Verified / Blocked**.
- **Physical ESP32-S3 Microphone / Speaker Integration:** Thuộc **Phase 4** (chưa đụng firmware ESP32 ở Phase 3).

## 19. Tài liệu đã Cập nhật
- [apps/ai-engine/README.md](../../apps/ai-engine/README.md)
- [ai-engineering.md](../05-engineering/ai-engineering.md)
- [project-progress.md](./project-progress.md)

## 20. Đánh giá Độ sẵn sàng (Readiness Assessment)
- **Kiến trúc & Tích hợp Hệ thống (Mock Baseline):** **Sẵn sàng** để tiến hành ghép nối AI provider thực tế hoặc bước vào Phase 4 khi bổ sung API key / cho phép tải model.
- **Chất lượng AI Tiếng Việt Thực tế:** **Chưa đánh giá** (cần bổ sung key/model để benchmark WER & Tool Calling accuracy).

## 21. Khuyến nghị cho Bước Tiếp theo (Phase 3 Review Gate -> Phase 4)
1. Nếu muốn kiểm chứng Cloud AI trước khi sang Phase 4: điền `GEMINI_API_KEY` (hoặc `OPENAI_API_KEY`) vào `.env`, cài `-Extras cloud`, đổi `AI_PROVIDER_MODE=cloud` và chạy thử 1 lượt demo qua `scripts/run-voice-demo.ps1`.
2. Sau khi duyệt Phase 3 Gate, chuyển sang **Phase 4 — ESP32-S3 Physical Robot Integration** (giữ nguyên nguyên tắc verify chân GPIO/LCD/Camera/Audio trước khi flash).

## 22. Xác nhận Cổng Kiểm định Tổng thể
- Kết quả cuối cùng sẽ được xác nhận trực tiếp qua lệnh `powershell -ExecutionPolicy Bypass -File scripts/validate-phase3.ps1`.
