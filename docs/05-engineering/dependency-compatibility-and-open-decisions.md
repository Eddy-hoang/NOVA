# Dependency Compatibility Matrix & Unresolved Technical Decisions

> **Ngày kiểm tra:** 2026-12-01  
> **Nguyên tắc:** Không chốt cứng phiên bản thư viện con bằng suy đoán; ưu tiên Spring Boot BOM và kiểm tra build thực tế ở Phase 1–2.

---

## 1. Ma trận Tương thích Phiên bản (Compatibility Matrix)

| Thành phần | Phiên bản Đề xuất | Trạng thái Kiểm chứng (01/12/2026) | Ghi chú Tương thích |
| :--- | :--- | :--- | :--- |
| **Java** | **Java 21 LTS (Eclipse Temurin)** | Tài liệu chính thức xác nhận; **chưa có trên PATH máy host** | Tối ưu Virtual Threads, yêu cầu tối thiểu của Spring Boot 4.1 là Java 17 |
| **Spring Boot** | **4.1.x stable** (managed via BOM) | Xác nhận từ nguồn Spring ecosystem (06/2026+, chạy trên Spring Framework 7.0) | Nhánh 3.4/3.5 đã hết OSS support. Kiểm tra build thực tế với `mvnw` ở Phase 1/2 |
| **Spring Security / Data JPA / Hibernate / WebSocket / Flyway / Testcontainers** | Theo **Spring Boot 4.1.x BOM** | Cần xác minh build thực tế ở Phase 2 | Testcontainers Service Connections hỗ trợ PostgreSQL và MQTT brokers |
| **Spring Integration MQTT** | Theo **Spring Boot 4.1.x BOM** | Cần chú ý thay đổi adapter | Hệ sinh thái Spring Integration 7.x chuyển dịch từ Paho cũ sang **HiveMQ MQTT Client** (`Mqtt3ClientManager` / `Mqtt5ClientManager`) — cần kiểm chứng artifact exact khi khởi tạo `pom.xml` |
| **MapStruct & Lombok** | Bản stable tương thích JDK 21 + Spring Boot 4.1 | `Verification Required` ở Phase 2 | Kiểm tra thứ tự annotation processor (`lombok-mapstruct-binding`) trong `maven-compiler-plugin` |
| **Spring AI** | **2.0.x** (`spring-ai-bom`) | Tài liệu chính thức xác nhận hỗ trợ Spring Boot 4.0/4.1 | **Chưa dùng ở MVP** (Option B); giữ làm phương án đánh giá Option C sau này |
| **Python AI Engine** | **Python 3.12 (venv)** | Host đang có `3.13.5`; nghiên cứu hệ sinh thái cho thấy `ctranslate2`/`faster-whisper`/CUDA wheels ít ma sát hơn trên 3.12 | Giữ nguyên Python 3.13.5 trên host, tạo `.venv` 3.12 cho `apps/ai-engine` |
| **PyTorch, Transformers, faster-whisper, ONNX Runtime, OpenCV, FastAPI, SQLAlchemy, Alembic** | Lockfile Phase 1/3 | `Verification Required` khi tạo `.venv` | Tách profile `cpu` (mặc định) và `cuda` (tùy chọn) |
| **Node.js / React / Vite / TypeScript / Tailwind / shadcn** | Node `v22.17.0` + npm `10.9.2` (đã cài trên host) + React + Vite + TS + Tailwind CSS + shadcn/ui | Host đã cài Node v22.17.0 & npm 10.9.2 | Rất ổn định; chốt lockfile (`package-lock.json`) khi khởi tạo `apps/web` ở Phase 5 |
| **PostgreSQL + pgvector & Mosquitto** | `pgvector/pgvector:pg16` + `eclipse-mosquitto:2` | Docker `29.7.2` & Compose `v5.3.1` đã cài; `docker compose config` đã pass | Chờ người dùng khởi động Docker Desktop daemon để chạy thử container |
| **Mobile (Flutter / Dart / Android SDK / Gradle / JDK)** | Flutter 3.x stable + Dart 3.x + Riverpod + Gradle tương thích JDK 17/21 | Chưa cài trên host (`Action Required` trước Phase 6) | Cần đồng bộ phiên bản Gradle ↔ JDK 21 khi chạy `flutter doctor` |
| **Embedded (ESP-IDF / ESP-SR / LVGL / esp32-camera)** | ESP-IDF v5.3+/v5.4+ (hoặc đánh giá v6.1 do firmware `xiaozhi` trên chip đang dùng v6.1) + LVGL + `esp32-camera` + `ESP-SR` (Phase B) | Chưa cài trên host (`Action Required` trước Phase 4) | Kiểm tra tương thích target `esp32s3` và hỗ trợ `OV3660` + Octal PSRAM khi cài ESP-IDF |

---

## 2. Danh sách Quyết định Kỹ thuật Chưa chốt (Unresolved Technical Decisions — Open Items)

Mọi mục dưới đây **cố ý giữ ở trạng thái `TBD` / Mở** cho tới khi có kết quả đo kiểm thực tế ở Phase 1–3:

| ID | Vấn đề chưa chốt | Pha cần chốt | Cách xác minh |
| :--- | :--- | :---: | :--- |
| `TBD-01` | Pinout chính xác của **Camera** trên kit `ESP32-S3-WROOM-1-N16R8-CAM` | Phase 1 | Đọc schematic chính xác của board vật lý & chạy camera test sketch |
| `TBD-02` | **LCD Controller** (`ST7789`/`ILI9341`/`GC9A01`), độ phân giải và chân SPI/BL | Phase 1 | Kiểm tra phần cứng thực tế & driver LVGL tối thiểu |
| `TBD-03` | Xác nhận cách ly xung đột **GPIO19/20** (USB-OTG vs UART bridge) và **GPIO45** (`VDD_SPI`) | Phase 1 | Kiểm tra sơ đồ mạch board & thử nghiệm nạp/boot |
| `TBD-04` | Dòng đỉnh thực tế (Power Budget) khi bật Wi-Fi + Loa + Màn hình + Camera | Phase 1 | Đo bằng USB Power Meter / Oscilloscope |
| `TBD-05` | Artifact chính xác của Spring Integration MQTT client trong Spring Boot 4.1.x (Paho vs HiveMQ adapter) | Phase 2 | Khởi tạo `pom.xml` tối thiểu & chạy Testcontainers Mosquitto |
| `TBD-06` | Nếu phát hiện dependency blocker ở Spring Boot 4.1.x (ví dụ MapStruct/MQTT) thì chốt bản 4.x ổn định nào thay thế | Phase 2 | Viết ADR bổ sung sau khi thử build Maven |
| `TBD-07` | Chọn Cloud AI Provider mặc định cho thử nghiệm tiếng Việt (OpenAI vs Gemini) và Local TTS (Piper vs khác) | Phase 3 | Chạy benchmark WER/latency & nghe thử tiếng Việt |
| `TBD-08` | Số chiều vector cố định (`768`, `1024`, hay `1536`) cho bảng `ai.document_chunks` | Phase 8 | Phụ thuộc Embedding Model được chọn (`bge-m3` = 1024, `text-embedding-3-small` = 1536) |
| `TBD-09` | Khả năng chạy **Opus** + **AEC** trên ESP32-S3 cho Voice Phase B | Phase 8 | Benchmark RAM PSRAM & %CPU thực tế sau khi xong Phase A |
