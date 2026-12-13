# Phase 7 Completion Report — AIoT Smart Hub, Scenes, Automations, Reminders & Pomodoro

> Bổ sung 2026-12-13. Lịch sử telemetry đã mở trên Web và có API kiểm tra quyền tenant. Backend 13/13 và Web 30/30 đạt. Đọc báo cáo Phase 9 cho kiểm chứng mới. Các kết quả phần dưới là lịch sử.

> **Ngày:** 2026-12-11  
> **Trạng thái:** **DONE (Backend + Web Integration Verified)** — chỉ báo cáo kết quả đã quan sát từ công cụ.  
> **Không nằm trong phạm vi đã chạy:** Telemetry Charts, kích hoạt MQTT/TLS, live Docker E2E (Sensor → Rule → Command → Audit), node IoT vật lý, Phase 4 flash vật lý, Phase 6 Flutter SDK.

## 1. Phạm vi triển khai

| Thành phần | Đường dẫn | Trạng thái |
| :--- | :--- | :--- |
| Flyway `V4` (schema `core`) | [V4__phase7_smarthub_and_learning_core.sql](../../apps/backend/src/main/resources/db/migration/V4__phase7_smarthub_and_learning_core.sql) | `INTEGRATION_VERIFIED` |
| Java `com.nova.automation` + `com.nova.learning` | [automation](../../apps/backend/src/main/java/com/nova/automation/), [learning](../../apps/backend/src/main/java/com/nova/learning/) | `INTEGRATION_VERIFIED` |
| AI tool allowlist (`scene.execute`, `reminder.create`, `learning.start_pomodoro`, `learning.stop_pomodoro`) | [AiToolExecutionGateway.java](../../apps/backend/src/main/java/com/nova/conversation/AiToolExecutionGateway.java), [registry.py](../../apps/ai-engine/app/tools/registry.py) | `INTEGRATION_VERIFIED` |
| OpenAPI | [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml) | Validator `OK` |
| Firmware nodes | [firmware/iot-nodes](../../firmware/iot-nodes/README.md) | `HOST_TEST_VERIFIED` |
| Web UI | [apps/web/src](../../apps/web/src/api/smartHubApi.ts) | `HOST_TEST_VERIFIED` |

Ranh giới Option B được giữ nguyên: Java thực thi mọi lệnh (JWT, tenant isolation, cooldown/anti-loop, idempotency, `audit_logs`); Python chỉ đề xuất tool call; Web chỉ gọi Java `/api/v1/*`.

## 2. Bằng chứng kiểm chứng đã quan sát

| Hạng mục | Lệnh | Kết quả |
| :--- | :--- | :--- |
| Java Testcontainers | `mvnw.cmd test` (`apps/backend`) | **11 run, 0 failures, 0 errors, 0 skipped**, `BUILD SUCCESS` (gồm `SmartHubAndPomodoroIntegrationTest`, Flyway V4 trong `TenantMigrationTest`) — báo cáo bởi `p7-backend-iot` |
| AI Engine | `pytest -q apps/ai-engine/tests` | **15 passed, 3 skipped** (test cloud opt-in) — báo cáo bởi `p7-backend-iot` |
| OpenAPI 3.1 | `openapi-spec-validator public-api.v1.yaml` | **OK** — báo cáo bởi `p7-backend-iot` |
| Firmware nodes | `pytest -v firmware/iot-nodes/tests` | **7 passed** (GCC `-Wall -Wextra -Werror` + schema conformance) — báo cáo bởi `p7-iot-nodes` |
| Web typecheck | `npm run typecheck` (`tsc --noEmit`) | **0 errors** (quan sát trực tiếp) |
| Web tests | `npm test` (`vitest run`) | **5 files, 23/23 passed** (12 test Phase 5 + 6 API-client + 5 UI mới; toàn bộ mock `fetch`, 0 network call) |
| Web build | `npm run build` | `1675` modules, `dist/assets/index-*.js` **470.16 kB** (gzip `135.28 kB`), CSS `24.93 kB` |

