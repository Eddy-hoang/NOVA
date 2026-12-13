# Hướng dẫn sử dụng NOVA hiện tại

## Khởi động trên máy phát triển Windows

Điều kiện là Docker Desktop, JDK 21, Node/npm, venv AI Engine và một tệp .env local đã cấu hình. [.env.example](../../../.env.example) mô tả cấu hình, không chứa credentials dùng được. Giữ AI ở mock nếu chỉ demo miễn phí. Kiểm mode thực tế vì script nạp .env trên máy. Không chia sẻ tệp cài đặt đó.

Tại `D:\AIOT`, dùng các cửa sổ PowerShell riêng. Chạy hạ tầng trước, rồi AI Engine, backend và Web.

```powershell
.\scripts\infra-up.ps1
.\scripts\ai-engine-run.ps1
.\scripts\backend-run.ps1
```

```powershell
Set-Location D:\AIOT\apps\web
npm.cmd ci
npm.cmd run dev
```

Mở [NOVA Studio trên máy](http://localhost:5173/). Đây là URL sau khi Vite sẵn sàng. Backend local mặc định cổng 8080, AI Engine nội bộ cổng 8000. Tại Landing chọn đăng ký workspace, tạo tài khoản test rồi đăng nhập. Dùng riêng tài khoản dev khi trình diễn. Nếu site báo offline, kiểm health ở bộ liên kết local bên dưới, sau đó kiểm terminal đã khởi động. [Backend health](http://localhost:8080/api/v1/health) · [AI health cục bộ](http://127.0.0.1:8000/internal/v1/health)

## Android

Dùng tệp `apps/mobile/build/app/outputs/flutter-apk/app-debug.apk` hiện có trên máy. Bản này phục vụ thử nghiệm và đã được ký debug. Android Emulator dùng `10.0.2.2` để tới host. Kết nối điện thoại vật lý yêu cầu build với endpoint LAN hoặc HTTPS phù hợp, không dùng địa chỉ emulator mặc định. Xem [hướng dẫn Mobile](../../../apps/mobile/README.md). Trên máy ảo, có thể cài bằng lệnh tương đương sau khi ADB đã thấy đúng thiết bị.

```powershell
adb install apps/mobile/build/app/outputs/flutter-apk/app-debug.apk
```

Mở NOVA AIoT, bỏ qua hoặc hoàn thành onboarding, dùng tài khoản test của môi trường. Dashboard hiển thị Realtime khi WS nối. Điện thoại bằng file debug không phải bản phân phối production.

## Demo an toàn và thiết bị

- Từ Web mở Robots, tạo pairing code, chạy simulator với pairing code từ đúng workspace. Lệnh repo có sẵn `.\scripts\run-robot-simulator.ps1 -Interactive -PairingCode <mã-tạm>`. Mã dùng một lần và không đưa lên màn hình công khai. Robot thật đã ghép trước cần đúng tenant và backend LAN đang lắng nghe. Không dùng lệnh flash, OTA, erase hoặc đổi firmware trong demo.
- Có thể chạy `.\scripts\run-robot-simulator.ps1 -OfflineDemo` và `.\scripts\run-iot-simulator.ps1 -OfflineDemo` ngay cả khi backend chưa chạy. Số đo và ACK của mode này chỉ xuất hiện trong simulator.
- Để dùng IoT Web, đăng ký device ở workspace thử. Chỉ gửi Turn On với thiết bị giả lập đã được cấu hình đúng tenant, device ID và Mosquitto ACL theo [MQTT config](../../../infrastructure/mosquitto/config/). Chờ ACK trên UI trước khi tuyên bố đèn đã bật.
- Trong Chat, thử nhập “Bật đèn học giúp tôi”, “Bắt đầu Pomodoro 25 phút” hoặc hỏi lại “Đèn nào đang ở bàn học?”. Với thiết bị test, có thể thử nhấn Push-to-Talk ở localhost hoặc HTTPS khi mic được cấp phép. Chế độ mock có hành vi định trước, một câu cụ thể có thể cần điều chỉnh fixture. Chỉ dùng Gemini/Whisper/Piper khi môi trường đã được cấu hình và chủ dự án cho phép quota.
- Trong Knowledge, nhập đoạn kiến thức ngắn rồi đặt câu hỏi có từ khóa chung, xem nguồn trích dẫn. Trong Learning tạo quiz và xem điểm; trong Study bấm bắt đầu/dừng giờ. Nội dung AI mock minh họa luồng. Mobile hiện có timer cục bộ, chưa có Knowledge/Quiz/Flashcards.
- Tính năng ảnh Web thực hiện từ file kiểm thử trong Knowledge/Vision. Khi provider là mock, đây là demo giao diện và validation. Để trình bày camera OV3660, dùng phần sơ đồ hoặc mô tả, chưa chụp từ robot đang nối.
- Digital Twin tải GLB trên browser có WebGL và dùng trạng thái API/WS. Có thể chọn biểu cảm demo. Đăng nhập đúng tenant để xem trạng thái simulator. OTA Registry có thể xem trạng thái manifest; giữ các thao tác update vật lý ngoài demo.

Nếu dùng script Voice từ PC thay vì Web, repo hỗ trợ `.\scripts\run-voice-demo.ps1 -Utterance "Bật đèn học giúp tôi"` hoặc `-WavPath`. Script dùng backend local; cần xác nhận provider và tenant trước khi chạy. [Kịch bản demo](17-demo-scenarios.md)
