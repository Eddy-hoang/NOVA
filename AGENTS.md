# AGENTS.md — Quy tắc Bắt buộc cho Coding Agents (NOVA AIoT)

> **Đọc kỹ tệp này trước khi lập kế hoạch, sửa đổi tài liệu hoặc sinh mã nguồn trong `d:\AIOT`.**

## 1. Trạng thái hiện tại của Repository
- Dự án đang ở **Phase 0 (Architecture, Documentation & Contracts — Design-Only)**.
- Thư mục mã nguồn (`apps/backend`, `apps/ai-engine`, `apps/web`, `apps/mobile`, `firmware/*`) hiện mới chỉ có cấu trúc khung (`.gitkeep`).
- **NGHIÊM CẤM** mô tả hoặc trích dẫn các file code chưa tồn tại như thể chúng đã được triển khai. Mọi API/Schema ở Phase 0 phải ghi rõ trạng thái `Design-Only / Planned`.

## 2. Kiến trúc & Technology Stack Bất biến (Option B)
- **Web Frontend:** React + Vite + TypeScript + Tailwind CSS + shadcn/ui (Three.js/WebGL cho Digital Twin giai đoạn sau). **KHÔNG dùng Next.js.**
- **Business Backend (Chính):** Java 21 LTS (Eclipse Temurin) + Spring Boot 4.1.x (Modular Monolith, Maven + Maven Wrapper, quản lý version qua Spring Boot BOM). Không dùng SNAPSHOT/Milestone/RC.
- **AI Engine (Chuyên biệt):** Python (khuyến nghị baseline 3.12 trong venv) + FastAPI. Không chạy song song Spring AI Orchestrator (Spring AI 2.0.x chỉ nằm trong lộ trình đánh giá tương lai Option C).
- **Mobile:** Flutter + Dart + Riverpod.
- **Embedded:** ESP32-S3-WROOM-1-N16R8-CAM + ESP-IDF + C/C++ + FreeRTOS + LVGL.
- **Data & Messaging:** PostgreSQL + `pgvector`, Mosquitto MQTT/TLS, WebSocket (WSS), Redis (tùy chọn khi cần). Không đưa Kafka hoặc Kubernetes vào MVP.

## 3. Ranh giới Trách nhiệm & Dữ liệu (Không được vi phạm)
1. **Java Spring Boot (`apps/backend`) độc quyền quản lý nghiệp vụ:**
   - Authentication, Authorization (JWT + RBAC), User/Tenant management, Robot & IoT Device management, MQTT command publishing & ACK handling, Conversation persistence, Learning/Pomodoro, Scheduling/Reminders, Automation rules, Notifications, Audit Logs.
   - Package layout chuẩn Feature-first trong `com.nova.*` (`common`, `config`, `security`, `auth`, `user`, `robot`, `iot`, `conversation`, `learning`, `automation`, `notification`, `integration`), mỗi domain gồm: `controller`, `service`, `repository`, `entity`, `dto`, `mapper`, `event`, `exception`.
2. **Python FastAPI (`apps/ai-engine`) độc quyền xử lý AI:**
   - STT, TTS, Audio processing, LLM inference, Vision, OCR, Embedding generation, RAG retrieval, Long-term memory indexing, AI orchestration, AI evaluation.
   - Tổ chức theo `app/{api,providers,speech,vision,rag,memory,orchestrator}`.
   - Luôn có `AIProvider` abstraction cho Cloud AI, Local AI và Mock AI Provider (phục vụ dev/test không tốn chi phí).
3. **Cấm tuyệt đối:**
   - Không lặp lại logic nghiệp vụ giữa Java và Python.
   - Không cho Python trực tiếp publish lệnh điều khiển MQTT tới thiết bị IoT.
   - Không cho Java và Python ghi chéo hoặc tạo foreign key xuyên schema database của nhau:
     - Schema `core` thuộc **Java + Flyway** (`nova_core_app` runtime, `nova_core_migrator` migration).
     - Schema `ai` thuộc **Python + SQLAlchemy + Alembic** (`nova_ai_app` runtime, `nova_ai_migrator` migration).
     - Không dùng superuser trong runtime.

## 4. Bảo mật Thực thi Lệnh AI (AI Tool Calling Guardrails)
Khi Python AI Engine phân tích ý định người dùng và đề xuất Tool Call (ví dụ: `iot.control_device`, `learning.start_pomodoro`), Python chỉ trả về **đề xuất có cấu trúc (Proposed Tool Call)**. Java Spring Boot **bắt buộc** thực hiện 5 bước trước khi thực thi:
1. Xác thực `userId`, `tenantId` và `sessionId` từ ngữ cảnh bảo mật của Spring Security.
2. Kiểm tra quyền sở hữu thiết bị / tài nguyên (`deviceId` thuộc `tenantId` và user có quyền).
3. Validate tên tool và tham số theo allowlist + Bean Validation.
4. Kiểm tra rate-limit và an toàn nghiệp vụ (ví dụ từ chối hành động nguy hiểm nếu chưa xác nhận).
5. Ghi `audit_logs` trước/sau khi gửi lệnh MQTT hoặc lưu Pomodoro.

## 5. Quy chuẩn Hợp đồng & Tài liệu
- REST API công khai dùng `/api/v1/...`, nội bộ Java ↔ Python dùng `/internal/v1/...`.
- Mọi phản hồi lỗi HTTP phải tuân thủ **RFC 9457 Problem Details** (`application/problem+json`).
- Audio triển khai 2 pha: **Phase A** (Push-to-talk, half-duplex MVP) trước, rồi mới tới **Phase B** (Streaming, VAD, Wake Word, Opus, Interruption).
- Với thông số phần cứng ESP32-S3 chưa đo kiểm thực tế (camera pins, LCD controller/resolution, power draw): **TUYỆT ĐỐI KHÔNG tự suy đoán** — phải đánh dấu `TBD` / `Verification Required`. Đặc biệt lưu ý xung đột **GPIO19, GPIO20** (USB OTG) và **GPIO45** (strapping pin VDD_SPI).
- Trước khi kết thúc bất kỳ phase nào, phải chạy kiểm tra thực tế và chỉ báo cáo kết quả đã quan sát từ công cụ.
