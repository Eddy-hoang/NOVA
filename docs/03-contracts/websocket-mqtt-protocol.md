# WebSocket, MQTT & Audio Protocol Specification — NOVA AIoT (Design-Only)

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline. Các thông số âm thanh/phần cứng chưa đo kiểm trên kit thật được đánh dấu rõ `proposed` hoặc `TBD`.

---

## 1. Giao thức MQTT/TLS (Robot, IoT Nodes & Spring Integration MQTT)

### 1.1. Phân cấp Topic Chuẩn
Mọi topic đều gắn `tenantId` và `deviceId` để áp dụng Mosquitto ACL chặt chẽ:

| Topic Pattern | Chiều | QoS | Retain | Mục đích |
| :--- | :--- | :---: | :---: | :--- |
| `nova/{tenantId}/devices/{deviceId}/command` | Java → Device | `1` | `false` | Gửi lệnh điều khiển kèm `commandId` (idempotency) |
| `nova/{tenantId}/devices/{deviceId}/ack` | Device → Java | `1` | `false` | Thiết bị xác nhận đã nhận và thực thi lệnh |
| `nova/{tenantId}/devices/{deviceId}/state` | Device → Java | `1` | `true` | Trạng thái hiện tại của thiết bị (đồng bộ khi reconnect) |
| `nova/{tenantId}/devices/{deviceId}/telemetry` | Device → Java | `0` | `false` | Dữ liệu cảm biến định kỳ (nhiệt độ, độ ẩm, ánh sáng) |
| `nova/{tenantId}/devices/{deviceId}/lwt` | Broker → Java | `1` | `true` | Last Will & Testament khi thiết bị mất kết nối đột ngột |

JSON Schema kiểm định payload nằm tại:
- [mqtt-command.schema.json](../../packages/protocol-specs/mqtt-command.schema.json)
- [mqtt-ack.schema.json](../../packages/protocol-specs/mqtt-ack.schema.json)
- [mqtt-telemetry.schema.json](../../packages/protocol-specs/mqtt-telemetry.schema.json)

---

## 2. Giao thức WebSocket Công khai (WSS — Web, Mobile & Robot ↔ Java)

- **Endpoint:** `wss://<host>/ws` (xác thực bằng JWT hoặc `deviceToken` qua header `Authorization` hoặc subprotocol/initial auth frame — tránh lộ token lâu dài trong URL query log ở production).
- **Heartbeat:** Ping/Pong mỗi `20s`, timeout đóng kết nối nếu mất 3 nhịp liên tiếp (`60s`).
- **Event Envelope Schema:** Xem [ws-event.schema.json](../../packages/protocol-specs/ws-event.schema.json).
  - Các event chính: `DEVICE_STATE_UPDATED`, `POMODORO_TICK`, `POMODORO_STATE_CHANGED`, `CONVERSATION_MESSAGE_APPENDED`, `ROBOT_EMOTION_CHANGED`, `ERROR`.

---

## 3. Đặc tả Giao thức Audio (Audio Protocol Specification — 2 Giai đoạn)

### 3.1. Phân pha Triển khai (Không làm phức tạp hóa trước Voice MVP)
- **Phase A — Voice MVP (Ưu tiên triển khai ở Phase 3–4):**
  - Cơ chế: **Push-to-Talk (PTT)**, **bán song công (Half-Duplex)**.
  - Luồng: Nhấn nút bắt đầu thu → Nhả nút kết thúc thu → Server chạy STT → LLM → Tool Validation → TTS → Trả về toàn bộ audio phản hồi.
  - Bộ đệm cơ bản (Basic audio buffering), vòng đời phiên hội thoại tin cậy.
- **Phase B — Real-time Voice AI (Chỉ triển khai sau khi Phase A ổn định & benchmark xong):**
  - Audio streaming liên tục 2 chiều, **VAD** (Voice Activity Detection), **Wake Word**, mã hóa **Opus**, ngắt lời (**Interruption / Barge-in**), điều khiển **Backpressure**, và **AEC** (Acoustic Echo Cancellation — `TBD`, phụ thuộc CPU/RAM còn lại trên ESP32-S3).

### 3.2. Bảng Tham số Kỹ thuật Audio & Frame Format

