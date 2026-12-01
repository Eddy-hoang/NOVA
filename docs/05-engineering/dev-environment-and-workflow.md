# Developer Environment Setup & Git Workflow (Windows)

> **Lưu ý Phase 0:** Trong Phase 0, hệ thống không tự động cài đặt phần mềm hay chỉnh sửa biến `PATH` của Windows. Tài liệu này hướng dẫn các bước chuẩn bị môi trường cho **Phase 1**.

---

## 1. Hiện trạng Máy Phát triển & Yêu cầu Cài đặt (Phase 1)

| Công cụ | Hiện trạng khi kiểm tra (01/12/2026) | Yêu cầu cho Phase 1+ |
| :--- | :--- | :--- |
| **Git** | Đã có (`2.47.1.windows.1`, đã cấu hình user/email) | Sẵn sàng |
| **Docker Desktop** | Đã có CLI (`29.7.2`) & Compose (`v5.3.1`), WSL2 (`Ubuntu` v2); **Daemon đang tắt** | Bật Docker Desktop thủ công trước khi chạy `infrastructure/docker-compose.yml` |
| **Node.js & npm** | Đã có (`Node v22.17.0`, `npm 10.9.2`) | Sẵn sàng cho `apps/web` (React + Vite) |
| **CMake & Ninja** | Đã có (`CMake 4.4.4`, `Ninja 1.13.2`) | Hỗ trợ build C/C++ |
| **USB Serial (ESP32)** | Đã có driver `CH343` nhận bo trên **`COM11`** | Sẵn sàng đọc log & backup/flash (khi được phép) |
| **Python** | Host có `3.13.5`; đã tạo `.venv-tools` cục bộ cho validation | Giữ nguyên 3.13.5; cài thêm **Python 3.12** cho `apps/ai-engine` ở Phase 3 |
| **JDK 21 LTS (Temurin)** | **Chưa có trên PATH** (`JAVA_HOME` trống) | Cài **Eclipse Temurin JDK 21 LTS** trước Phase 2 |
| **Maven / Maven Wrapper** | **Chưa có trên PATH** | Sinh **Maven Wrapper (`mvnw`)** trong `apps/backend` ở Phase 2 |
| **Flutter / Dart / Android SDK** | **Chưa có** (`ANDROID_HOME` trống) | Cài đặt trước Phase 6 (Mobile) |
| **ESP-IDF v5.x / v6.x** | **Chưa có** (`IDF_PATH` trống) | Cài ESP-IDF Windows Installer trước Phase 4 |
| **NVIDIA GPU / CUDA** | **Không có** (`Intel UHD Graphics`) | Dùng profile **CPU-only** mặc định hoặc `Cloud`/`Mock` AI |
| **Blender** | **Chưa có** | Cài ở Phase 9 (Digital Twin & vỏ 3D) |

---

## 2. Hướng dẫn Thiết lập Môi trường Từng Thành phần (Tham khảo Phase 1)

### 2.1. Java 21 + Maven Wrapper (`apps/backend`)
1. Tải Eclipse Temurin JDK 21 LTS (`.msi`) từ Adoptium.
2. Đặt `JAVA_HOME` trỏ tới thư mục JDK 21 và thêm `%JAVA_HOME%\bin` vào `PATH`.
3. Kiểm tra bằng `java -version` (phải hiển thị `21.x`).
4. Khi khởi tạo project Maven ở Phase 2, sinh ngay Maven Wrapper (`mvn wrapper:wrapper`) để người dùng khác chỉ cần chạy `.\mvnw.cmd test` mà không phụ thuộc phiên bản Maven global.

### 2.2. Python Virtual Environment (`apps/ai-engine`)
- Không cài gói AI trực tiếp vào Python global của Windows.
- Tạo môi trường ảo cô lập trong `apps/ai-engine/.venv`:
  - Khuyến nghị dùng `uv venv --python 3.12 .venv` (hoặc `py -3.12 -m venv .venv`).
  - Cài theo lockfile CPU-only trước (`pip install -r requirements-cpu.lock` hoặc `uv sync --extra cpu`).

### 2.3. Docker Compose Hạ tầng (`infrastructure/`)
- Sao chép `.env.example` thành `.env` tại thư mục gốc `d:\AIOT\.env`.
- Thay toàn bộ các chuỗi `CHANGE_ME_*` bằng mật khẩu phát triển cục bộ.
- Chạy `docker compose -f infrastructure/docker-compose.yml up -d` (khi file được tạo ở Phase 2).

---

## 3. Quy trình Git, Chuẩn Code & Kiểm thử

### 3.1. Branching Strategy (GitHub Flow mở rộng nhẹ)
- `main`: Nhánh ổn định, luôn pass toàn bộ CI.
- `develop`: Nhánh tích hợp tính năng theo từng phase.
- Nhánh con: `feat/<module>-<desc>`, `fix/<module>-<desc>`, `docs/<desc>`, `chore/<desc>`.

### 3.2. Coding Standards
- **Java:** Tuân thủ Google Java Style / Checkstyle cơ bản, ưu tiên **Constructor Injection**, sử dụng **Java Record** cho DTO bất biến, không bắt `Exception` chung chung rồi nuốt lỗi.
- **Python:** Tuân thủ PEP 8 (`ruff` format & lint), type hints đầy đủ (`mypy` / `pyright`), Pydantic v2 cho schema validation.
- **TypeScript/React:** `strict: true` trong `tsconfig.json`, ESLint + Prettier, tránh `any`.
- **ESP-IDF C/C++:** Tách driver phần cứng (`hal_*`) khỏi logic ứng dụng, kiểm tra mã lỗi trả về `ESP_ERROR_CHECK` hợp lý (không để panics không kiểm soát ở mạng/Wi-Fi).

### 3.3. Gỡ lỗi (Debugging & Troubleshooting)
- **Truy vết đa dịch vụ:** Luôn copy `requestId` từ response RFC 9457 của Java rồi grep trong log của Spring Boot và FastAPI.
- **Lỗi MQTT:** Dùng `mosquitto_sub -t "nova/#" -v` trong container Mosquitto để quan sát trực tiếp bản tin `command`, `ack`, `state` khi chạy Simulator.
