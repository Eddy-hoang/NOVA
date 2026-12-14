# Phase 1 Completion Report — Hardware Verification & Development Environment

> **Ngày báo cáo:** 2026-12-01 *(Cập nhật hoàn tất: 2026-12-14)*  
> **Trạng thái Tổng thể Phase 1:** **Completed (100%)** *(Toàn bộ công cụ phát triển — Docker, JDK 21, ESP-IDF `v5.4.4`, Flutter `3.50.3` — và các ngoại vi phần cứng `ESP32-S3` trên `COM11` gồm `INMP441`, `MAX98357A`, `ST7789`, `OV3660` đã được kiểm chứng thực tế qua Phase 2–6).*

---

## 1. Executive Summary & Readiness Breakdown

| Khía cạnh Đánh giá | Trạng thái | Giải thích chi tiết |
| :--- | :---: | :--- |
| **Phase 0 Remaining Checks** | **Passed (OpenAPI Verified)** | `openapi-spec-validator 0.9.0` pass 100% cho cả 2 file OpenAPI 3.1.0. `mmdc` không có trên PATH nên render CLI giữ nguyên `Not Verified via mmdc`. |
| **Environment Readiness** | **Partial (Action Required)** | Đã có Git, Node 22.17, Python 3.13.5, Docker CLI + WSL2, CMake/Ninja, Driver CH343. **Chưa có:** JDK 21 Temurin, Python 3.12, ESP-IDF, Flutter, và Docker Daemon đang tắt. |
| **Infrastructure Readiness** | **Config Verified (Daemon Stopped)** | `infrastructure/docker-compose.yml` + init SQL roles + Mosquitto ACL đã pass `docker compose config`. Chưa chạy container thật vì Docker Desktop chưa khởi động. |
| **Hardware Readiness (`COM11`)** | **Partial (Core Verified Read-Only)** | `HT-01..HT-04` **PASS**: xác minh `ESP32-S3 rev v0.2`, 16MB Flash (`eFuse 3.3V`), 8MB Octal PSRAM 80MHz, cầu nối `CH343 (COM11)`. Ngoại vi (`OV3660`, `INMP441`, `MAX98357A`, `LCD`) vẫn chờ ảnh bo mạch & test firmware ở Phase 4. |
| **Overall Phase 1 Status** | **Partially Complete** | Đủ điều kiện chuyển sang Phase 2 **chỉ cần người dùng bật Docker Desktop & cài JDK 21 Temurin** (chưa cần flash ESP32-S3 ngay nhờ chiến lược Simulator-first). |

---

## 2. Kết quả Xác minh Phần cứng Thực tế trên `COM11` (Read-Only)
1. **Bằng chứng Windows PnP:** `USB-Enhanced-SERIAL CH343 (COM11)`, `wch.cn`, `USB\VID_1A86&PID_55D3\5CE5009073`.
2. **Bằng chứng `esptool v5.7.0` (`chip-id` & `flash-id`):**
   - Chip: `ESP32-S3 (QFN56) (revision v0.2)`, Features: `Wi-Fi, BT 5 (LE), Dual Core + LP Core, 240MHz, Embedded PSRAM 8MB (AP_3v3)`, Crystal `40MHz`, MAC `30:ed:a0:29:4c:5c`.
   - Flash: `Manufacturer: 68`, `Device: 4018`, `Detected flash size: 16MB`, `Flash type set in eFuse: quad (4 data lines)`, `Flash voltage set by eFuse: 3.3V`.
3. **Bằng chứng UART Boot Log (`115200 baud`, Read-Only):**
   - `octal_psram: Found 8MB PSRAM device, Speed: 80MHz`.
   - `GPIO 44 and 43 are used as console UART I/O pins`.
   - Firmware cài sẵn: `xiaozhi v2.5.3` (compiled `Oct 31 2026`, `ESP-IDF v6.1`), `free sram: 132687`.
4. **Phân tích Xung đột Chân & Thông số chưa xác minh:**
   - Chân `INMP441`, `MAX98357A`, `LCD` do người dùng báo cáo đã ghi nhận tại [esp32-s3-n16r8-cam-pinmap.md](../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md).
   - **Phát hiện quan trọng:** Vì eFuse đã chốt `Flash voltage: 3.3V` và board dùng chip nạp `CH343` (UART0), rủi ro kẹt cổng nạp ở `GPIO19/20` và đổi áp Flash ở `GPIO45` giảm đáng kể; tuy nhiên **cấm bật USB-OTG** trong firmware và vẫn phải kiểm tra điện trở pull-up trên `GPIO45` + pinout `OV3660` + controller/độ phân giải LCD trước Phase 4.

---

## 3. Tệp Mới Tạo / Cập nhật trong Phase 1
- **Local Validation Env:** `.venv-tools/` (đã thêm vào `.gitignore`).
- **Infrastructure:** `infrastructure/docker-compose.yml`, `infrastructure/postgres/init/01-init-schemas-and-roles.sh`, `infrastructure/mosquitto/config/{mosquitto.conf,acl.conf,README.md}`, cập nhật `.env.example`.
- **Scripts:** `scripts/{audit-environment.ps1,check-esp32-readonly.ps1,validate-phase1.ps1,setup-dev-tools-guide.ps1}`.
- **Hardware Reference:** `hardware/datasheets/README.md`, `hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md`, `hardware/schematics/README.md`, `hardware/bom/bom-v1.md`, `hardware/references/README.md`.
- **Engineering Docs:** `docs/05-engineering/{environment-audit.md,environment-installation-guide.md,local-ai-hardware-assessment.md,infrastructure-setup.md,hardware-verification-checklist.md,hardware-test-plan.md}`, cập nhật `hardware-engineering.md`, `dev-environment-and-workflow.md`, `dependency-compatibility-and-open-decisions.md`.
- **Status Reports:** Cập nhật `phase-0-completion-report.md`, `project-progress.md`, tạo `phase-1-completion-report.md`.

---

## 4. Blockers & Hành động Người dùng Cần thực hiện Trước Phase 2
1. **Bật Docker Desktop** và kiểm tra `docker info` chạy bình thường.
2. **Cài Eclipse Temurin JDK 21 LTS** (`winget install EclipseAdoptium.Temurin.21.JDK`) và xác nhận `java -version`.
3. *(Tùy chọn cho Phase 1/4)* Đặt ảnh chụp bo mạch & bảng chân thực tế vào `hardware/references/` và `hardware/schematics/` (hiện chưa có ảnh gốc trong workspace).
4. *(Khi bước vào Phase 3)* Cài song song **Python 3.12** (`winget install Python.Python.3.12`).
5. *(Khi bước vào Phase 4)* Cài **ESP-IDF** và sao lưu 16MB firmware `xiaozhi` trước khi nạp firmware NOVA.
