# PRD — Product Requirements Document: NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline (Phiên bản 1.0)  
> **Kiến trúc mục tiêu:** React + Vite + Java 21 Spring Boot 4.1.x + Python FastAPI + Flutter + ESP32-S3

---

## 1. Tầm nhìn & Mục tiêu sản phẩm (Product Vision)
**NOVA AIoT** là hệ sinh thái trợ lý cá nhân vật lý kết hợp AI và IoT dành cho học sinh, sinh viên, lập trình viên và gia đình trẻ. Thay vì tách rời giữa loa thông minh, ứng dụng học tập và bộ điều khiển nhà thông minh, NOVA hợp nhất ba miền sản phẩm vào một **Robot để bàn ESP32-S3** được hậu thuẫn bởi **Java Business Backend** (quản lý nghiệp vụ, bảo mật, thiết bị) và **Python AI Engine** (xử lý giọng nói, LLM, RAG, Vision).

### Ba miền sản phẩm cốt lõi (3 Product Domains)
1. **AI Companion (Bạn đồng hành AI):**
   - Giao tiếp giọng nói tiếng Việt (và tiếng Anh cơ bản) theo 2 giai đoạn: Push-to-Talk (Phase A) → Streaming + Wake Word + Ngắt lời (Phase B).
   - Hiển thị trạng thái cảm xúc, đồng hồ, thông báo qua màn hình LVGL trên robot.
   - Ghi nhớ ngữ cảnh hội thoại ngắn hạn và sở thích dài hạn có kiểm soát quyền riêng tư.
2. **AI Learning Assistant (Trợ lý học tập):**
   - Quản lý phiên **Pomodoro** (làm việc/nghỉ ngơi), lập lịch nhắc nhở học tập và đồng bộ thời gian thực trên Robot, Web và Mobile.
   - Tải lên tài liệu học tập (PDF/Markdown/Text), lập chỉ mục vector (`pgvector`) và hỏi đáp theo ngữ cảnh **RAG** có trích dẫn nguồn.
   - Hỗ trợ **OCR / Vision** chụp trang sách/bài tập (giai đoạn nâng cao sau Voice MVP).
3. **AIoT Smart Hub (Trung tâm nhà thông minh):**
   - Quản lý thiết bị IoT (đèn học thông minh, quạt, ổ cắm, cảm biến nhiệt độ/độ ẩm/ánh sáng).
   - Điều khiển bằng giọng nói tự nhiên (*"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"*), nút bấm Web/Mobile và luật tự động hóa cơ bản.
   - Bảo đảm an toàn: mọi lệnh điều khiển từ AI phải được Java kiểm tra quyền sở hữu, tham số và ghi Audit Log trước khi gửi qua MQTT.

---

## 2. Chân dung người dùng (User Personas)

| Persona | Mô tả | Nhu cầu chính | Điểm đau hiện tại |
| :--- | :--- | :--- | :--- |
| **Minh (Sinh viên IT)** | Học tập & lập trình tại bàn cá nhân | Bật đèn học nhanh, bấm Pomodoro không cần cầm điện thoại, hỏi nhanh tài liệu môn học | Hay mất tập trung vì mở điện thoại đặt giờ; nhiều app rời rạc |
| **Lan (Người đi làm / Gia đình)** | Quản lý góc làm việc & thiết bị phòng | Điều khiển thiết bị từ xa qua Mobile, theo dõi trạng thái online/offline | Giao diện IoT phức tạp, lo ngại bảo mật camera/micro |
| **Kỹ sư / Nghiên cứu sinh AIoT** | Chủ dự án / Giảng viên đánh giá | Nền tảng sạch để nghiên cứu Java Enterprise, Python AI, ESP32-S3 và đo đạc benchmark | Các dự án mẫu (như Xiaozhi) thiếu phân tách nghiệp vụ Enterprise và khó mở rộng IoT/Learning |

---

## 3. Phạm vi MVP vs Giai đoạn mở rộng (Scope & Release Strategy)

### Phạm vi MVP (Phase 1 – Phase 6 trong Roadmap)
- Đăng ký, đăng nhập JWT + phân quyền RBAC (`USER`, `ADMIN`).
- Ghép nối & quản lý Robot ảo (**Simulator-first**) và Robot thật **ESP32-S3-WROOM-1-N16R8-CAM** (sau khi qua Hardware Verification Gate).
- Giao tiếp giọng nói **Voice MVP (Phase A)**: Push-to-talk, bán song công (half-duplex), STT → LLM (kèm Proposed Tool Calling) → Java Validation → MQTT/Pomodoro → TTS.
- Điều khiển tối thiểu 1 loại thiết bị IoT (ví dụ: Đèn học qua Simulator/Node thật) bằng lệnh MQTT có ACK.
- Tạo, tạm dừng, hủy và đồng bộ đồng hồ Pomodoro + nhắc nhở cơ bản lên Web (React + Vite) và Mobile (Flutter).
- **Mock AI Provider** hoạt động 100% không cần trả phí API để phát triển và kiểm thử CI.

### Ngoài phạm vi MVP (Phase 7 – Phase 9)
- Voice Phase B: Streaming liên tục, VAD, Wake Word offline, codec Opus, ngắt lời (barge-in), AEC.
- RAG nâng cao với trích dẫn tài liệu học tập & bộ nhớ dài hạn đa phiên.
- Vision & OCR từ camera ESP32-S3.
- Luật tự động hóa phức tạp theo điều kiện cảm biến (`IF temp > 30 THEN turn_on_fan`).
- **Digital Twin 3D** (Blender + glTF/GLB + Three.js/WebGL) và vỏ robot in 3D.
- Đánh giá chuyển một phần AI orchestration sang **Spring AI 2.0.x (Option C)**.

---

## 4. Tiêu chí Hoàn thành (Definition of Done — Product Level)
Một tính năng chỉ được coi là hoàn thành khi:
1. Đáp ứng đủ Acceptance Criteria trong [Product Backlog & RTM](product-backlog-and-rtm.md).
2. Tuân thủ ranh giới Java ↔ Python và quy chuẩn hợp đồng OpenAPI / JSON Schema.
3. Có kiểm thử tự động tương ứng (JUnit/Testcontainers, Pytest, Vitest/Playwright) đạt ngưỡng yêu cầu.
4. Tài liệu và trạng thái tiến độ được cập nhật đồng bộ.

---

## 5. Kế hoạch Đánh giá Sản phẩm (Product Evaluation Plan)
- **Định lượng:** Tỷ lệ thành công lệnh thoại đầu-cuối (E2E Voice Command Success Rate), độ trễ phản hồi STT/LLM/TTS/MQTT, tỷ lệ nhận diện đúng tiếng Việt (WER/CER), độ ổn định kết nối MQTT/WebSocket trên Simulator và ESP32-S3.
- **Định tính:** Khảo sát trải nghiệm người dùng khi dùng giọng nói kết hợp Pomodoro và Web Dashboard (không gây rối mắt, thông báo trạng thái rõ ràng).
- **Bảo mật:** 100% lệnh AI Tool Call trái phép hoặc sai schema bị Java chặn trước khi tới MQTT Broker.
