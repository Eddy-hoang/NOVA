# Project Progress Tracker — NOVA AIoT

> **Cập nhật lần cuối:** 2026-12-01  
> **Pha hiện tại:** **Phase 2 — Java Backend Foundation & Device Simulation** *(Completed — Pending Phase 2 Review Gate)*

---

## Bảng theo dõi Tiến độ Toàn Vòng đời Dự án

| Pha | Tên Pha | Trạng thái | Tỷ lệ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | **Completed (Conditional Approval)** | 100% | Architecture Review Gate *(Approved)* |
| **Phase 1** | Hardware Verification & Development Environment | **Partially Complete (Conditional Approval)** | ~75% | Hardware & Env Gate *(Approved)* |
| **Phase 2** | Java Backend Foundation & Device Simulator | **Completed (Pending Phase 2 Review Gate)** | 100% | **Core Backend & MQTT Gate** |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | Not Started | 0% | Voice MVP Simulator Gate |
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
