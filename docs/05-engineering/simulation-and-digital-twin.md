# Simulation & Digital Twin Architecture — NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline (Triển khai Simulator ở Phase 2; Digital Twin 3D ở Phase 9)

---

## 1. Chiến lược Simulator-First (Phase 2)
Để đội ngũ phát triển có thể kiểm thử toàn bộ luồng nghiệp vụ Java, Python AI và Web/Mobile ngay khi chưa hoàn thành mạch phần cứng ESP32-S3, dự án xây dựng hai bộ giả lập trong `tools/`:

### 1.1. Robot Simulator (`tools/robot-simulator/`)
- **Vai trò:** Đóng vai một robot ESP32-S3 hoàn chỉnh trên máy tính.
- **Giao thức:**
  - Gọi `POST /api/v1/robots/provision` với `pairingCode` để nhận `deviceToken`.
  - Kết nối WebSocket `wss://.../ws` gửi binary audio frames (đọc từ file `.wav` mẫu hoặc micro laptop) theo đúng [Audio Protocol Spec](../03-contracts/websocket-mqtt-protocol.md).
  - Nhận audio TTS phản hồi từ server và lưu ra file/phát loa, đồng thời in trạng thái cảm xúc (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`) ra terminal.

### 1.2. IoT Simulator (`tools/iot-simulator/`)
- **Vai trò:** Giả lập các node IoT rời (Đèn học thông minh, Quạt, Cảm biến nhiệt độ/độ ẩm).
- **Giao thức:**
  - Kết nối tới Mosquitto Broker (`mqtts://` hoặc `mqtt://` nội bộ).
  - Subscribe `nova/{tenantId}/devices/{deviceId}/command`.
  - Khi nhận `TURN_ON` / `TURN_OFF` / `SET_BRIGHTNESS`, xác nhận `commandId` (chống xử lý lặp), cập nhật state nội bộ và publish bản tin phản hồi tới `.../ack` và `.../state` (retained).
  - Phát bản tin giả lập tới `.../telemetry` mỗi `10s` (nhiệt độ phòng, độ sáng lux, RSSI giả lập) và hỗ trợ mô phỏng mất kết nối (trigger LWT) hoặc timeout ACK để test khả năng chịu lỗi của Java Backend.

---

## 2. Kiến trúc Digital Twin 3D (Phase 9)

```mermaid
flowchart LR
    Robot["Robot Vật lý / Simulator"] -->|"Trạng thái & Cảm xúc"| Java["Spring Boot Backend"]
    Java -->|"WSS Event: ROBOT_EMOTION_CHANGED<br/>DEVICE_STATE_UPDATED"| Web["React + Vite Web App"]
    Web -->|"State Store"| Three["Three.js / WebGL Canvas"]
    Assets["Blender -> glTF/GLB Model"] --> Three
```

### 2.1. Đồng bộ Trạng thái Robot (Robot State Synchronization)
- Mọi thay đổi trạng thái từ Robot thật/Simulator (`LISTENING`, `THINKING`, `SPEAKING`, `POMODORO_FOCUS`, trạng thái đèn học bật/tắt) đi qua Java Backend và phát qua sự kiện WebSocket `ROBOT_EMOTION_CHANGED` / `DEVICE_STATE_UPDATED`.
- React Web App nạp mô hình 3D `.glb` bằng **Three.js / WebGL**, kích hoạt animation clip hoặc đổi màu phát sáng (emissive material) trên mô hình 3D theo thời gian thực.

---

## 3. Quy trình Thiết kế Vỏ Robot & Asset 3D (Blender → glTF/GLB → In 3D)
1. **Blender Fundamentals & Enclosure Design:**
   - Thiết kế vỏ robot dạng module gồm khung chứa màn hình LCD mặt trước, lỗ thoát âm loa, lỗ micro giảm nhiễu, cổng USB-C phía sau và khớp ngàm/ốc vít tháo lắp dễ dàng khi sửa mạch.
   - Phân tách hai bản xuất từ cùng file nguồn `.blend`:
     - **Bản In 3D (`.STL` / `.3MF`):** Đảm bảo độ dày thành tối thiểu 2.0–2.5mm, dung sai lắp ghép (clearance) 0.2–0.3mm cho máy in FDM (nhựa PLA/PETG), tối ưu hướng đặt trên bàn in giảm support.
     - **Bản Web Digital Twin (`.GLB`):** Giảm số đa giác (retopology/decimate hợp lý), gộp vật liệu chuẩn PBR, xuất chuẩn `glTF 2.0 Binary (.glb)` kèm animation clip tối giản để trình duyệt tải nhanh (< 5 MB).
