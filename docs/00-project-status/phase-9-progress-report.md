# Phase 9 — checkpoint 2026-12-13

> Checkpoint 2026-12-13 — Phase 9, Git HEAD 63cec23. Backend 13/13 Testcontainers, Web 30/30 và build đạt. Edge headless đã tải GLB và render biểu cảm HAPPY với API giả lập. Flutter 3.50.3, Dart 3.14.3, analyze sạch, 23/23 test và APK debug đã build, chữ ký v2 hợp lệ. Đã qua onboarding, xác thực với Java backend, mở Dashboard và kết nối realtime trên AVD Android 35. AI Engine 28 passed, 3 skipped. ESP-IDF build 1.069.552 byte, 33 host tests đạt. Compose production đã build 4 image và qua HTTPS/WSS và MQTT/TLS cục bộ. Người dùng yêu cầu giữ nguyên firmware COM11.

## Kiểm chứng ngày 2026-12-12

Backend đã sửa luồng heartbeat. Khi trạng thái thay đổi, RobotService phát `ROBOT_EMOTION_CHANGED` theo tenant. ClientWebSocketHandler chuyển sự kiện sau commit để Web đọc được dữ liệu mới. Test `robotWebSocketAuthHeartbeatAndCommandAckFlow` mở hai kết nối, gửi LISTENING, nhận sự kiện ở client và đọc ngay REST. Maven đạt 13/13, không skip. Digital Twin ánh xạ CONNECTING, EXECUTING và OFFLINE theo `nova_emotion_from_robot_state`. Thu hồi manifest chỉ cập nhật registry.

- **P9-01.** [Smoke test WebGL](../../tools/benchmark/digital_twin_smoke.py) chạy trên Edge headless qua Playwright, với SwiftShader, API fixture và bundle Vite. Kiểm tra canvas, GLB tải thành công và trạng thái HAPPY. Chưa đo cơ khí hoặc đồng bộ với robot thật qua WSS.
- **P9-02.** ESP-IDF 5.4.4 build thành công với rollback và CA bundle. Ảnh 1.069.552 byte, SHA-256 `095ce8188e9cd77da3c1458447c072d856947b6ca8a66dcd3fa1470fab7869fe`, mỗi slot 4 MiB. Lệnh UART yêu cầu xác nhận, tải HTTPS, kiểm kích thước và đọc lại SHA-256 trước khi đổi slot. [Test C](../../firmware/robot/tests/c_unit_runner.c) kiểm tra ngưỡng 90 s cho ảnh pending. Trạng thái ROLLED_BACK trên Web chỉ phản ánh registry. Chưa chạy OTA vật lý. Giữ nguyên COM11 theo quyết định người dùng.
- **P9-03.** [Compose smoke](../../tools/benchmark/compose_tls_smoke.py) dùng project riêng, CA thử, mật khẩu ngẫu nhiên, AI mock và cổng loopback. Alembic, Flyway, đăng ký qua HTTPS, chặn đường dẫn nội bộ, HTTP 101 cho WSS và log Mosquitto xác nhận tài khoản backend MQTT/TLS đều đạt. Đã dọn container và volume thử. CI bổ sung Flutter, WebGL, Compose và kiểm tra test Java bị bỏ qua. Chưa có kết quả GitHub Actions.

### Android

Đã phục hồi tag Flutter 3.50.3 cho commit SDK hiện có, chuyển các import Material sang `material_ui`, cập nhật `record` lên 7.2.0 để đồng bộ interface, bổ sung resource Android và Gradle Wrapper. Kotlin incremental cache của mobile_scanner lỗi trên máy có Pub cache ở C: và dự án ở D:. Build thành công khi dùng `kotlin.incremental=false`, đổi lại các lần biên dịch Kotlin sau có thể chậm hơn. Còn cảnh báo Kotlin Gradle Plugin của mobile_scanner và thư mục emulator.backup trùng SDK.

`flutter build apk --debug --no-pub` tạo `apps/mobile/build/app/outputs/flutter-apk/app-debug.apk`, 189.182.930 byte, SHA-256 `0372695549cfcb1e03a68c844ea4c00333c5751684c153d4fc925e1f8ec19005`. Android apksigner xác minh chữ ký debug v2. Endpoint mặc định là `http://10.0.2.2:8080/api/v1` cho emulator. Release cần endpoint HTTPS và khóa ký riêng.

### Benchmark cục bộ

30 lần GET `/api/v1/ota/releases` có Bearer, danh sách rỗng, tuần tự, mỗi lần mở kết nối TLS mới đến Nginx trên 127.0.0.1. Độ trễ p50 là 41,5 ms, p95 là 145,0 ms. Docker stats sau lượt cuối ghi nhận backend 404,8 MiB, AI Engine 52,2 MiB và PostgreSQL 47,77 MiB. Đây là mẫu tại một thời điểm trong lúc máy còn build. Dùng địa chỉ IPv4 khớp port bind sau khi phép đo qua localhost ghi nhận p50 2.076,7 ms. Chưa xác định riêng chi phí DNS, TCP hoặc ứng dụng.

