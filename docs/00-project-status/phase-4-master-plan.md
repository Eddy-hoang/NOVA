# NOVA AIoT — Phase 4 Master Plan Tracker (Physical Robot Integration)

> **Trạng thái tổng thể:** **Partially Complete / In Progress (Awaiting Flash Authorization & Physical Acceptance)**  
> **Tiến độ Work Breakdown Structure:** **`22 / 94` tasks Physical/Baseline Verified** + **`26 / 94` tasks Implemented & Compile/Host Verified** *(tổng `48 / 94` hoàn thiện kỹ thuật trước Flash; bản build mới `nova_robot.bin = 987,696 bytes` (`0xf1230`) chưa flash lên `COM11`)*

---

## 1. Cấu trúc 7 Nhóm Công việc Chính thức (Phase 4A–4G)

| Nhóm | Tên Workstream | Phạm vi cốt lõi | Tiến độ Physical / Baseline | Tiến độ Implemented / Host Verified | Gate Review |
| :---: | :--- | :--- | :---: | :---: | :--- |
| **4A** | Safety & Firmware Foundation | M4.0 closure, khám phá chip/eFuse, backup 16MB Xiaozhi, build & flash đầu tiên | `15/15` | `15/15` | **Review Gate 4A *(PASSED — 2026-12-01)*** |
| **4B** | Peripheral Engineering | INMP441 RX, MAX98357A TX, LCD SPI (ST7789), OV3660 Camera, Input Button | `5/17` *(Loa/Mic/UART/LEDC)* | `+6` (`11/17`) *(ST7789, OV3660, PTT 30ms + GPIO0 guard)* | In Progress *(Chờ Flash & xác minh LCD/Cam/PTT vật lý)* |
| **4C** | Connected Robot | Wi-Fi STA/NVS provisioning, LAN backend, Device Auth & Pairing, WebSocket/MQTT | `1/12` *(Provision/NVS)* | `+4` (`5/12`) *(RFC 6455 WS client + Backend WS ACK Testcontainers `2/2`)* | In Progress *(Chờ Flash, Wi-Fi STA & `pair` thật)* |
| **4D** | Physical Voice AI | Push-to-talk vật lý, Device Voice API, Real STT/LLM/TTS, tối ưu STT người thật | `1/12` *(`/robots/voice-turn`)* | `+2` (`3/12`) *(PSRAM/Base64 + `ptt_worker_task`)* | In Progress *(Chờ Flash & nghiệm thu nghe thật `talk`/`loopback`)* |
| **4E** | Interaction & Emotion | 10-state FSM thực tế, 9 biểu cảm + tách Robot State vs Emotion State | `0/12` | `+6` (`6/12`) *(9 emotions, RGB565 renderer, privacy badges, FSM sync)* | In Progress *(Chờ Flash & kiểm tra hiển thị LCD)* |
| **4F** | Physical AIoT | Voice-to-IoT E2E, thực thi thật `volume` / `brightness`, MQTT ACK, guardrails | `0/9` | `+3` (`3/9`) *(`SET_VOLUME` & guarded `SET_BRIGHTNESS` ACK + WS push)* | Review Gate 4F *(Pending Physical E2E)* |
| **4G** | QA, Security & Release | Latency/RAM benchmark, soak test 2h/8–24h, security audit, tài liệu & Acceptance Demo | `0/17` | `+5` (`5/17`) *(`validate-phase4.ps1` Exit 0, `15/15` fw+C tests, `8/8` Java, `13/13` AI, E2E Mock `21/21` + `27/27`)* | Final Phase 4 Gate *(Pending Flash & Physical Soak)* |

---

## 2. Checklist Thực thi Wave 1–4 (STEP 1–8)

