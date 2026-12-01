# Project Progress Tracker — NOVA AIoT

> **Cập nhật lần cuối:** 2026-12-01  
> **Pha hiện tại:** **Phase 2 — Java Backend Foundation & Device Simulation** *(Blocked at M2.0 on JDK 21 & Docker Daemon / Simulators Ready)*

---

## Bảng theo dõi Tiến độ Toàn Vòng đời Dự án

| Pha | Tên Pha | Trạng thái | Tỷ lệ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | **Completed (Conditional Approval)** | 100% | Architecture Review Gate *(Approved)* |
| **Phase 1** | Hardware Verification & Development Environment | **Partially Complete (Conditional Approval)** | ~75% | Hardware & Env Gate *(Approved)* |
| **Phase 2** | Java Backend Foundation & Device Simulator | **Blocked / Partially Complete (Chờ JDK 21 + Docker Daemon)** | ~35% | Core Backend & MQTT Gate |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | Not Started | 0% | Voice MVP Simulator Gate |
| **Phase 4** | ESP32 Robot Integration | Not Started | 0% | Hardware Voice E2E Gate |
| **Phase 5** | Web Application (React + Vite + TS) | Not Started | 0% | Web Dashboard Gate |
| **Phase 6** | Mobile Application (Flutter + Riverpod) | Not Started | 0% | Mobile MVP Gate |
| **Phase 7** | AIoT Smart Hub & Automation Rules | Not Started | 0% | Smart Hub Gate |
| **Phase 8** | Learning, RAG, Vision, Memory & Voice Phase B | Not Started | 0% | Advanced AI Gate |
| **Phase 9** | Digital Twin 3D, Enclosure & Product Finalization | Not Started | 0% | Final Defense Gate |

---

## Nhật ký Cột mốc (Milestones)
- **2026-12-01 (Phase 0 & 1):** Hoàn thành bộ thiết kế 75+ tệp, sửa 5 lỗi bảo mật/vận hành ở hạ tầng Mosquitto/PostgreSQL/Validator, xác minh Read-Only `ESP32-S3` trên `COM11`.
- **2026-12-01 (Phase 2 — Phần độc lập trước khi có JDK 21 & Docker):**
  - Hoàn thiện `Robot Simulator` (`tools/robot-simulator`) và `IoT Simulator` (`tools/iot-simulator`) nhẹ (không cài AI/ML packages), pass 8/8 unit & JSON Schema tests (`pytest`).
  - Khởi tạo khung tối thiểu `apps/backend` (`pom.xml` Spring Boot 4.1.x BOM, `application.yml`, `V1__init_phase2_core_tables.sql`, `NovaApplication.java`, `GlobalExceptionHandler.java`).
  - Bổ sung giới hạn RAM vào `infrastructure/docker-compose.yml` và đổi `POSTGRES_PORT=5433` trong `.env.example` do cổng `5432` đang bị dịch vụ PostgreSQL cục bộ trên Windows (`PID 9560`) sử dụng.
  - **Đang dừng tại cổng M2.0:** Chờ người dùng cài **JDK 21 Temurin** và khởi động **Docker Desktop** để biên dịch Maven Wrapper, chạy Flyway/Mosquitto và triển khai các slice `M2.3`–`M2.7`.
