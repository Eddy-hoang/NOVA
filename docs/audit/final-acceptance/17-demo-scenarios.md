# Kịch bản trình diễn NOVA

## Demo 1 — 5 phút

Chuẩn bị browser, Vite local, workspace test đã đăng ký và tab **Digital Twin**. Có thể chuẩn bị fixture browser nếu backend offline.

1. Đăng nhập và mở Dashboard. Dự kiến thấy số thiết bị/hội thoại và chỉ báo kết nối theo môi trường.
2. Mở Study và bắt đầu/dừng Pomodoro. Có thể nói “Bắt đầu Pomodoro 25 phút” như lời minh họa. Dùng nút Start để đảm bảo quan sát được bộ đếm.
3. Mở Digital Twin, xoay mô hình và chọn biểu cảm. Dự kiến thấy GLB/WebGL và đổi mặt. Nếu WebGL không khởi tạo, dùng ảnh browser đã xác minh hoặc tab fallback.
4. Nếu API không sẵn sàng, dùng `run-robot-simulator.ps1 -OfflineDemo` và nói rõ đây là mô phỏng. [Web](06-web-acceptance.md) · [Digital Twin](10-digital-twin-acceptance.md)

## Demo 2 — 15 phút

Chuẩn bị stack như [hướng dẫn](16-current-user-guide.md), APK debug đã mở trên AVD, CA/gateway nếu dùng Compose, một robot simulator, một IoT simulator nhận đúng topic và tài khoản dev.

1. Đăng nhập Web và AVD. Dự kiến Dashboard hiện tên tài khoản test; WS tự nối khi backend hoạt động.
2. Ghép robot simulator và xem ONLINE trong Robots. Tăng âm lượng và chờ ACK. Mở Digital Twin và phát một heartbeat biểu cảm trong test. Nếu simulator realtime trục trặc, trình diễn chọn biểu cảm và đưa evidence Compose WSS.
3. Bật IoT simulator qua Web rồi kiểm ACK. Nói/nhập “Bật đèn học giúp tôi” ở Chat. Dự kiến kiểm được result và ACK ở đúng workspace. Nếu chưa cấu hình ACL, chạy offline demo và tránh gửi thiết bị thật.
4. Dán đoạn text ngắn vào Knowledge, hỏi “Tài liệu nói gì về học theo phiên?” và xem citations. Sinh quiz mẫu nếu còn thời gian. Dùng mock để ổn định chi phí, công bố mode.
5. App Android Dashboard đã có evidence AVD. Robot thật có thể minh họa bằng kết quả diag và loopback lịch sử. ACK/giọng nói end-to-end trên board chưa là bước live của demo này. [Scenarios](13-system-e2e-results.md)

## Demo 3 — toàn sản phẩm

Chuẩn bị corpus đã được phép, với bộ ảnh kiểm thử, simulator, schema test, browser/AVD và người hỗ trợ phần cứng. Dùng các lượt thuộc Demo 2 trước. Mỗi phần bổ sung được trình bày theo trạng thái.

| Bước | Kỳ vọng demo | Bằng chứng và dự phòng |
| --- | --- | --- |
| AI Companion | “NOVA ơi, bật đèn học và đặt Pomodoro 25 phút” | Demo Phase A bằng WAV/PC và tool có allowlist. Wake word, robot PTT/mic thật và loa nghe thật đầu cuối trình bày dưới dạng phần chưa sẵn sàng. |
| Connected Robot | Web, Mobile và Twin đồng bộ cùng board | Simulator WSS có evidence, AVD và Edge ở phép riêng. Dùng simulator nếu COM11 đang offline WS. |
| Smart Home | Sensor vượt ngưỡng, chạy scene và nhận ACK | Demo scene thủ công với simulator. Trigger sensor tự động và tải vật lý chưa đủ evidence. |
| Learning | Tài liệu, citations, quiz, flashcard, analytics | Demo text và fixtures/mock; PDF thật, semantic benchmark và Mobile Learning đồng bộ chưa chứng minh. |
| Vision | Ảnh → mô tả/OCR | Dùng ảnh giả hợp lệ và nhãn mock. Camera OV3660 thật chưa nghiệm thu. |
| OTA | Chọn ảnh, xác minh, boot/rollback | Demo registry, hash và kiểm tra slot trên host. OTA và rollback vật lý để sau khi có phép. |
| Recovery | Lỗi network/AI/MQTT, phục hồi | Xem bằng chứng test đã ghi và sơ đồ. Gián đoạn dịch vụ thật ngoài phạm vi demo. |

Câu lệnh mẫu là nội dung demo, không thay thế số đo intent, WER hoặc log xác nhận ngoài tập kiểm thử.