Lần lặp sau khi giới hạn thư mục chứng chỉ cho proxy và broker đạt p50 25,9 ms, p95 49,5 ms. Bộ nhớ sau lượt cuối lần lượt là 390 MiB, 51,67 MiB và 43,69 MiB. Số đo phụ thuộc tải máy. Hai lần chạy chưa đủ để kết luận thay đổi mount làm giảm độ trễ.

Sau thay đổi realtime, hai image Java và Web được build lại. Lần kiểm tra cuối đạt p50 25,4 ms và p95 49,2 ms. RAM backend 442,1 MiB, AI Engine 54,55 MiB, PostgreSQL 44,09 MiB.

### Kiểm tra ngày 2026-12-13

- Smoke test Compose nay ghép robot mô phỏng qua HTTPS, chạy heartbeat qua WSS, nhận sự kiện trạng thái đã commit trên client, gửi lệnh chỉnh âm lượng, kiểm tra ACK trong API sự kiện và xác nhận robot offline sau khi ngắt. Kết nối dùng CA thử và container dùng dữ liệu riêng. Lần chạy đạt có p50 62,7 ms và p95 116,3 ms cho danh sách OTA qua 30 kết nối TLS mới. Các bước này đã được nối vào job Compose của CI.
- Firmware mẫu `env-sensor` báo `sensorReady: false` trong khi chờ xác minh pin và driver đã hiệu chuẩn. Firmware không đưa nhiệt độ/độ ẩm mẫu vào luồng MQTT vận hành. Bộ host test firmware, simulator và benchmark đạt 33/33 sau thay đổi. Workflow ESP-IDF đã thêm hai IoT node vào build matrix.
- Phase 7 có lịch sử telemetry trên trang IoT. Java đọc tối đa 20 mẫu mới nhất của thiết bị sau khi kiểm tra tenant. Web chỉ truy vấn khi người dùng mở biểu đồ, hiển thị chỉ số số học và RSSI, rồi làm mới mỗi 15 giây khi mở. Testcontainers kiểm tra mẫu đã lưu và từ chối đọc chéo tenant. Vitest kiểm tra tải khi mở, thứ tự mẫu và đổi chỉ số. Chuỗi tự kích hoạt Sensor → Rule → Command → Audit còn mở.

- COM11 trả `state=IDLE wifi=1 provisioned=1 ws=0 lcd_drv=0 cam_drv=0` qua UART với DTR/RTS tắt. Trạng thái WS ở lần đo này là ngắt. Lần xác minh `ws=1` trước đó vẫn thuộc checkpoint 2026-12-11.
- Endpoint đã lưu trên COM11 khớp IP Wi-Fi máy phát triển. Backend thử Android chỉ bind loopback. Nghiệm thu ACK vật lý cần backend LAN và tài khoản của tenant đã ghép robot.
- APK debug cài được trên NovaSmoke, Android 35 x86_64. Đã mở onboarding, chuyển sang đăng nhập, xác thực tài khoản tạm trên Java backend và thấy `Hello, Smoke operator` cùng `Realtime: Connected` trên Dashboard. Dùng AVD headless, render phần mềm và backend Docker bind loopback với database thử. Lượt trước gặp cảnh báo ANR và hộp thoại của Android Messages trên AVD. Lượt cuối vượt qua sau khi xử lý các hộp thoại và dùng tọa độ từ cây giao diện. Chưa xác nhận độ ổn định dài hạn, quyền mic/camera, QR pairing hoặc thiết bị Android thật.
- Validator Phase 0 đạt 0 lỗi và kiểm tra đường dẫn Git không phát hiện tệp cấu hình bí mật, backup hoặc thư mục build trong danh sách dự kiến lưu.

### Tái hiện kiểm chứng

1. Tại `apps/web`, chạy `npm ci`, `npm run build`, `npm test -- --maxWorkers=1 --minWorkers=1`. Từ thư mục gốc, dùng Python có Playwright để chạy `python tools/benchmark/digital_twin_smoke.py google-chrome` hoặc truyền đường dẫn Edge.
2. Build các image theo job `compose-smoke` trong [CI](../../.github/workflows/ci.yml). Với Docker Compose hỗ trợ `!override`, OpenSSL và keytool trên PATH, chạy `python tools/benchmark/compose_tls_smoke.py`. Script sinh chứng chỉ và dữ liệu riêng, sau đó dọn project thử kể cả khi kiểm tra thất bại.
3. Trên máy phát triển, chạy `scripts/firmware-build.ps1 -Jobs 4`. Dùng `python tools/benchmark/check_firmware_image.py firmware/robot/build/nova_robot.bin manifest.json` với manifest của đúng bản build. SHA-256 xác minh tính toàn vẹn khi nguồn manifest đáng tin cậy.

