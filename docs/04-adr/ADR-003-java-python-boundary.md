# ADR-003: Ranh giới Trách nhiệm giữa Java Business Backend và Python AI Engine

## Status
Accepted (2026-12-01)

## Context
Khi dùng song song hai backend (Java Spring Boot và Python FastAPI), rủi ro lớn nhất là trùng lặp logic nghiệp vụ, tranh chấp dữ liệu hoặc để Python tự ý điều khiển thiết bị IoT bỏ qua lớp phân quyền của Java.

## Decision
- **Java Spring Boot** độc quyền Business & Application Layer: AuthN/AuthZ, User/Tenant, Robot/IoT management, MQTT command & ACK, Conversation persistence, Learning/Pomodoro, Scheduler, Automation, Notifications, Audit Logs.
- **Python FastAPI** độc quyền AI Layer: STT, TTS, Audio processing, LLM inference, Vision, OCR, Embedding, RAG, AI Orchestration, AI Evaluation.
- Python **CHỈ trả về Proposed Tool Calls**, không được trực tiếp publish MQTT hoặc sửa DB nghiệp vụ. Java bắt buộc validate (Allowlist, Bean Validation, Ownership, Rate limit) và ghi Audit Log trước khi thực thi.

## Alternatives
1. **Python vừa làm AI vừa kết nối trực tiếp Mosquitto MQTT:** Nhanh ở prototype nhưng phá vỡ bảo mật tập trung, khó kiểm soát quyền sở hữu thiết bị và dễ sinh lỗi đồng bộ trạng thái.
2. **Đưa hết về 1 ngôn ngữ:** Làm mất ưu thế hệ sinh thái AI của Python hoặc mất định hướng Java Enterprise.

## Rationale
Tạo một "Single Source of Truth" cho nghiệp vụ và bảo mật ở Java, biến Python thành một công cụ tính toán AI sạch sẽ và dễ thay thế/nâng cấp.

## Consequences
- **Tích cực:** An toàn cao trước Prompt Injection; dễ viết Mock AI Provider bên Python hoặc test Java độc lập.
- **Tiêu cực:** Mọi tác vụ AI cần thêm 1 hop HTTP/WS nội bộ từ Java sang Python (overhead ~1–3ms trong cùng host/Docker network).

## References
- [Security & Privacy Design](../02-architecture/security-and-privacy-design.md)
- [Internal AI API OpenAPI](../../packages/api-contracts/internal-ai-api.v1.yaml)