- [x] **STEP 1 — Git Checkpoint & Secret Hygiene:** Local commit `4b0c0f3` trên `main` (47 files, `+2922/-46`, chưa `git push`), `git ls-files .env apps/ai-engine/.models backups firmware/robot/build` trống, `0` bí mật thật bị theo dõi.
- [x] **STEP 2 — Runtime Recovery & Phase 3 Regression:** `nova-postgres` (`:5433`) và `nova-mosquitto` (`:1883`) healthy; `scripts/validate-phase3.ps1` Exit 0; kiểm tra tạm thời `:8000/internal/v1/health` (`200`, `mode:hybrid`, `gemini-3.5-flash-lite`, `faster-whisper:tiny`, `piper:vi_VN-vais1000-medium`) và `:8080/actuator/health` (`200`) rồi dừng sạch.
- [x] **STEP 3 — Backup Verification & Read-Only COM11 Diagnostics:** Khớp backup Xiaozhi `16,777,216` bytes (`SHA-256: 38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867`), trích manh mối binary (`bread-compact-wifi-s3cam`, `ST7789` + `SPI3_HOST`, `OV3660`/`OV2640`/`OV5640`, `iot_button_new_gpio_device`), và đọc `diag` + `mic 2000` (`32000` mẫu, `31998` nonzero) trên build cũ `eed9e93-dirty` mà không flash/erase.
- [x] **STEP 4 — Robot WebSocket Client & Command/ACK:** Tạo `firmware/robot/components/protocol/` ([nova_ws_client.h](../../firmware/robot/components/protocol/include/nova_ws_client.h), [nova_ws_client.c](../../firmware/robot/components/protocol/nova_ws_client.c)) với RFC 6455, `X-Device-Token`, `HEARTBEAT` 15s, backoff `1s->16s`, `SET_VOLUME`/`SET_BRIGHTNESS` + ACK; bổ sung `robotWebSocketAuthHeartbeatAndCommandAckFlow` trong [RobotAndSecurityIntegrationTest.java](../../apps/backend/src/test/java/com/nova/robot/RobotAndSecurityIntegrationTest.java) (`2/2` pass).
- [x] **STEP 5 — LCD ST7789 & Emotion Engine:** Tạo `firmware/robot/components/emotion/` ([nova_emotion.h](../../firmware/robot/components/emotion/include/nova_emotion.h)) với 9 biểu cảm tách rời 10-state FSM + RGB565 vector renderer + chỉ báo quyền riêng tư `mic_active`/`cam_active`; cập nhật `firmware/robot/components/display/` ([nova_display.c](../../firmware/robot/components/display/nova_display.c)) với driver ST7789 `SPI3_HOST` (giữ `CONFIG_NOVA_LCD_ENABLE_ST7789=n` mặc định tới khi xác minh phần cứng).
- [x] **STEP 6 — OV3660 Camera & Debounced PTT Input:** Tạo `firmware/robot/components/camera/` ([nova_camera.c](../../firmware/robot/components/camera/nova_camera.c)) single-shot PSRAM DMA có cờ bảo vệ `CONFIG_NOVA_CAMERA_VERIFIED=n`, và `firmware/robot/components/input/` ([nova_input.c](../../firmware/robot/components/input/nova_input.c)) chống dội 30ms + long-press 2000ms + bảo vệ `GPIO0` sau `CONFIG_NOVA_PTT_GPIO_VERIFIED=n`.
- [x] **STEP 7 — Firmware Integration, Build & Non-Destructive Validation:** Tích hợp trong [app_main.c](../../firmware/robot/main/app_main.c) và [Kconfig.projbuild](../../firmware/robot/main/Kconfig.projbuild), mở rộng [test_firmware_logic.py](../../firmware/robot/tests/test_firmware_logic.py) + [c_unit_runner.c](../../firmware/robot/tests/c_unit_runner.c) lên `15/15` tests (`8` C unit tests, `3,882` assertions, gồm `240x240` 40-line strip parity cho cả 9 biểu cảm); build liên kết guarded `[1073/1073]` pass trong `%TEMP%`; E2E Mock live đạt `21/21` (Phase 2) + `27/27` (Phase 3); chạy [validate-phase4.ps1](../../scripts/validate-phase4.ps1) đạt **Exit 0** (`nova_robot.bin = 987,696 bytes` / `0xf1230`, `76%` trống `ota_0`, `15/15` firmware host+C tests, `8/8` Java Testcontainers, `13/13` AI Engine tests + `3 skipped`, `0` lỗi [validate_phase0.py](../../scripts/validate_phase0.py)).
- [ ] **STEP 8 — User Flash Authorization & Physical Acceptance (PENDING):** Chỉ thực hiện khi người dùng cấp phép flash build mới lên `COM11`: flash `nova_robot.bin`, cấu hình `wifi` + `pair`, nghiệm thu nghe thật `talk`/`loopback`, WebSocket runtime, thử nghiệm `CONFIG_NOVA_LCD_ENABLE_ST7789`, `CONFIG_NOVA_CAMERA_VERIFIED`, `CONFIG_NOVA_PTT_GPIO_VERIFIED`, Physical AIoT E2E và soak test.

---

## 3. Thứ tự Thực hiện Bắt buộc

