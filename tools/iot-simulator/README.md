# NOVA IoT Simulator (`tools/iot-simulator`)

Bộ giả lập thiết bị IoT (Đèn học thông minh, Cảm biến nhiệt độ, Cảm biến độ ẩm) giao tiếp qua MQTT với Mosquitto theo đúng JSON Schemas trong `packages/protocol-specs/`.

## Tính năng
- Tuân thủ topic phân tách tenant: `nova/{tenantId}/devices/{deviceId}/{command,ack,state,telemetry,lwt}`.
- Kiểm tra `commandId` idempotency (chống thực thi lặp), kiểm tra hết hạn `ttlSeconds`, từ chối payload sai định dạng hoặc sai `deviceId`.
- Hỗ trợ `--drop-ack` để kiểm thử kịch bản backend xử lý timeout ACK và tự động gửi `LWT` khi ngắt kết nối đột ngột.

## Chạy nhanh & Kiểm thử
```powershell
# Chạy unit tests (bao gồm validate JSON Schema)
d:\AIOT\tools\.venv-sim\Scripts\pytest.exe d:\AIOT\tools\iot-simulator\tests

# Chạy offline demo (không cần Mosquitto)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\run-iot-simulator.ps1 -OfflineDemo
```
