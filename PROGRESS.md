# NOVA AIoT — Project Progress Pointer

> **Checkpoint 2026-12-15:**
> - **Smart Home Hub (`/app/smart-home`) & Learning Sync:** Hoàn thiện Smart Home Hub (`SmartHubPage`, `RoomsPanel` gán phòng/All ON-OFF, `ScenesPanel` chỉnh sửa scene & tham số `SET_BRIGHTNESS`/`SET_SPEED`, `AutomationsPanel` chỉnh sửa rule & bộ lọc). Bổ sung `RobotLearningBridge` + endpoint `/api/v1/reminders/{id}/notify` và `/api/v1/pomodoro/sessions/{id}/sync-robot` để đẩy thông báo Reminder & đếm ngược Pomodoro trực tiếp lên màn hình LCD ESP32-S3 (`SHOW_POMODORO`, `NOTIFY`).
> - **Computer Vision & AI Engine:** Hoàn thiện Saved Vision Gallery + Face Recognition (`Nghĩa`), đồng thời bổ sung đồng hồ thời gian thực (`Asia/Ho_Chi_Minh`, UTC+7) vào `context_builder.py` giúp bot trả lời đúng ngày/giờ thật.
> - **Kiểm chứng 2026-12-15:** Web `tsc --noEmit` (`0` lỗi), `vitest` **`8/8` files (`35/35` passed)**; Python AI Engine **`30 passed, 3 skipped`**; Java Backend `mvnw.cmd test-compile` **`BUILD SUCCESS`** (`123` file chính + `9` file test); ESP-IDF firmware build `nova_robot.bin` **`2,862,064 bytes`** (`32%` trống phân vùng app). `HOLD v1.0` chờ nạp test trực quan firmware mới lên `COM11`, soak test 2h/8–24h và nghiệm thu release.

> **Checkpoint 2026-12-14:**
> - **ESP32-S3 Robot (`COM11`):** Kết nối ổn định `wifi=1 provisioned=1 ws=1` tới `192.168.137.1:8080/ws/robot`, tích hợp `espressif/esp-who` (`OV3660`, `face_scan`, `see describe`, `/api/v1/robots/vision-analyze`), hiển thị `ONLINE` trên NOVA Studio Web.
> - **ESP32-WROOM-32 IoT (`192.168.137.166`, `D4:D4:DA:1A:A4:40`):** Kết nối thật **Đèn học (`GPIO 27`)** và **Quạt bàn (`GPIO 26`)** qua cầu nối [esp_http_bridge.py](scripts/esp_http_bridge.py) ↔ Mosquitto `127.0.0.1:1883`, xác nhận `ONLINE` và `ACKNOWLEDGED`.
> - **Java Backend + Web (`apps/backend`, `apps/web`):** Hoàn thiện `RobotService` startup cleanup + 90s heartbeat watchdog, `PATCH/DELETE /api/v1/robots/{id}`, `PATCH/DELETE /api/v1/devices/{id}`, `DELETE /api/v1/conversations/{id}`, cùng giao diện Robots/IoT/Chat có thanh cuộn và bộ lọc đầy đủ.
> - **Kiểm chứng 2026-12-14:** `RobotAndSecurityIntegrationTest` `4/4` (`BUILD SUCCESS`), `ConversationAndAiToolIntegrationTest` `4/4` (`BUILD SUCCESS`), `tsc --noEmit` `0` lỗi, `vitest` `7/7` files (`33/33` passed). `NOVA v1.0` giữ trạng thái `HOLD v1.0` chờ đóng các hạng mục soak test, Voice Phase B và nghiệm thu release.

> **Nghiệm thu 2026-12-13. HOLD v1.0.** Java 13/13, AI mock 28 pass và 3 skip, Flutter 23/23, firmware/simulator host 33/33. Web build đạt, Vitest lần đầu 29/30 do timeout, chạy lại 30/30. Learning live qua tài liệu text, citation, isolation, flashcard và analytics với AI mock. Quiz live trả HTTP 400 do lệch hợp đồng Java ↔ Python. COM11 đọc diag thấy Wi-Fi lên và WS ngắt. Xem [hồ sơ nghiệm thu](docs/audit/final-acceptance/README.md).

