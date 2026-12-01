# Project Progress Tracker — NOVA AIoT

> **Cập nhật lần cuối:** 2026-12-01  
> **Pha hiện tại:** **Phase 3.1 — Real AI Provider Integration, Hardening & Evaluation** *(Complete — Ready for Phase 4 Review Gate)*

---

## Bảng theo dõi Tiến độ Toàn Vòng đời Dự án

| Pha | Tên Pha | Trạng thái | Tỷ lệ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | **Completed (Conditional Approval)** | 100% | Architecture Review Gate *(Approved)* |
| **Phase 1** | Hardware Verification & Development Environment | **Partially Complete (Conditional Approval)** | ~75% | Hardware & Env Gate *(Approved)* |
| **Phase 2** | Java Backend Foundation & Device Simulator | **Completed (Approved)** | 100% | Core Backend & MQTT Gate *(Approved)* |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | **Completed (Mock Integration Verified)** | 100% | Voice MVP Simulator Gate *(Approved)* |
| **Phase 3.1** | Real AI Provider Integration, Hardening & Eval | **Complete (Real Hybrid Verified)** | 100% | **Real AI Voice Gate *(Ready for Review)*** |
| **Phase 4** | ESP32 Robot Integration | Not Started | 0% | Hardware Voice E2E Gate |
| **Phase 5** | Web Application (React + Vite + TS) | Not Started | 0% | Web Dashboard Gate |
| **Phase 6** | Mobile Application (Flutter + Riverpod) | Not Started | 0% | Mobile MVP Gate |
| **Phase 7** | AIoT Smart Hub & Automation Rules | Not Started | 0% | Smart Hub Gate |
| **Phase 8** | Learning, RAG, Vision, Memory & Voice Phase B | Not Started | 0% | Advanced AI Gate |
| **Phase 9** | Digital Twin 3D, Enclosure & Product Finalization | Not Started | 0% | Final Defense Gate |

---

## Nhật ký Cột mốc (Milestones)
- **2026-12-01 (Phase 0 & 1):** Hoàn thành bộ thiết kế, sửa 5 lỗi bảo mật/vận hành ở hạ tầng Mosquitto/PostgreSQL/Validator, xác minh Read-Only `ESP32-S3` trên `COM11`.
- **2026-12-01 (Phase 2 — Hoàn thành M2.0–M2.8):**
  - Sử dụng JDK 21 (`JBR-21.0.5`) tích hợp sẵn trong IntelliJ IDEA + tạo Maven Wrapper (`mvnw.cmd`) trên Spring Boot `4.1.0` BOM.
  - Khởi chạy và kiểm chứng bảo mật thực tế `nova-postgres` (`pgvector:pg16`, cổng `5433`) và `nova-mosquitto` (`2.1.4`, cổng `1883`), bao gồm kiểm chứng password chứa dấu nháy đơn `'`, phân tách quyền DB và ACL Mosquitto 2 chiều.
  - Triển khai Java Modular Monolith (`common`, `audit`, `security`, `user`, `auth`, `robot`, `realtime`, `iot`, `integration.mqtt`), Flyway `V1` & `V2`, RFC 9457 `ProblemDetail`, pass **4/4 Testcontainers Integration Tests** (`mvnw test`).
  - Triển khai & kiểm chứng `Robot Simulator` + `IoT Simulator` (**8/8 `pytest`**) và chạy thông suốt kịch bản **E2E 21 bước thực tế** (`tests/e2e_phase2.py`).
- **2026-12-01 (Phase 3 — Partially Complete, Pending Phase 3 Review Gate):**
  - Đồng bộ OpenAPI 3.1 (`internal-ai-api.v1.yaml` & `public-api.v1.yaml`, pass `openapi-spec-validator`) và tách biệt venv `apps/ai-engine/.venv` (Python 3.13.5).
  - Triển khai Python AI Engine (`FastAPI`, `Mock` + `Gemini`/`OpenAI` + `faster-whisper` CPU INT8 adapters, HS256 `X-Internal-Auth`, RFC 9457, `AudioProcessor`, `TurnOrchestrator`, **8/8 `pytest`**).
  - Triển khai Java `Flyway V3` (`core.conversations`, `core.messages`), `com.nova.integration.ai`, `com.nova.conversation`, và cổng bảo vệ `AiToolExecutionGateway` (**5/5 Testcontainers Suites PASSED**).
  - Chạy thông suốt **E2E 27 bước Phase 3** (`tests/e2e_phase3.py`) + **Hồi quy 21 bước Phase 2** (`tests/e2e_phase2.py`) ở chế độ Mock (`Text p50=59.5ms`, `Voice Phase A p50=95.7ms`). Real Cloud/Local AI Providers giữ trạng thái *Blocked* do chưa có API key / chưa bật tải model.
  - Chi tiết: [phase-3-completion-report.md](./phase-3-completion-report.md).
- **2026-12-01 (Phase 3.1 — Complete, Real Hybrid AI Verified):**
  - Tải & kiểm chứng `Systran/faster-whisper-tiny` (`74.58 MB`, MIT) và `rhasspy/piper-voices` `vi_VN-vais1000-medium` (`63.2 MB`, CC BY 4.0) trên Python `3.13.5`, tắt lại `ALLOW_INFERENCE_MODEL_DOWNLOAD=false`.
  - Kích hoạt thành công `gemini-3.5-flash-lite` (Free Tier + Native Tool Calling; `gemini-2.5-flash` cũ trả `404`), đạt **98.18% Intent Accuracy (`54/55`)**, **100% Tool Selection**, **100% Argument Accuracy**, `0` lỗi bảo mật trên bộ 55 ca tiếng Việt.
  - Chạy thông suốt **Real Hybrid Voice E2E** (`tests/e2e_real_voice_phase3_1.py` + `scripts/run-voice-demo.ps1`) và benchmark thật (`5+5` lượt warm: Text `p50=1591.9ms`, Voice `p50=4448.9ms`, cả cây tiến trình Python `434.23 MB`).
  - Chi tiết: [phase-3.1-completion-report.md](./phase-3.1-completion-report.md).
