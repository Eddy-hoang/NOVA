# NOVA Robot Simulator (`tools/robot-simulator`)

Bộ giả lập Robot nhẹ viết bằng Python (không cài AI/ML packages), phục vụ phát triển Backend ở Phase 2 trước khi tích hợp ESP32-S3 thật ở Phase 4.

## Tính năng
- Giả lập định danh thiết bị, ghép nối (`POST /api/v1/robots/provision`), kết nối WebSocket kèm `deviceToken`, heartbeat định kỳ, tự kết nối lại (reconnect backoff).
- Quản lý cấu hình (`volume`, `brightness`) và 6 trạng thái Robot: `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `OFFLINE`, `ERROR`.
- Hỗ trợ 3 chế độ chạy:
  - `--offline-demo`: Chạy chuỗi trạng thái tất định (deterministic) cục bộ không cần mạng.
  - `--interactive`: Console tương tác để đổi trạng thái / âm lượng / độ sáng.
  - Kết nối thật tới Spring Boot Gateway (`--api-url`, `--ws-url`, `--pairing-code`).

## Chạy nhanh & Kiểm thử
```powershell
# Chạy unit tests
d:\AIOT\tools\.venv-sim\Scripts\pytest.exe d:\AIOT\tools\robot-simulator\tests

# Chạy offline demo
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\run-robot-simulator.ps1 -OfflineDemo
```