| Tham số | Giá trị Phase A (Voice MVP) | Giá trị Phase B (Streaming) | Trạng thái |
| :--- | :--- | :--- | :--- |
| **Message Version** | `1` (`v1`) | `1` (`v1`) | `proposed` |
| **Sample Rate** | `16000 Hz` (16 kHz) | `16000 Hz` (16 kHz) | `proposed` |
| **PCM Format** | `PCM_S16LE` (16-bit signed little-endian) | `PCM_S16LE` trước khi encode | `proposed` |
| **Channels** | `1` (Mono) | `1` (Mono) | `proposed` |
| **Codec** | Raw PCM hoặc WAV container đơn giản | **Opus** (WB/NB speech mode) | `proposed` (Phase B Opus cần benchmark CPU ESP32-S3) |
| **Frame Size / Duration** | `20 ms` (640 bytes/frame PCM 16kHz 16-bit mono) hoặc chunk `100 ms` (3200 bytes) | `20 ms` / `40 ms` Opus frame (`TBD` bitrate 16–24 kbps) | `proposed / TBD` |
| **Session ID** | `UUIDv4/v7` sinh cho mỗi lượt nói | `UUIDv4/v7` gắn với phiên streaming | `proposed` |
| **Sequence Number (`seq`)** | Số nguyên tăng dần từ `0` (`uint32`), phát hiện mất gói/sai thứ tự | `uint32` tăng dần | `proposed` |
| **Buffer Limits** | Tối đa `30 giây` / lượt PTT (~960 KB raw PCM); từ chối nếu vượt | Ring buffer tối đa `TBD` (dự kiến 20–40 frames jitter buffer) | `proposed` |
| **Timeout** | Audio inactivity `5s`, tổng thời gian xử lý turn `25s` | Idle stream timeout `30s`, turn timeout `TBD` | `proposed` |
| **Cancellation** | Client gửi control `AUDIO_CANCEL` (`sessionId`) → Java hủy request Python | Client gửi `BARGE_IN` / `AUDIO_CANCEL` | `proposed` |
| **Reconnect** | Exponential backoff (`1s, 2s, 4s, max 30s`) kèm jitter | Exponential backoff + resume capability `TBD` | `proposed` |
| **Rate Limits** | Tối đa `12 lượt PTT / phút / robot` | Tối đa `TBD` phiên song song (=1 phiên/robot) | `proposed` |
| **Authentication** | `deviceToken` ở bước handshake WSS | `deviceToken` + HMAC/Session signature | `proposed` |

### 3.3. Định dạng Binary Frame & Control Message
1. **Control Frames (JSON Text WebSocket Frame):** Tuân thủ [ws-audio-control.schema.json](../../packages/protocol-specs/ws-audio-control.schema.json) gồm các loại `AUDIO_START`, `AUDIO_END`, `AUDIO_CANCEL`, `TTS_START`, `TTS_END`, `AUDIO_ERROR`.
2. **Binary Audio Frame Format (`proposed` cho Phase A & B):**
   Cấu trúc header cố định **24 bytes (Big-Endian)** nối tiếp bởi Payload Audio:
   - Bytes `0..1` (`uint16`): Magic / Version (`0x4E56` = `"NV"`, hoặc byte 0 = `0x01` version, byte 1 = flags `0x01=uplink, 0x02=downlink, 0x04=opus`).
   - Bytes `2..3` (`uint16`): Codec & SampleRate ID (`0x0001` = PCM 16kHz 16-bit mono; `0x0002` = Opus 16kHz mono).
   - Bytes `4..19` (`16 bytes`): Binary UUID của `sessionId`.
   - Bytes `20..23` (`uint32`): `sequenceNumber` (`0, 1, 2, ...`).
   - Bytes `24..N`: Raw PCM bytes hoặc Opus packet bytes.

### 3.4. Mã lỗi Giao thức Audio (Audio Error Codes)
| Mã lỗi | Ý nghĩa | Hành động khuyến nghị |
| :--- | :--- | :--- |
| `AUDIO_UNAUTHORIZED` | Token thiết bị không hợp lệ hoặc hết hạn | Re-authenticate với `/api/v1/robots` |
| `AUDIO_RATE_LIMITED` | Gửi quá giới hạn lượt/phút | Chờ theo `retryAfterMs` |
| `AUDIO_BUFFER_OVERFLOW` | Lượt PTT vượt quá 30 giây hoặc tràn bộ đệm | Cắt phiên và thông báo người dùng nói ngắn hơn |
| `AUDIO_UNSUPPORTED_FORMAT` | Sai version, sample rate hoặc codec | Kiểm tra cấu hình firmware |
| `AUDIO_STT_FAILED` | Không nhận diện được giọng nói hoặc AI Engine lỗi | Hiển thị lỗi nhẹ trên màn hình LVGL, cho phép thử lại |
| `AUDIO_SESSION_CANCELLED` | Phiên bị hủy bởi người dùng hoặc timeout | Dọn dẹp buffer phía Robot |
