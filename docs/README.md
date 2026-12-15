# Bắt đầu với NOVA AIoT

[Trang dự án](../README.md) · [Chạy thử trên máy](06-guides-vi/09-thuc-hanh-local.md) · [Hướng dẫn sử dụng](audit/final-acceptance/16-current-user-guide.md)

NOVA kết nối trí tuệ nhân tạo (AI) với thiết bị qua mạng (Internet of Things, IoT). Hãy hình dung một sinh viên ngồi vào bàn và nói **“Bật đèn bàn rồi bắt đầu học 25 phút”**. Để hiểu dự án, hãy tách câu này thành ba việc.

| Việc | Ai chịu trách nhiệm? | Dựa vào đâu để biết kết quả? |
| --- | --- | --- |
| Nghe và hiểu câu nói | Robot thu âm, Python nhận dạng lời nói và đề xuất hành động | So văn bản nhận được với lời nói, kiểm tra đối tượng và thời lượng |
| Bật đèn | Java kiểm tra quyền, gửi lệnh qua máy chủ chuyển tin MQTT | Theo dõi mã lệnh và phản hồi của thiết bị |
| Mở phiên học tập trung (Pomodoro) | Java quản lý phiên và thời gian học | Đọc lại phiên học của người dùng |

Đây là tình huống để học thiết kế. Hai việc cuối có thể có kết quả khác nhau. Nếu phiên học đã tạo mà đèn mất mạng, hãy báo riêng từng kết quả. Gửi lại cả câu có thể tạo thêm thao tác ngoài ý muốn.

## Lộ trình đọc lần đầu

1. **Nắm sản phẩm** bằng [kịch bản demo](audit/final-acceptance/17-demo-scenarios.md). Chọn một thao tác bạn muốn giải thích được.
2. **Theo một yêu cầu từ đầu đến cuối** trong [bài 07](06-guides-vi/07-lenh-bat-den.md). Bắt đầu bằng nút bấm để tạm bỏ qua xử lý ngôn ngữ.
3. **Thêm AI** trong [bài 08](06-guides-vi/08-ai-va-du-lieu.md). Tìm điểm mà câu nói và nút bấm cùng đi qua. Sau đó xem truy vấn tài liệu khác lệnh đổi trạng thái như thế nào.
4. **Tự kiểm chứng** bằng [bài 09](06-guides-vi/09-thuc-hanh-local.md). Chạy test Web, đọc một assertion (điều kiện kiểm tra) rồi chọn thêm dịch vụ nếu cần.

## Bản đồ hệ thống

Sơ đồ rút gọn theo thiết kế Option B. API và schema ở đây thuộc **Phase 0 · Design-Only / Planned**. Mũi tên cho biết đường trao đổi chính, bỏ qua bước đăng nhập và xử lý lỗi.

```mermaid
flowchart LR
    UI["Web / Mobile"] <-->|"HTTP và WebSocket"| J["Java · quyết định nghiệp vụ"]
    Robot["Robot để bàn"] <-->|"WebSocket"| J
    J <-->|"HTTP nội bộ"| P["Python · xử lý AI"]
    J --> Core[("PostgreSQL · core")]
    P --> AI[("PostgreSQL · ai")]
    J <-->|"Lệnh và phản hồi"| B["Mosquitto"]
    B <-->|"MQTT"| D["Đèn / cảm biến"]
```

**Vì sao chia như vậy?** Java là *modular monolith*, một ứng dụng gồm nhiều mô-đun nghiệp vụ. Đèn, phiên học và hội thoại dùng chung cách xác định người dùng. Python có thể thay mô hình mà vẫn giữ nguyên nơi quyết định quyền. Đổi lại, cuộc gọi giữa hai tiến trình có thể mất kết nối. Khi AI gặp lỗi, hãy thử nút điều khiển trực tiếp để kiểm tra riêng đường Java → thiết bị.

### Mở file nào trước?

