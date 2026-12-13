# AIoT Smart Hub

Mosquitto và PostgreSQL dev đã có runtime healthy trong bằng chứng. Compose production-style lịch sử xác nhận TLS với CA tạm và Java account; topic ACL phân quyền Java service và device. Đăng ký IoT, dispatch idempotent, QoS, ACK SUCCESS → ACKNOWLEDGED, trạng thái và LWT đều có code và regression. Testcontainers của IoT gọi đường ingestion và ownership; simulator lịch sử chạy round-trip MQTT. Lịch sử telemetry lấy tối đa 20 điểm theo thiết bị sau access check; UI chỉ tải khi mở. [IotDeviceService](../../../apps/backend/src/main/java/com/nova/iot/IotDeviceService.java) · [ACL](../../../infrastructure/mosquitto/config/acl.conf) · [Evidence](evidence/results.md)

| Tính năng | Kết luận |
| --- | --- |
| Smart Light | Firmware ESP32-S3 có PWM và build ra ảnh. Simulator đã bật/tắt. Đèn vật lý chưa qua acceptance. |
| Nhiệt độ/độ ẩm | IoT simulator phát mẫu. Firmware env-sensor giữ sensorReady=false, chờ driver và board. |
| Telemetry, trạng thái, ACK, LWT, QoS | Host protocol + Java/Simulator. ACK thiết bị vật lý chưa ghi nhận. |
| Scenes, automation, cooldown | CRUD/manual run và anti-loop qua Java + Vitest. |
| Scheduled actions, threshold, state trigger chạy nền | Lưu cấu hình trigger có source, nền tự kích hoạt chưa xác minh/triển khai trọn. |
| Study/Sleep Mode | Scene có thể cấu hình; chưa có preset sản phẩm đã chạy trên nhiều thiết bị thật. |
| Reminders/Pomodoro/notifications | Web/Java có session và rules nghiệp vụ; Mobile có thao tác cục bộ. Lịch giao reminder và notification đa thiết bị còn mở. |

Web quản lý device và điều khiển qua Java. Mobile có màn IoT và đã nối realtime trên AVD. Robot voice/AI tool đã đi tới MQTT simulator trong Phase 3.1; chưa có câu nói từ micro ESP32 bật đèn vật lý. [Phase 7](../../00-project-status/phase-7-completion-report.md)