## 3. Web UI Phase 7 (`apps/web`)

- **API clients** ([smartHubApi.ts](../../apps/web/src/api/smartHubApi.ts), [smartHubTypes.ts](../../apps/web/src/api/smartHubTypes.ts)) dùng lại `apiRequest` (Bearer, refresh 401, RFC 9457 `ApiError`, `X-Idempotency-Key`): `roomsApi`, `scenesApi` (`execute`), `automationsApi` (`setEnabled`, `run`, `listRuns`), `remindersApi` (`?status=`, `complete`, `cancel`), `pomodoroApi` (`start/pause/resume/stop/stats`).
- **Routes & sidebar:** `/app/smart-home` và `/app/automations` ([SmartHubPage.tsx](../../apps/web/src/pages/SmartHubPage.tsx): tab Rooms & Devices / Scenes / Automations), `/app/reminders` ([RemindersPage.tsx](../../apps/web/src/pages/RemindersPage.tsx)), `/app/study` ([StudyPage.tsx](../../apps/web/src/pages/StudyPage.tsx)); [AppLayout.tsx](../../apps/web/src/components/AppLayout.tsx) có thêm 3 mục điều hướng.
- **Scenes:** tạo scene nhiều action, **Execute Scene**, hiển thị từng action `DISPATCHED`/`FAILED` + trạng thái `SUCCESS`/`PARTIAL_FAILURE`/`FAILED` ([ScenesPanel.tsx](../../apps/web/src/components/smarthub/ScenesPanel.tsx)).
- **Automations:** tạo/bật-tắt/xóa, **Run Now**, lịch sử run (`SUCCESS`, `SKIPPED_COOLDOWN`, `SKIPPED_DISABLED`, `BLOCKED_LOOP`…) ([AutomationsPanel.tsx](../../apps/web/src/components/smarthub/AutomationsPanel.tsx)).
- **Reminders:** lọc `PENDING`/`COMPLETED`/`CANCELLED`, tạo với `dueAt` (ISO) + timezone, complete/cancel/delete.
- **Pomodoro:** countdown tính từ trạng thái backend (`completedFocusSeconds` + `now - startedAt` khi `RUNNING`; resume reset `startedAt` phía server), Pause/Resume/Stop (Complete/Cancel), thẻ thống kê `totalSessions`/`completedSessions`/`totalFocusMinutes` lấy từ `/pomodoro/stats` ([PomodoroTimer.tsx](../../apps/web/src/components/smarthub/PomodoroTimer.tsx)).
- **Tests mới:** [smarthub-api.test.ts](../../apps/web/src/__tests__/smarthub-api.test.ts) (6) và [smarthub-ui.test.tsx](../../apps/web/src/__tests__/smarthub-ui.test.tsx) (5).

## 4. Giới hạn & Blocker trung thực

- **Chưa chạy:** live E2E với Docker + Vite dev (UI chưa mở trên trình duyệt thật), Telemetry Charts, kích hoạt MQTT/TLS, bảng `telemetry_samples`, trigger `TELEMETRY_THRESHOLD`/`SCHEDULE` thực thi nền.
- **Firmware nodes:** mới là template + host test; chưa build ESP-IDF, chưa flash, `tools/iot-simulator` chưa nâng cấp.
- **Phase 4 (robot vật lý):** vẫn `PARTIALLY_COMPLETE / BLOCKED` — chờ cấp phép Flash `COM11` và nghiệm thu vật lý.
- **Phase 6 (Flutter):** vẫn `IMPLEMENTED / BLOCKED` — Flutter & Android SDK chưa cài, `flutter analyze/test/build apk` chưa chạy. Mobile hiện chưa nối các endpoint Phase 7.
- Một phần phạm vi `P8-01` (persistence Pomodoro/Reminders ở Java) đã được hoàn thành sớm trong Phase 7; RAG, Vision, Memory, Voice Phase B vẫn thuộc Phase 8.

Xem [master-execution-plan.md](./master-execution-plan.md) và [project-progress.md](./project-progress.md).
