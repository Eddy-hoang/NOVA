# NOVA AIoT — Project Progress Pointer

> **Cập nhật lần cuối:** 2026-12-11  
> **Trạng thái hiện tại:** **Phase 7 — DONE (Backend + Web Integration Verified)** *(Java Testcontainers `11/11`, AI Engine `15 passed / 3 skipped`, OpenAPI 3.1 `OK`, firmware-node pytest `7/7`, Vitest `23/23`, `0` tsc errors, Vite bundle `470.16 kB`; Telemetry Charts / live Docker E2E / node IoT vật lý chưa thực hiện)* | **Phase 6 — IMPLEMENTED / BLOCKED** *(Flutter & Android SDK not installed on workstation — 35 files, 26 Dart files verified via static import check; `flutter test` & APK build pending SDK)* | **Phase 5 — DONE (Compile/Test/Build Verified)** *(`9/9` Java Testcontainers with CORS, `12/12` Vitest, `0` tsc errors, Vite bundle `432.32 kB`)* | **Phase 4 — PARTIALLY_COMPLETE / BLOCKED (Pre-Flash Gate — Physical Acceptance Pending)** *(Software/Build/Host C-Tests `COMPILE_VERIFIED` & `HOST_TEST_VERIFIED`)*  
> **Pha kế tiếp:** **Phase 8 — Learning, RAG, Vision, Memory & Voice Phase B** & **Phase 6 SDK Verification** *(khi cài Flutter & Android SDK)* & **Phase 4 Physical Acceptance** *(chờ cấp phép Flash)*

Xem sổ kế hoạch thực thi tổng thể, tiến độ và ma trận kiểm chứng tại:
- [docs/00-project-status/master-execution-plan.md](./docs/00-project-status/master-execution-plan.md) — **Master Execution Plan & Persistent Task Ledger (Phase 4 -> Phase 9 -> NOVA v1.0)**
- [docs/00-project-status/project-progress.md](./docs/00-project-status/project-progress.md) — Theo dõi tiến độ toàn vòng đời dự án (Phase 0–9) & nhật ký cột mốc
- [docs/00-project-status/phase-7-completion-report.md](./docs/00-project-status/phase-7-completion-report.md) — Báo cáo hoàn thành Phase 7 (AIoT Smart Hub, Scenes, Automations, Reminders & Pomodoro: Java Testcontainers `11/11`, Vitest `23/23`, firmware-node pytest `7/7`, OpenAPI `OK`)
- [docs/00-project-status/phase-6-completion-report.md](./docs/00-project-status/phase-6-completion-report.md) — Báo cáo triển khai Phase 6 (NOVA Mobile App: `IMPLEMENTED / BLOCKED` — 35 files, 26 Dart files verified via static import check; `flutter test` & APK build pending Flutter & Android SDK)
- [docs/00-project-status/phase-5-completion-report.md](./docs/00-project-status/phase-5-completion-report.md) — Báo cáo hoàn thành Phase 5 (NOVA Studio Web: `9/9` Java Testcontainers + CORS, `12/12` Vitest, `0` tsc errors, Vite bundle `432.32 kB`)
- [docs/00-project-status/phase-4-master-plan.md](./docs/00-project-status/phase-4-master-plan.md) — WBS Phase 4A–4G & Checklist STEP 1–8
- [docs/00-project-status/phase-4-completion-report.md](./docs/00-project-status/phase-4-completion-report.md) — Ma trận kiểm chứng nghiêm ngặt (`Implemented` / `Compile Verified` / `Host Test Verified` / `Physical Hardware Verified` / `Not Verified`) & Cổng xác nhận Flash
- [docs/00-project-status/phase-3.1-completion-report.md](./docs/00-project-status/phase-3.1-completion-report.md) — Báo cáo hoàn thành Phase 3.1 (Real Hybrid AI)
