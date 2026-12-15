# 09. Thực hành chạy Local và Tìm lỗi trên Windows (NOVA AIoT)

[Bản đồ dự án](../README.md) · [Bài 07 — Điều khiển đèn](07-lenh-bat-den.md) · [Bài 08 — AI và dữ liệu](08-ai-va-du-lieu.md) · [Hướng dẫn người dùng](../audit/final-acceptance/16-current-user-guide.md)

---

## 1. Chạy nhanh kiểm thử độc lập (không cần Docker, khóa AI hay ESP32)

Bạn có thể xác minh từng lớp ngay trên Windows PowerShell:

```powershell
# 1. Web Frontend (TypeScript + Vitest)
Set-Location d:\AIOT\apps\web
.\node_modules\.bin\tsc.cmd --noEmit
.\node_modules\.bin\vitest.cmd run --maxWorkers=1 --minWorkers=1

# 2. Python AI Engine (Mock + Contract + Unit tests)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\ai-engine-test.ps1

# 3. Java Backend (Compile & kiểm tra JDK 21)
. d:\AIOT\scripts\resolve-jdk21.ps1
Set-Location d:\AIOT\apps\backend
.\mvnw.cmd test-compile
```

> **Lưu ý về bài test bị `SKIPPED`:** Trong `ai-engine-test.ps1`, 3 bài test trong `tests/real_providers/test_real_providers.py` mặc định sẽ hiển thị `SKIPPED` để không tốn quota/chi phí khi chưa bật cờ opt-in cho provider thật.

---

## 2. Thứ tự khởi chạy toàn bộ hệ thống trên máy local

Mở các cửa sổ PowerShell riêng tại `d:\AIOT`:

1. **Hạ tầng (PostgreSQL + pgvector `:5433` và Mosquitto MQTT `:1883`):**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\infra-up.ps1
   ```
2. **Java Core Backend (`http://localhost:8080`):**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\backend-run.ps1
   ```
3. **Python AI Engine (`http://127.0.0.1:8000`):**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\ai-engine-run.ps1
   ```
4. **NOVA Studio Web (`http://localhost:5173`):**
   ```powershell
   npm.cmd --prefix apps/web run dev
   ```
5. **(Tùy chọn) Cầu nối IoT ESP32-WROOM-32 thật (Đèn `GPIO 27` / Quạt `GPIO 26`):**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\run-esp-http-bridge.ps1
   ```
6. **(Tùy chọn) Simulator khi chưa cắm mạch thật:**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\run-iot-simulator.ps1
   powershell -ExecutionPolicy Bypass -File .\scripts\run-robot-simulator.ps1 -Interactive -PairingCode <CODE>
   ```

---

## 3. Build và Nạp Firmware ESP32-S3 (`COM11`)

```powershell
# Build firmware bằng ESP-IDF v5.4.4
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\firmware-build.ps1

# Nạp binary lên mạch (thay COM11 nếu máy nhận cổng khác)
D:\Espressif\tools\python\v5.4.4\venv\Scripts\python.exe D:\esp\v5.4.4\esp-idf\components\esptool_py\esptool\esptool.py -p COM11 write_flash 0x10000 D:\AIOT\firmware\robot\build\nova_robot.bin
```

---

## 4. Các lỗi thường gặp và cách xử lý nhanh

| Hiện tượng | Nguyên nhân thường gặp | Cách xử lý |
| :--- | :--- | :--- |
| Web báo **`Not Found` (404)** ở nút mới (VD: `Notify Robot`, `Sync Robot LED`) | Tiến trình Java Backend đang chạy bản cũ trước khi thêm endpoint | Nhấn `Ctrl + C` ở terminal Backend rồi chạy lại `.\scripts\backend-run.ps1`. |
| AI Engine trả **`502 Bad Gateway`** ở `/internal/v1/orchestrator/turn` | Thiếu hoặc hết quota `GEMINI_API_KEY` trong `.env` | Kiểm tra biến môi trường trong `.env` hoặc chuyển `AI_PROVIDER_MODE=mock` khi test offline. |
| Lệnh bật/tắt đèn dừng ở **`PENDING_ACK`** | Thiết bị IoT hoặc `esp_http_bridge.py` / `iot-simulator` đang tắt | Kiểm tra Mosquitto `:1883` và đảm bảo cầu nối ESP32 hoặc simulator đang chạy. |
| Robot ESP32-S3 hiện **`wifi=1 ws=0`** | Sai IP LAN của máy chủ Backend hoặc Windows Firewall chặn cổng `8080` | Kiểm tra IP bằng `ipconfig`, mở Inbound rule cổng `8080` trên Windows Firewall, và chạy lại `.\.venv-tools\Scripts\python.exe scripts\robot-wifi.py http://<LAN_IP>:8080/api/v1`. |
| Nhắc nhở/Pomodoro bấm nút mà Robot không phản ứng | Firmware trên ESP32-S3 chưa nạp bản build mới nhất hoặc Robot đang `OFFLINE` | Xác nhận Robot `ONLINE` tại `/app/robots` và nạp lại `firmware/robot/build/nova_robot.bin`. |