```text
Backup Xiaozhi (16MB + SHA-256 + metadata)            [DONE]
  -> Verify Backup (16,777,216 bytes)                 [DONE]
  -> Flash NOVA Phase 4A (COM11) & Boot/Mic/Speaker   [DONE — build cũ eed9e93-dirty]
  -> Wave 1–4 Software Integration & Validate Gate    [DONE — Exit 0, build mới 0xf1230]
  -> User Flash Authorization & Flash Build Mới       [NEXT — Awaiting Approval]
  -> Wi-Fi + Pairing + Physical Voice (talk/loopback) [NOT VERIFIED]
  -> WebSocket Runtime + LCD + Emotion + Camera + PTT [NOT VERIFIED]
  -> Physical AIoT E2E + Security + Soak Benchmark    [NOT VERIFIED]
  -> Phase 4 Review Gate -> Phase 5 (NOVA Studio Web)
```

---

## 4. Thiết kế Biểu cảm & Tách Trạng thái (Phase 4E)
- **9 biểu cảm đã triển khai trong `nova_emotion` (RGB565 primitive/vector renderer + tùy chọn `#ifdef CONFIG_NOVA_LVGL_ENABLE`):** `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `HAPPY`, `SAD`, `SURPRISED`, `SLEEPING`, `ERROR`.
- **Nguyên tắc tách trạng thái:** Tách riêng `Robot State` (10 trạng thái trong [nova_state_machine.h](../../firmware/robot/components/state_machine/include/nova_state_machine.h)) khỏi `Emotion State` trong [nova_emotion.h](../../firmware/robot/components/emotion/include/nova_emotion.h), kèm cờ quyền riêng tư `mic_active` và `cam_active` (badge góc trên phải khi render LCD).

---

## 5. Ghi nhận Kỹ thuật & Bảo vệ Phần cứng Chưa Đo Kiểm
1. **Device-Authenticated Voice Endpoint (M4.8):** Đã bổ sung `POST /api/v1/robots/voice-turn` (`X-Device-Token`) và kiểm thử WebSocket + Command/ACK qua [RobotAndSecurityIntegrationTest.java](../../apps/backend/src/test/java/com/nova/robot/RobotAndSecurityIntegrationTest.java).
2. **Bảo vệ Phần cứng Chưa Xác minh Vật lý (`Kconfig.projbuild`):**
   - `CONFIG_NOVA_LCD_ENABLE_ST7789=n` (mặc định tắt; driver ST7789 `SPI3_HOST` `240x240` chỉ biên dịch kích hoạt sau khi xác nhận phần cứng; `SET_BRIGHTNESS` trả `FAILED` ACK rõ ràng khi panel chưa sẵn sàng).
   - `CONFIG_NOVA_CAMERA_VERIFIED=n` (mặc định tắt; `nova_camera_capture_jpeg` trả `ESP_ERR_NOT_SUPPORTED` tới khi xác nhận pinout OV3660 thực tế).
   - `CONFIG_NOVA_PTT_GPIO_VERIFIED=n` (mặc định tắt physical GPIO0 ISR để tránh chạm chân strapping BOOT; trigger phần mềm `ptt [press|release|long]` vẫn hoạt động để test logic).

---

## 6. Phạm vi Loại trừ khỏi Phase 4 (Giữ nguyên Roadmap Option B)
- **Không triển khai trong Phase 4:** Wake Word (`"NOVA ơi"`), Full-duplex Voice, Opus Streaming, AEC (Phase 8); AI Vision/OCR hoàn chỉnh, RAG & Long-term Memory (Phase 8); Web Dashboard (Phase 5); Mobile App & BLE Provisioning hoàn chỉnh (Phase 6); Thiết bị IoT vật lý ngoài simulator (Phase 7); 3D Digital Twin & vỏ Blender (Phase 9).

---

## 7. Tài liệu & Kiểm chứng Liên quan
- Báo cáo hiện trạng & ma trận kiểm chứng Phase 4: [phase-4-completion-report.md](./phase-4-completion-report.md)
- Phân tích chân GPIO & eFuse Read-Only `COM11`: [esp32-s3-n16r8-cam-pinmap.md](../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md)
- Hướng dẫn build, monitor & backup firmware: [firmware/robot/README.md](../../firmware/robot/README.md)
- Script kiểm chứng không phá hủy Phase 4: [validate-phase4.ps1](../../scripts/validate-phase4.ps1)
- Script sao lưu an toàn 16MB Flash + `backup-metadata.json`: [firmware-backup.ps1](../../scripts/firmware-backup.ps1)
