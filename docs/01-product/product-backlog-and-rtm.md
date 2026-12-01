# Product Backlog, Acceptance Criteria & Requirements Traceability Matrix (RTM)

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline

---

## 1. Product Backlog & User Stories (MVP đến Phase 9)

### Epic 1 — Nền tảng & Xác thực (Phase 2)
- **US-01:** Là người dùng mới, tôi muốn đăng ký và đăng nhập tài khoản an toàn để quản lý robot và thiết bị riêng tư.
  - *Acceptance Criteria:* Email duy nhất; password lưu hash; trả JWT Access + Refresh token; truy cập tài nguyên người khác trả `403` theo RFC 9457.
- **US-02:** Là kỹ sư vận hành, tôi muốn phân quyền DB tách biệt `core` và `ai` để không có dịch vụ nào truy cập trái phép dữ liệu của nhau.
  - *Acceptance Criteria:* `nova_core_app` không đọc/ghi được schema `ai`; `nova_ai_app` không đọc/ghi được schema `core`.

### Epic 2 — Điều khiển IoT & Simulator-First (Phase 2 & 7)
- **US-03:** Là người dùng, tôi muốn thêm thiết bị đèn học và bật/tắt từ Web/Mobile để kiểm soát bàn học.
  - *Acceptance Criteria:* Phát lệnh REST → Java kiểm tra quyền → publish MQTT QoS 1 → `iot-simulator` nhận và trả `ACK` → UI cập nhật trạng thái thực tế trong < 1s trên LAN.
- **US-04:** Là nhà phát triển, tôi muốn chạy `iot-simulator` và `robot-simulator` bằng Docker/Python để phát triển và test E2E ngay cả khi chưa có phần cứng ESP32-S3.

### Epic 3 — Voice AI Companion MVP (Phase 3 & 4)
- **US-05:** Là sinh viên, tôi muốn nhấn nút nói *"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"* để robot vừa bật đèn vừa đếm giờ học và trả lời lại bằng giọng nói.
  - *Acceptance Criteria:*
    1. Robot (hoặc Simulator) gửi audio Push-to-talk (Phase A) qua WSS tới Java.
    2. Java xác thực phiên, chuyển sang Python `/internal/v1/speech/stt` và `/internal/v1/orchestrator/turn`.
    3. Python trả về 2 Proposed Tool Calls (`iot.control_device` và `learning.start_pomodoro`).
    4. Java kiểm tra quyền sở hữu đèn, publish MQTT bật đèn + đợi ACK, tạo phiên Pomodoro trong `core.pomodoro_sessions`.
    5. Java tổng hợp kết quả thực tế (đèn đã bật thành công hay thất bại), gọi Python TTS và trả audio + text đồng bộ về Robot, Web, Mobile.

### Epic 4 — Trợ lý Học tập & RAG (Phase 2, 5, 6, 8)
- **US-06:** Là sinh viên, tôi muốn xem đồng hồ Pomodoro và lịch sử hội thoại trên Web (React + Vite) và Mobile (Flutter).
- **US-07:** Là sinh viên, tôi muốn tải file PDF bài giảng lên để hỏi đáp theo tài liệu (RAG) và xem trích dẫn trang/đoạn nguồn.

### Epic 5 — Digital Twin 3D & Đóng gói (Phase 9)
- **US-08:** Là người dùng Web Dashboard, tôi muốn xem mô hình 3D glTF của robot NOVA phản ánh trạng thái thực (`LISTENING`, `SPEAKING`, `POMODORO`) qua Three.js/WebGL.

---

## 2. Requirements Traceability Matrix (RTM)

> Bảng này truy vết từ Yêu cầu (`PRD` / `SRS`) → Thiết kế (`HLD/LLD/DB`) → Hợp đồng (`OpenAPI/Protocol`) → Kiểm thử mục tiêu.

| SRS ID | Mô tả tóm tắt | Thiết kế (HLD / LLD / DB) | Hợp đồng (OpenAPI / Schema) | Pha triển khai | Chiến lược Kiểm thử |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `FR-AUTH-01..04` | Đăng ký, đăng nhập JWT, RBAC, RFC 9457 | `HLD`, `LLD (auth, security)`, `core.users`, `core.refresh_tokens` | `public-api.v1.yaml` (`/auth/*`) | Phase 2 | JUnit + MockMvc + Testcontainers PG |
| `FR-ROBOT-01..03` | Ghép nối & quản lý trạng thái Robot | `LLD (robot)`, `core.robots` | `public-api.v1.yaml` (`/robots/*`), `ws-event.schema.json` | Phase 2 / 4 | JUnit + Robot Simulator IT |
| `FR-IOT-01..04` | Quản lý thiết bị IoT, lệnh MQTT, ACK, Audit | `LLD (iot)`, `core.iot_devices`, `core.audit_logs` | `public-api.v1.yaml` (`/devices/*`), `mqtt-command/ack.schema.json` | Phase 2 / 7 | Testcontainers (PostgreSQL + Mosquitto) + IoT Simulator |
| `FR-CONV-01..03` | Lưu hội thoại & Voice Phase A / Phase B | `LLD (conversation)`, `uml-and-sequences`, `core.conversations/messages` | `public-api.v1.yaml`, `ws-audio-control.schema.json` | Phase 3 / 4 | Integration Test + Audio fixture replay |
| `FR-LEARN-01..03` | Pomodoro Timer, Scheduler, Reminders | `LLD (learning)`, `core.pomodoro_sessions`, `core.reminders` | `public-api.v1.yaml` (`/learning/*`), `ws-event.schema.json` | Phase 2 / 5 / 6 | JUnit + Scheduler integration test |
| `FR-AUTO-01` | Luật tự động hóa theo trigger | `LLD (automation)`, `core.automation_rules` | `public-api.v1.yaml` (`/automations/*`) | Phase 7 | JUnit + Mosquitto IT |
| `FR-AI-01..03` | STT, TTS, LLM Orchestrator & Tool Proposal | `LLD (ai-engine)`, `ai-engineering.md` | `internal-ai-api.v1.yaml` (`/internal/v1/speech/*`, `/orchestrator/turn`) | Phase 3 | Pytest (Mock AI Provider) + Java Contract Test |
| `FR-AI-04..05` | RAG (`pgvector`), Vision & OCR | `database-design (ai.*)`, `ai-engineering.md` | `internal-ai-api.v1.yaml` (`/internal/v1/rag/*`, `/vision/*`) | Phase 8 | Pytest + RAG Retrieval Eval (Recall@k) |
| `FR-SIM-01..02` | Robot Simulator & IoT Simulator | `simulation-and-digital-twin.md` | `mqtt-*.schema.json`, `ws-*.schema.json` | Phase 2 | Automated Smoke Suite |
| `NFR-SEC-01..03` | DB role isolation, AI Tool Guardrails, TLS | `security-and-privacy-design.md`, `ADR-004`, `ADR-010` | SecuritySchemes in OpenAPI | Phase 2+ | Security negative tests (IDOR, injection, DB role test) |