### Điều kiện phát hành NOVA v1.0

| Hạng mục | Bằng chứng hiện có | Điều kiện còn mở |
| --- | --- | --- |
| P4-06, robot và ngoại vi | Boot, loopback và Wi-Fi + WS qua LAN từ lần nghiệm thu trước | ACK trên board, âm thanh đầu cuối, LCD/camera/PTT và soak theo ledger |
| P6, ứng dụng Android | APK debug có chữ ký hợp lệ, chạy onboarding, đăng nhập, Dashboard và realtime trên AVD Android 35 | Kiểm thử độ ổn định và luồng phụ thuộc ngoại vi Android |
| P8-03, Voice Phase B | Hợp đồng giao thức và kết quả Phase A trong báo cáo trước | Benchmark Phase A vật lý trước khi kích hoạt các hạng mục Phase B |
| P9-01, Digital Twin và vỏ | GLB render trên Edge, Testcontainers kiểm chứng sự kiện khi heartbeat đổi trạng thái | Đo vỏ và kiểm tra đồng bộ với robot thật |
| P9-02, OTA | Build, hash, cấu hình xác thực CA và host test quyết định rollback | Nghiệm thu OTA với firmware được phép ghi lên board |
| P9-03, vận hành | Compose tích hợp cục bộ, suite test và benchmark trong báo cáo | Kết quả GitHub Actions và nghiệm thu đầu cuối theo ledger |

NOVA v1.0 vẫn ở `IN_PROGRESS`. Căn cứ phát hành theo [Master Execution Plan](./master-execution-plan.md) và [Development Roadmap](../05-engineering/development-roadmap.md).

## Lịch sử ngày 2026-12-11

### Phần mềm

- HEAD khi bắt đầu là `63cec23`. Các asset Blender, Three.js, registry OTA V6 và CI đã có trong working tree. Hai bản GLB có cùng SHA-256. STL là bản ý tưởng chờ đo cơ khí.
- Digital Twin đọc `emotionState` từ API robot, nhận cập nhật qua cache robots được làm mới bởi WebSocket. Vitest qua 30/30 khi chạy một worker. Lần chạy song song đầu có bốn lỗi. jsdom chỉ kiểm tra trạng thái fallback.
- Java Maven package qua 13/13 Testcontainers sau khi sửa migration V6 dùng quyền mặc định của core migrator. API stage/withdraw manifest giới hạn kích thước theo phân vùng 4 MiB và kiểm tra URL. Hai hợp đồng OpenAPI qua validator. Phần firmware tải ảnh, kiểm hash và rollback tự động còn mở.
- AI Engine 28 passed, 3 skipped. Firmware và simulator 31 passed. CI và cấu hình Compose/TLS đang kiểm chứng. Benchmark giọng nói lịch sử nằm trong báo cáo Phase 3.1.

### Nghiệm thu trên bàn

- Đối chiếu đúng ESP32-S3 rev 0.2, flash 16 MiB, PSRAM 8 MiB và MAC trong hồ sơ. Backup Xiaozhi 16.777.216 byte có SHA-256 đúng bằng hash ở báo cáo Phase 4.
- Đã được phép flash, build ESP-IDF v5.4.4 thành công, firmware 987.696 byte. esptool xác minh dữ liệu sau khi ghi và reset.
- UART sau boot: provisioned=1, wifi=0, ws=0, lcd_drv=0, cam_drv=0. Loopback 2 giây thu 32.000 mẫu, 31.956 khác 0, clipped=0, RMS=0,02073, playback ESP_OK. Nghiệm thu nghe bằng tai, LAN/pair/WSS, ngoại vi và soak còn thiếu.
- Android SDK có platform-tools; Flutter build/test chưa được xác minh.

Sau khi bật lại Wi-Fi, ba lần diag liên tiếp trả IDLE, wifi=1, provisioned=1, ws=0. Robot lưu backend 192.168.1.102:8080, IP Wi-Fi máy phát triển là 192.168.1.16 và lúc đo chưa có listener 8080. Cần cập nhật endpoint qua UART cục bộ. Validator Phase 0 đạt 59 đường dẫn, 15 ADR, 380 liên kết, 23 khối Mermaid, 0 lỗi. Web build thành công với JS chính 499,43 kB và chunk Digital Twin tải riêng 653,43 kB.

Checkpoint sau khi cấu hình lại qua UART và reset: diag xác nhận wifi=1, ws=1, backend=http://192.168.1.16:8080/api/v1. Đây là WS trên LAN. TLS/WSS, command ACK và soak vẫn cần nghiệm thu.
