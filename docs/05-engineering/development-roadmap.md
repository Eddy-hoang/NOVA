# Development Roadmap — Lộ trình Phát triển NOVA AIoT (Phase 0 – Phase 9)

> **Nguyên tắc Thực thi:** Tuần tự qua từng pha và chỉ vượt qua **Review Gate** khi hoàn thành đủ Acceptance Criteria. Không triển khai đồng loạt mọi tính năng phức tạp ngay từ đầu.

---

## Tổng quan 10 Pha Phát triển

| Pha | Tên Pha | Phụ thuộc | Ước lượng Effort | Review Gate |
| :--- | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | — | 1 tuần | **Architecture Review Gate** *(Hiện tại)* |
| **Phase 1** | Hardware Verification & Development Environment | Phase 0 | 1 tuần | **Hardware & Env Gate** |
| **Phase 2** | Java Backend Foundation & Device Simulators | Phase 1 | 2–3 tuần | **Core Backend & MQTT Gate** |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | Phase 2 | 2 tuần | **Voice MVP Simulator Gate** |
| **Phase 4** | ESP32-S3 Robot Integration | Phase 1, 3 | 2–3 tuần | **Hardware Voice E2E Gate** |
| **Phase 5** | Web Application (React + Vite + TypeScript) | Phase 2, 3 | 2 tuần | **Web Dashboard Gate** |
| **Phase 6** | Mobile Application (Flutter + Riverpod) | Phase 2, 3 | 2 tuần | **Mobile MVP Gate** |
| **Phase 7** | AIoT Smart Hub & Automation Rules | Phase 2, 5 | 1.5–2 tuần | **Smart Hub Gate** |
| **Phase 8** | Learning, RAG, Vision, Long-term Memory & Voice Phase B | Phase 3, 5 | 2–3 tuần | **Advanced AI Gate** |
| **Phase 9** | Digital Twin 3D, Enclosure & Product Finalization | Phase 4, 5, 8 | 2 tuần | **Final Defense / Release Gate** |

---

## Chi tiết Từng Pha

### Phase 0: Architecture, Documentation and Contracts *(Đang thực hiện)*
- **Deliverables:** Monorepo scaffold, `AGENTS.md`, `README.md`, PRD, SRS, HLD, LLD, C4/UML/Sequence, DB Design, OpenAPI 3.1, Protocol JSON Schemas, 15 ADRs, Hardware Checklist, Testing Strategy, Guides Tiếng Việt, Phase 0 Completion Report.
- **Acceptance Criteria:** Toàn bộ hợp đồng OpenAPI & JSON Schema vượt qua kiểm định cấu trúc; không mâu thuẫn ranh giới Java/Python/DB.

### Phase 1: Hardware Verification and Development Environment
- **Deliverables:** Cài đặt JDK 21 (Temurin), Maven Wrapper project mẫu kiểm chứng dependency Spring Boot 4.1.x, Python 3.12 venv + lockfile, ESP-IDF v5.x, Flutter SDK; hoàn thiện đo kiểm bảng mạch ESP32-S3-WROOM-1-N16R8-CAM.
- **Acceptance Criteria:** Đã xác định 100% chân Camera, LCD controller/resolution, giải quyết xong xung đột GPIO19/20/45, đo nguồn không brownout; kiểm chứng `pom.xml` build xanh với Spring Boot 4.1.x BOM.

### Phase 2: Java Backend Foundation and Device Simulator
- **Deliverables:** `infrastructure/docker-compose.yml` (PostgreSQL + pgvector + Mosquitto + init SQL roles), `apps/backend` (Auth JWT/RBAC, Robot provisioning, IoT CRUD + MQTT command/ACK, Pomodoro + Scheduler, Audit Logs, RFC 9457), `tools/iot-simulator`, `tools/robot-simulator`.
- **Acceptance Criteria:** Testcontainers (PostgreSQL + Mosquitto) pass 100%; từ Postman/Swagger gọi bật đèn tới `iot-simulator` nhận ACK và ghi Audit Log thành công; chứng minh `nova_core_app` không truy cập được schema `ai`.

### Phase 3: Python AI Engine and Voice MVP (Phase A)
- **Deliverables:** `apps/ai-engine` (FastAPI, Alembic schema `ai`, `MockAIProvider`, `CloudAIProvider` + tùy chọn Local STT CPU, `/internal/v1/speech/*`, `/orchestrator/turn`), tích hợp `AiToolValidationAndExecutionService` trong Java.
- **Acceptance Criteria:** `robot-simulator` gửi file `.wav` câu *"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"* → đèn simulator bật + Pomodoro 25 phút khởi chạy + trả audio TTS phản hồi; test chặn Prompt Injection pass 100%.

### Phase 4: ESP32 Robot Integration
- **Deliverables:** `firmware/robot` (Wi-Fi Provisioning, WSS client, Binary Audio Frame Phase A PTT, I2S Mic/Speaker, LVGL UI biểu cảm cơ bản & đồng hồ Pomodoro).
- **Acceptance Criteria:** Nhấn nút vật lý trên ESP32-S3 nói lệnh và nghe phản hồi giọng nói thật; chạy ổn định tối thiểu 30 phút không watchdog reset hay brownout.

### Phase 5: Web Application (React + Vite)
- **Deliverables:** `apps/web` (React + Vite + TS + Tailwind + shadcn/ui): Đăng nhập, Dashboard thiết bị IoT realtime qua WSS, Chat/Hội thoại, Pomodoro Timer, quản lý Robot.
- **Acceptance Criteria:** Playwright E2E test luồng chính pass; bật đèn từ Web hoặc Robot đều đồng bộ tức thì lên Web.

### Phase 6: Mobile Application (Flutter)
- **Deliverables:** `apps/mobile` (Flutter + Dart + Riverpod): Đăng nhập, điều khiển thiết bị IoT, theo dõi Pomodoro & thông báo, cấu hình pairing code cho Robot.
- **Acceptance Criteria:** Widget/unit tests pass; chạy ổn định trên Android Emulator / thiết bị thật kết nối tới backend local/LAN.

### Phase 7: AIoT Smart Hub
- **Deliverables:** `firmware/iot-nodes` (nếu có node vật lý), cảm biến telemetry, module `automation` trong Java (Trigger → Action rules), MQTT/TLS đầy đủ.
- **Acceptance Criteria:** Cảm biến giả lập/thật gửi telemetry → luật tự động hóa kích hoạt lệnh IoT có ghi Audit Log.

### Phase 8: Learning, RAG, Vision, Long-term Memory & Voice Phase B
- **Deliverables:** Upload PDF & RAG trên `pgvector`, OCR/Vision từ ảnh/camera, tóm tắt bộ nhớ dài hạn; nâng cấp thử nghiệm Voice Phase B (Streaming, VAD, Wake Word, Opus) nếu benchmark Phase A đạt.
- **Acceptance Criteria:** RAG Evaluation đạt mục tiêu Recall@k; xóa tài liệu ở `core` xóa sạch vector ở `ai`.

### Phase 9: Digital Twin, Enclosure and Product Finalization
- **Deliverables:** Vỏ robot thiết kế bằng **Blender** + file `.STL` in 3D + mô hình `.GLB` tích hợp **Three.js/WebGL** trên `apps/web`; bộ benchmark hiệu năng & luận văn/báo cáo đồ án hoàn chỉnh.
- **Acceptance Criteria:** Toàn bộ test suite CI xanh; hoàn tất số liệu benchmark phục vụ bảo vệ đồ án.
