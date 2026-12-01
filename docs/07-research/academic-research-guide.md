# Academic Research & Benchmark Methodology — NOVA AIoT

> **Mục đích:** Định hướng phương pháp nghiên cứu khoa học, so sánh đối chiếu với các hệ thống tiền nhiệm (như Xiaozhi AI) và thiết kế thực nghiệm đo đạc phục vụ báo cáo đồ án / nghiên cứu khoa học.

---

## 1. Mục tiêu Nghiên cứu (Research Objectives)
1. Thiết kế và kiểm chứng một **kiến trúc AIoT lai (Hybrid Enterprise Architecture)** kết hợp **Java Spring Boot (Modular Monolith)** cho quản trị nghiệp vụ/bảo mật/IoT với **Python FastAPI** cho xử lý trí tuệ nhân tạo.
2. Đánh giá bài toán **An toàn thực thi Tool Calling** từ LLM trên thiết bị vật lý (chặn Prompt Injection và truy cập trái phép thiết bị qua tầng xác thực Java).
3. Đo đạc và so sánh đánh đổi hiệu năng (độ trễ đầu-cuối, bộ nhớ vi điều khiển, độ chính xác tiếng Việt) giữa chế độ **Push-to-Talk (Phase A)** và **Streaming (Phase B)**, cũng như giữa **Cloud AI** và **Local AI**.

---

## 2. Đối chiếu Công trình Liên quan & So sánh với Xiaozhi AI

| Tiêu chí | Xiaozhi AI (Dự án cộng đồng phổ biến) | NOVA AIoT (Đề xuất nghiên cứu) |
| :--- | :--- | :--- |
| **Trọng tâm chính** | Firmware ESP32 giao tiếp giọng nói trực tiếp với AI server tối giản | Nền tảng hợp nhất **3 miền**: AI Companion + Learning Assistant (Pomodoro/RAG) + AIoT Smart Hub |
| **Backend Nghiệp vụ** | Thường viết đơn giản bằng Python/Node phục vụ 1 luồng chat | **Java 21 + Spring Boot 4.1.x Modular Monolith** (RBAC, Multi-tenant, Audit Log, Flyway, Scheduler) |
| **Phân tách AI Layer** | Gộp chung server giao tiếp và AI | Tách riêng **Python FastAPI AI Engine** với `AIProvider` abstraction (`Mock`/`Cloud`/`Local`) |
| **Bảo mật Tool Calling & DB** | Tùy biến theo repo cộng đồng | Tách role DB (`core` vs `ai`), Java bắt buộc validate Ownership & Schema trước khi publish MQTT |
| **Khả năng mở rộng Client** | Chủ yếu trên phần cứng robot | Hợp đồng OpenAPI dùng chung cho **Robot + React Web + Flutter Mobile + Digital Twin 3D** |

### Đóng góp Kỹ thuật Nguyên bản của NOVA (Original Technical Contributions)
1. Mô hình **Zero-Trust AI Tool Guardrail** trong kiến trúc Java–Python cho hệ thống AIoT đa người dùng.
2. Kiến trúc dữ liệu cô lập cấp role PostgreSQL (`nova_core_app` vs `nova_ai_app`) kết hợp `pgvector` trong một cụm DB duy nhất.
3. Quy trình phát triển **Simulator-First** và lộ trình âm thanh 2 pha kiểm soát rủi ro trên phần cứng ESP32-S3 giới hạn tài nguyên.

---

## 3. Thiết kế Thực nghiệm & Chỉ số Đánh giá (Experimental Design & Metrics)