> Checkpoint 2026-12-13 — Phase 9, Git HEAD 63cec23. Backend 13/13 Testcontainers, Web 30/30 và build đạt. Edge headless đã tải GLB và render biểu cảm HAPPY với API giả lập. Flutter 3.50.3, Dart 3.14.3, analyze sạch, 23/23 test và APK debug đã build, chữ ký v2 hợp lệ. Đã qua onboarding, xác thực với Java backend, mở Dashboard và kết nối realtime trên AVD Android 35. AI Engine 28 passed, 3 skipped. ESP-IDF build 1.069.552 byte, 33 host tests đạt. Compose production đã build 4 image và qua HTTPS/WSS và MQTT/TLS cục bộ. Người dùng yêu cầu giữ nguyên firmware COM11.

> Kiểm tra bổ sung. Lịch sử telemetry đã có trên Web, 13/13 Testcontainers và 30/30 Vitest đạt. Robot mô phỏng đã qua pairing, heartbeat, sự kiện client, lệnh chỉnh âm lượng và ACK qua WSS trên stack Compose riêng.

> **Cập nhật lần cuối:** 2026-12-13
> Checkpoint 2026-12-11: Đã flash COM11, boot và chạy loopback. Sau khi lưu địa chỉ backend LAN mới và reset, UART xác nhận wifi=1 và ws=1. Backend 13/13, Web 30/30 (tuần tự). NOVA v1.0 chưa đạt release gate.
> [Checkpoint Phase 9](./docs/00-project-status/phase-9-progress-report.md)

Xem sổ kế hoạch thực thi tổng thể, tiến độ và ma trận kiểm chứng tại:
- [docs/00-project-status/master-execution-plan.md](./docs/00-project-status/master-execution-plan.md) — **Master Execution Plan & Persistent Task Ledger (Phase 4 -> Phase 9 -> NOVA v1.0)**
- [docs/00-project-status/project-progress.md](./docs/00-project-status/project-progress.md) — Theo dõi tiến độ toàn vòng đời dự án (Phase 0–9) & nhật ký cột mốc
- [docs/00-project-status/phase-8-completion-report.md](./docs/00-project-status/phase-8-completion-report.md) — Báo cáo tiến độ & kiểm chứng Phase 8 Backend + AI Engine (`12/12` Java Testcontainers, `28 passed` Python AI Engine, OpenAPI `OK`)
- [docs/00-project-status/phase-7-completion-report.md](./docs/00-project-status/phase-7-completion-report.md) — Báo cáo hoàn thành Phase 7 (AIoT Smart Hub, Scenes, Automations, Reminders & Pomodoro: Java Testcontainers `11/11`, Vitest `23/23`, firmware-node pytest `7/7`, OpenAPI `OK`)
- [docs/00-project-status/phase-6-completion-report.md](./docs/00-project-status/phase-6-completion-report.md) — Báo cáo Phase 6, đã khôi phục Flutter 3.50.3, analyze sạch và 23/23 test. Xem checkpoint Phase 9 cho APK.
- [docs/00-project-status/phase-5-completion-report.md](./docs/00-project-status/phase-5-completion-report.md) — Báo cáo hoàn thành Phase 5 (NOVA Studio Web: `9/9` Java Testcontainers + CORS, `12/12` Vitest, `0` tsc errors, Vite bundle `432.32 kB`)
- [docs/00-project-status/phase-4-master-plan.md](./docs/00-project-status/phase-4-master-plan.md) — WBS Phase 4A–4G & Checklist STEP 1–8
- [docs/00-project-status/phase-4-completion-report.md](./docs/00-project-status/phase-4-completion-report.md) — Ma trận kiểm chứng nghiêm ngặt (`Implemented` / `Compile Verified` / `Host Test Verified` / `Physical Hardware Verified` / `Not Verified`) & Cổng xác nhận Flash
- [docs/00-project-status/phase-3.1-completion-report.md](./docs/00-project-status/phase-3.1-completion-report.md) — Báo cáo hoàn thành Phase 3.1 (Real Hybrid AI)
