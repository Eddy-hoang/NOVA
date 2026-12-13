# Java Backend

Kiểm kê Java tại snapshot audit tìm thấy **16 package cấp một, 72 mapping REST có prefix tĩnh, 30 bảng nghiệp vụ core, 6 migration Flyway**. Không tính Actuator, WS và Spring error mapping là REST nghiệp vụ. DB dev trả **31 bảng core** khi đếm cả metadata và không có dòng bảng ai trong truy vấn của audit. Schema ai có migration riêng và bằng chứng Compose trước đây. [Chi tiết từng endpoint/kho dữ liệu](evidence/backend-inventory.md)

| Module | Đã xác minh | Giới hạn |
| --- | --- | --- |
| Auth/JWT/refresh, user/profile | Register/login/refresh/logout, profile, role và tenant test Java/Mobile | User admin lifecycle và remote production chưa thấy nghiệm thu |
| Robot/token/pairing | Auth theo token và pairing; status/commands ACK integration | Entity có revokedAt và logic lọc token đã bị thu hồi. Kiểm kê không thấy API công khai rotate/revoke cho chủ tenant, cần bổ sung luồng vận hành |
| Conversation/AI/tool gateway | Java lưu turn, gọi Python, kiểm schema/allowlist, audit và quyền trước MQTT | AI cloud và người nói thật được đánh giá tách |
| MQTT & IoT | Idempotency key, PENDING_ACK/ACKNOWLEDGED, lỗi tenant, telemetry DB/LWT | Sensor/thiết bị thật và backpressure chưa nghiệm thu |
| WebSocket | Tenant client và device handler, heartbeat sau DB commit và simulator Compose WSS | TTL/re-auth và rollout WSS trên ESP32 cần kiểm |
| Rooms/Scenes/Automation | CRUD/run thủ công, cooldown, anti-loop, audit | Kích hoạt theo schedule/telemetry/state chưa chạy nền đầy đủ |
| Reminders/Scheduling/Pomodoro | CRUD reminders và trạng thái timer | Delivery nhắc đúng hạn/notification đa thiết bị chưa đủ evidence |
| Documents/Learning/Memory/Vision | Kiểm tenant, consent, analytics/quiz/flashcard, API/module test | Testcontainers giả lập HTTP Python ở Phase 8; live test và phạm vi mock xem Evidence |
| OTA/audit | Create/list/rollback metadata, xác thực tenant, giới hạn manifest | Registry tách khỏi việc nạp image và rollback vật lý |

**Java Testcontainers 13 pass, 0 fail, 0 skip**, 8 test suite trong đợt audit. Bảng [backend inventory](evidence/backend-inventory.md) nêu từng route và đánh dấu client/test tĩnh. Ví dụ `POST /api/v1/robots/voice-turn` dành cho board nên không có Web/Mobile caller trực tiếp. Các API cấu hình hoặc quản trị có thể gọi qua UI bằng đường dẫn ghép chuỗi. Dấu thiếu trong bảng là ứng viên cần kiểm nếu muốn khẳng định chưa dùng hoặc chưa có test, không dùng nó để suy ra độ phủ. Test theo nhánh auth, role, ownership và happy path được trình bày ở từng suite, không chứng minh mọi mapping đều có test. [Java tests](../../../apps/backend/src/test/java/com/nova) · [Kết quả audit](evidence/results.md)