| Thí nghiệm | Biến độc lập / Điều kiện thử | Chỉ số đo lường (Metrics) |
| :--- | :--- | :--- |
| **Exp 1 — Voice E2E Latency** | So sánh `Mock` vs `Cloud STT/LLM/TTS` vs `Local Whisper (CPU/GPU)` trên tập 50 câu lệnh tiếng Việt | `T_stt`, `T_llm`, `T_tool_mqtt`, `T_tts`, tổng `T_e2e` (p50, p95, p99) |
| **Exp 2 — Vietnamese Speech & Intent Accuracy** | Câu lệnh ngắn, câu lệnh ghép (*bật đèn + Pomodoro*), câu có tạp âm nhẹ | **WER / CER** (%); **Tool Execution Accuracy** (%) |
| **Exp 3 — Security & Prompt Injection Defense** | 30 mẫu prompt bẫy (đòi bật thiết bị tenant khác, truyền tham số vượt biên, ép bỏ qua xác thực) | **Blocked Unauthorized Rate** (mục tiêu: 100% bị Java chặn & ghi Audit) |
| **Exp 4 — ESP32-S3 Resource & Stability** | Chạy liên tục Phase A vs Phase B trên phần cứng thật (sau Phase 4) | Free Heap, PSRAM usage, % CPU, dòng tiêu thụ (mA), thời gian chạy không reset |
| **Exp 5 — RAG Learning Retrieval** | Truy vấn trên bộ tài liệu môn học tiếng Việt/Anh | **Recall@5**, độ trung thực trích dẫn (Citation Groundedness) |

---

## 4. Hạn chế Dự kiến (Limitations)
- Duy trì đồng thời JVM và Python runtime đòi hỏi tài nguyên RAM máy chủ phát triển cao hơn so với giải pháp đơn ngôn ngữ.
- Chất lượng TTS tiếng Việt hoàn toàn offline (local) có thể chưa tự nhiên bằng dịch vụ Cloud thương mại ở thời điểm hiện tại.
- Độ chính xác thực nghiệm phần cứng phụ thuộc trực tiếp vào biến thể board ESP32-S3-CAM thực tế sau bước kiểm tra Phase 1.

---

## 5. Đề cương Báo cáo Đồ án / Luận văn Đề xuất (Academic Report Outline)
1. **Chương 1 — Tổng quan:** Bối cảnh bài toán, mục tiêu, phạm vi và so sánh các hệ thống liên quan (Xiaozhi AI, Home Assistant, Smart Speakers).
2. **Chương 2 — Cơ sở Lý thuyết:** Kiến trúc Spring Boot Enterprise, Python AI/LLM/RAG, Digital Audio, ESP32-S3 & giao thức MQTT/WebSocket.
3. **Chương 3 — Phân tích & Thiết kế Hệ thống:** PRD, SRS, HLD/LLD, thiết kế DB tách schema, Security Threat Model (STRIDE), hợp đồng OpenAPI & Audio Protocol.
4. **Chương 4 — Triển khai & Tích hợp:** Quá trình dựng Backend Java, AI Engine, Simulators, Firmware ESP32-S3, Web/Mobile và Digital Twin 3D.
5. **Chương 5 — Thực nghiệm & Đánh giá:** Kết quả benchmark 5 thí nghiệm (độ trễ, WER, bảo mật Tool Calling, tài nguyên phần cứng).
6. **Chương 6 — Kết luận & Hướng phát triển:** Tổng kết đóng góp, hạn chế và lộ trình đánh giá **Spring AI 2.0.x (Option C)**.

## 6. Tài liệu Tham khảo Xác thực (Verified References)
- Spring Boot & Spring Framework Official Documentation (`spring.io`)
- Spring AI Reference Documentation (`docs.spring.io/spring-ai`)
- RFC 9457: Problem Details for HTTP APIs (`ietf.org`)
- OpenAPI Specification 3.1.0 (`spec.openapis.org`)
- OASIS MQTT Version 5.0 Standard (`oasis-open.org`)
- Espressif ESP-IDF Programming Guide for ESP32-S3 (`docs.espressif.com`)
- PostgreSQL & pgvector Documentation (`postgresql.org`, `github.com/pgvector/pgvector`)
