# Project Progress Tracker — NOVA AIoT

> **Cập nhật lần cuối:** 2026-12-01  
> **Pha hiện tại:** **Phase 1 — Hardware Verification & Development Environment** *(Partially Complete — Chờ người dùng cài đặt công cụ còn thiếu & Review Gate)*

---

## Bảng theo dõi Tiến độ Toàn Vòng đời Dự án

| Pha | Tên Pha | Trạng thái | Tỷ lệ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **Phase 0** | Architecture, Documentation and Contracts | **Completed (Conditional Approval)** | 100% | Architecture Review Gate *(Approved 2026-12-01)* |
| **Phase 1** | Hardware Verification & Development Environment | **Partially Complete (Pending User Tool Installs & Peripheral Tests)** | ~75% | Hardware & Env Gate |
| **Phase 2** | Java Backend Foundation & Device Simulator | Not Started | 0% | Core Backend & MQTT Gate |
| **Phase 3** | Python AI Engine & Voice MVP (Phase A) | Not Started | 0% | Voice MVP Simulator Gate |
| **Phase 4** | ESP32 Robot Integration | Not Started | 0% | Hardware Voice E2E Gate |
| **Phase 5** | Web Application (React + Vite + TS) | Not Started | 0% | Web Dashboard Gate |
| **Phase 6** | Mobile Application (Flutter + Riverpod) | Not Started | 0% | Mobile MVP Gate |
| **Phase 7** | AIoT Smart Hub & Automation Rules | Not Started | 0% | Smart Hub Gate |
| **Phase 8** | Learning, RAG, Vision, Memory & Voice Phase B | Not Started | 0% | Advanced AI Gate |
| **Phase 9** | Digital Twin 3D, Enclosure & Product Finalization | Not Started | 0% | Final Defense Gate |

---

## Nhật ký Cột mốc (Milestones)
- **2026-12-01 (Phase 0):** Hoàn thành khởi tạo Monorepo tại `d:\AIOT`, khởi tạo Git local, tạo trọn bộ tài liệu, 15 ADRs, hợp đồng OpenAPI 3.1, JSON Schemas và giáo trình tiếng Việt. Được duyệt Conditional Approval.
- **2026-12-01 (Phase 1):**
  - Hoàn tất xác minh OpenAPI 3.1.0 bằng `openapi-spec-validator 0.9.0` trong `.venv-tools`.
  - Hoàn tất Environment Audit máy Windows 11 (`i5-13420H`, 15.68 GB RAM, Intel UHD — không CUDA).
  - Xác minh phần cứng Read-Only qua `COM11` (`CH343`): chip `ESP32-S3 (QFN56) rev v0.2`, 16MB Quad Flash (`eFuse 3.3V`), 8MB Octal PSRAM 80MHz, MAC `30:ed:a0:29:4c:5c`, phát hiện firmware `xiaozhi v2.5.3` (`ESP-IDF v6.1`).
  - Tạo hạ tầng Docker Compose (`postgres` + `pgvector`, `mosquitto` ACL, `redis` optional) và bộ script PowerShell tự động hóa.