| Mục tiêu | Điểm vào trong repo | Câu hỏi khi đọc |
| --- | --- | --- |
| Hiểu giao diện Web | [App.tsx](../apps/web/src/App.tsx) → [IotPage](../apps/web/src/pages/IotPage.tsx) → [API client](../apps/web/src/lib/api.ts) | Nút nào gửi yêu cầu, dữ liệu nào chỉ để hiển thị? |
| Học Java Backend | [Các module Java](../apps/backend/src/main/java/com/nova/) → [IoT](../apps/backend/src/main/java/com/nova/iot/) → [migration](../apps/backend/src/main/resources/db/migration/) | Ai kiểm tra quyền, ai ghi dữ liệu? |
| Hiểu AI | [API nội bộ](../apps/ai-engine/app/api/v1/) → [điều phối](../apps/ai-engine/app/orchestrator/agent.py) → [providers](../apps/ai-engine/app/providers/) | Kết quả nào chỉ là đề xuất? |
| Đọc ứng dụng di động | [main.dart](../apps/mobile/lib/main.dart) → [ứng dụng](../apps/mobile/lib/app.dart) → [tính năng](../apps/mobile/lib/features/) | Thao tác tương ứng trên Web là gì? |
| Theo tín hiệu từ phần cứng | [Robot](../firmware/robot/main/app_main.c) và [node đèn](../firmware/iot-nodes/smart-light/main/app_main.c) | Thiết bị nào thu giọng nói, thiết bị nào nhận lệnh? |
| Hiểu môi trường chạy | [Compose dev](../infrastructure/docker-compose.yml) và [script khởi động](../scripts/infra-up.ps1) | Dịch vụ nào do Docker chạy, dịch vụ nào mở riêng? |
| Xem mô hình 3D | [Tài sản 3D](../hardware/3d-models/README.md) và [test Digital Twin](../apps/web/src/__tests__/phase9-digital-twin.test.tsx) | Hình ảnh mô phỏng lấy trạng thái từ đâu? |

### Học nền tảng khi gặp thuật ngữ mới

- **Backend** · [01 — JVM, OOP, Spring và tiêm phụ thuộc](06-guides-vi/01-java-jvm-va-spring-boot.md) → [02 — HTTP, bảo mật, JPA và giao dịch](06-guides-vi/02-spring-mvc-security-jpa-concurrency.md).
- **AI và thiết bị** · [03 — Python, mô hình ngôn ngữ và tìm kiếm](06-guides-vi/03-python-fastapi-va-ai-foundations.md) → [04 — âm thanh số](06-guides-vi/04-digital-audio-va-voice-ai.md) → [05 — ESP32 và giao thức](06-guides-vi/05-embedded-esp32-va-iot-protocols.md).
- **Ứng dụng và hạ tầng** · [06 — React, Flutter, PostgreSQL, Docker và 3D](06-guides-vi/06-frontend-mobile-infra-va-3d.md). Khi cần đo hiệu năng, đọc [phương pháp nghiên cứu](07-research/academic-research-guide.md).

## Khi hai tài liệu nói khác nhau

| Câu hỏi | Nguồn nên đọc |
| --- | --- |
| Sản phẩm cần làm gì? | [PRD — yêu cầu sản phẩm](01-product/PRD.md), [SRS — đặc tả phần mềm](01-product/SRS.md) |
| Vì sao chọn kiến trúc này? | [HLD — thiết kế tổng thể](02-architecture/HLD.md), [ADR — nhật ký quyết định kiến trúc](04-adr/) |
| Hai thành phần dự kiến trao đổi gì? | [Hợp đồng thiết kế](03-contracts/) và [đặc tả máy đọc được](../packages/), **Design-Only / Planned** |
| Bản đang mở xử lý ra sao? | Đối chiếu bên gọi, bên nhận, migration và test cùng phiên bản. Kiểm tra cả thay đổi chưa commit bằng `git status --short`. |
| Đã thử đến đâu? | [Báo cáo từng pha](00-project-status/) ghi nhận từng thời điểm. [Nghiệm thu](audit/final-acceptance/README.md) cho biết phạm vi, bằng chứng và giới hạn. |

Ví dụ, quy tắc [AGENTS.md](../AGENTS.md) mô tả khung Phase 0. Trong bản checkout có thể mở [IotDeviceController](../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java). Sự hiện diện của file chứng minh có mã để đọc. Để kết luận thiết bị thật hoạt động, cần bằng chứng chạy với thiết bị và cấu hình tương ứng.

**Tự kiểm tra** · Thử vẽ lại sơ đồ từ trí nhớ và đánh dấu nơi quyết định quyền, nơi lưu phiên học và nơi phát phản hồi bật đèn. Nếu chưa rõ phần cuối, tiếp tục với [bài 07](06-guides-vi/07-lenh-bat-den.md).
