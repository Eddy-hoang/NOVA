# NOVA AIoT — Phase 4 Master Plan Tracker (Physical Robot Integration)

> **Trạng thái tổng thể:** **Phase 4A PASSED — Phase 4B Audio & 4C/4D Voice API Foundation Verified**  
> **Tiến độ Work Breakdown Structure:** **`22 / 94` tasks hoàn thành** (`4A: 15/15` PASSED; `4B: 5/17` đã xác minh thực tế loa MAX98357A + sửa lỗi lặp I2S DMA `auto_clear`, thu âm sống INMP441, nút/lệnh UART `vol`/`bright`; `4C/4D: 2/24` hoàn thiện & kiểm thử endpoint `POST /api/v1/robots/voice-turn` dùng `X-Device-Token`).

---

## 1. Cấu trúc 7 Nhóm Công việc Chính thức (Phase 4A–4G)

| Nhóm | Tên Workstream | Phạm vi cốt lõi | Tiến độ | Gate Review |
| :---: | :--- | :--- | :---: | :--- |
| **4A** | Safety & Firmware Foundation | M4.0 closure, khám phá chip/eFuse, backup 16MB Xiaozhi, build & flash đầu tiên | `15/15` | **Review Gate 4A *(PASSED — 2026-12-01)*** |
| **4B** | Peripheral Engineering | INMP441 RX, MAX98357A TX, LCD SPI + LVGL, OV3660 Camera, Input Button | `5/17` | In Progress *(Loa & Mic đã chạy thật)* |
| **4C** | Connected Robot | Wi-Fi STA/NVS provisioning, LAN backend, Device Auth & Pairing, WebSocket/MQTT | `1/12` | In Progress *(Chờ nhập Wi-Fi & `pair` thật)* |
| **4D** | Physical Voice AI | Push-to-talk vật lý, Device Voice API, Real STT/LLM/TTS, tối ưu STT người thật | `1/12` | In Progress *(Backend `/robots/voice-turn` đã pass Testcontainers)* |
| **4E** | Interaction & Emotion | 10-state FSM thực tế, 9 biểu cảm LVGL + tách Robot State vs Emotion State | `0/12` | — |
| **4F** | Physical AIoT | Voice-to-IoT E2E, thực thi thật `volume` / `brightness`, MQTT ACK, guardrails | `0/9` | Review Gate 4F |
| **4G** | QA, Security & Release | Latency/RAM benchmark, soak test 2h/8–24h, security audit, tài liệu & Acceptance Demo | `0/17` | Final Phase 4 Gate |

---

## 2. Thứ tự Thực hiện Bắt buộc

```text
Backup Xiaozhi (16MB + SHA-256 + metadata)
  -> Verify Backup (16,777,216 bytes)
  -> Flash NOVA (COM11)
  -> First Boot & Watchdog Check
  -> Wi-Fi + Speaker + Microphone
  -> Physical Voice Assistant (Phase A PTT)
  -> LCD + Emotion Engine + Camera
  -> Physical AIoT Integration
  -> Security + Performance + Stability
  -> Phase 4 Review Gate
  -> Phase 5 (NOVA Studio Web)
```

---

## 3. Thiết kế Biểu cảm LVGL Đề xuất (Phase 4E)
- **9 biểu cảm mục tiêu (LVGL primitives + animations, không dùng ảnh GIF nặng):** `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `HAPPY`, `SAD`, `SURPRISED`, `SLEEPING`, `ERROR`.
- **Nguyên tắc tách trạng thái:** Tách riêng `Robot State` (10 trạng thái trong [nova_state_machine.h](../../firmware/robot/components/state_machine/include/nova_state_machine.h)) khỏi `Emotion State` (ví dụ robot đang `SPEAKING` đồng thời hiển thị biểu cảm `HAPPY`), kèm chỉ báo quyền riêng tư khi Mic hoặc Camera đang hoạt động.

---

## 4. Ghi nhận Phát hiện Kiểm tra Mã nguồn Sớm (Giải quyết ở Phase 4C / 4D)
1. **Device-Authenticated Voice Endpoint (M4.8):**
   - Trong [ConversationController.java](../../apps/backend/src/main/java/com/nova/conversation/ConversationController.java), luồng `/api/v1/conversations/...` hiện chỉ chấp nhận User JWT; chưa có endpoint thoại xác thực bằng `deviceToken` cấp từ `/api/v1/robots/provision`.
   - **Yêu cầu xử lý ở 4C/4D:** Bổ sung cơ chế xác thực thiết bị (`deviceToken`) cho phép robot thực hiện hội thoại trong phạm vi `tenantId` và tài khoản sở hữu đã ghép nối — **tuyệt đối không** lưu mật khẩu người dùng hay User/Admin JWT cứng trên ESP32.
2. **Xử lý HTTP Response Body & Decode Audio trên ESP32 (`nova_network.c`):**
   - Trong [nova_network.c](../../firmware/robot/components/network/nova_network.c), lệnh gọi `esp_http_client_perform()` hiện chưa gắn `event_handler` để gom response body vào buffer PSRAM trước `esp_http_client_read()`, và `nova_protocol_voice_turn()` chưa giải mã trường `audioBase64` phản hồi thành `*out_wav_reply`.
   - **Yêu cầu xử lý trước khi test Physical Voice E2E (4D):** Gắn `HTTP_EVENT_ON_DATA` handler cấp phát buffer từ PSRAM (`MALLOC_CAP_SPIRAM`) và giải mã Base64 WAV phản hồi kèm kiểm tra giới hạn kích thước an toàn.

---

## 5. Phạm vi Loại trừ khỏi Phase 4 (Giữ nguyên Roadmap Option B)
- **Không triển khai trong Phase 4:** Wake Word (`"NOVA ơi"`), Full-duplex Voice, Opus Streaming, AEC (Phase 8); AI Vision/OCR hoàn chỉnh, RAG & Long-term Memory (Phase 8); Web Dashboard (Phase 5); Mobile App & BLE Provisioning hoàn chỉnh (Phase 6); Thiết bị IoT vật lý ngoài simulator (Phase 7); 3D Digital Twin & vỏ Blender (Phase 9).

---

## 6. Tài liệu & Kiểm chứng Liên quan
- Báo cáo hiện trạng Pre-Flash & Safety Gate: [phase-4-completion-report.md](./phase-4-completion-report.md)
- Phân tích chân GPIO & eFuse Read-Only `COM11`: [esp32-s3-n16r8-cam-pinmap.md](../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md)
- Hướng dẫn build, monitor & backup firmware: [firmware/robot/README.md](../../firmware/robot/README.md)
- Script sao lưu an toàn 16MB Flash + `backup-metadata.json`: [firmware-backup.ps1](../../scripts/firmware-backup.ps1)
