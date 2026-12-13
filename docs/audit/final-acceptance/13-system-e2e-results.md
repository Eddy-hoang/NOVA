# Kết quả tích hợp hệ thống A–G

| Kịch bản và bước | Expected | Actual | Bằng chứng | Kết luận và phần còn lại |
| --- | --- | --- | --- | --- |
| A. Micro → STT | Thu câu người thật, transcript chính xác | Loopback COM11 thu mẫu; WAV Phase 3.1 vào STT local trong test riêng | [Firmware](05-firmware-hardware-acceptance.md), [AI](04-ai-engine-acceptance.md) | BLOCKED cho chuỗi board |
| A. STT → LLM → TTS | Suy luận và giọng phản hồi | Hybrid lịch sử qua máy phát triển, mock regression chạy lại | [AI](04-ai-engine-acceptance.md) | PASS hybrid lịch sử, chưa đo lại quota hoặc chất lượng |
| A. TTS → loa board | Nghe được kết quả hội thoại | Loa đường loopback chạy; chưa có lượt xác nhận người nghe cho voice AI | [Firmware](05-firmware-hardware-acceptance.md) | BLOCKED |
| B. Pairing, WS và trạng thái | Device token, ONLINE, heartbeat đổi trạng thái | LAN cũ có ws=1; Compose simulator xác nhận WSS và event sau commit, offline sau close | [Twin](10-digital-twin-acceptance.md), [Evidence](evidence/results.md) | PASS simulator; COM11 audit ws=0 |
| B. Web, Mobile, Twin | Cùng trạng thái của một phiên thật | WebGL fixture, AVD WebSocket lịch sử và backend WSS sim là các phép riêng | [Web](06-web-acceptance.md), [Mobile](07-mobile-acceptance.md) | BLOCKED cho phép thử đồng thời với board |
| C. Voice → tool → quyền Java | Đề xuất được duyệt hoặc từ chối | Phase 3.1 dùng hybrid, Java/Python có regression guard | [AI](04-ai-engine-acceptance.md) | PASS phạm vi lịch sử và test |
| C. MQTT → ACK → phản hồi | Thiết bị bật, ACK và UI phản ánh | IoT sim, Java ACK test; chưa có tải vật lý và trigger nền | [IoT](08-iot-acceptance.md) | PASS simulator, BLOCKED endpoint vật lý |
| D. Tài liệu → chunk/vector → retrieve/citations | Đưa tài liệu, lưu và truy xuất đúng tenant | Java và Python mock chạy trong container riêng; text và citations đạt, tenant khác bị 403. Vector in-memory, không phải pgvector ở lượt này | [Learning](09-learning-acceptance.md) | PASS live cho text/mock; PDF/pgvector còn mở |
| D. Quiz → kết quả → Analytics | Sinh quiz, lưu bài và hiển thị thay đổi | Tạo quiz qua Java/Python trả HTTP 400 vì lệch difficulty. Tạo flashcard deck và đọc analytics đạt | [Learning](09-learning-acceptance.md) | FAIL live Quiz; chưa xác minh bước nộp bài. Mobile còn thiếu |
| E. Camera → Vision/OCR | Ảnh từ OV3660 đi qua backend | Camera guard tắt; fixture/mock ảnh Web chạy | [Firmware](05-firmware-hardware-acceptance.md), [AI](04-ai-engine-acceptance.md) | BLOCKED camera và OCR provider thật |
| F. Manifest → verify → boot/rollback | Ảnh đúng và boot slot xác nhận; ảnh lỗi quay lại | Registry, hash, build và policy host; chưa OTA trên board | [Firmware](05-firmware-hardware-acceptance.md) | BLOCKED thao tác vật lý |
| G. Mất Wi-Fi/backend/AI/MQTT, token hết hạn | Quay lại online, lỗi rõ và không báo thành công giả | Runtime sim disconnect/offline, refresh test, ACK timeout và fallback case từ kiểm thử. Không tắt service thật trong audit | [Backend](03-backend-acceptance.md), [Mobile](07-mobile-acceptance.md), [Evidence](evidence/results.md) | PASS hồi quy từng ca, BLOCKED soak và fault matrix production |

Các dòng PASS giới hạn theo cột Actual. Cấp của từng scenario tổng chỉ lên PASS khi toàn bộ mắt xích trong mục tiêu có cùng một lượt test cùng dữ liệu tương quan.
