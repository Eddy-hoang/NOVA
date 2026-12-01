# ADR-007: Chiến lược Đánh giá Spring AI (Option B hiện tại vs Option C tương lai)

## Status
Accepted (2026-12-01)

## Context
Spring AI 2.0.x hỗ trợ chính thức Spring Boot 4.1.x qua `spring-ai-bom` cho LLM, Tool Calling, RAG và MCP. Tuy nhiên, hệ sinh thái Python vẫn vượt trội hoàn toàn ở xử lý tín hiệu âm thanh, Whisper local (`faster-whisper`), OpenCV/Vision và huấn luyện/đánh giá mô hình.

## Decision
- **Giai đoạn hiện tại (MVP – Phase 8): Chọn Option B** — Python FastAPI là **AI Orchestrator duy nhất**.
- **KHÔNG triển khai đồng thời hai AI Orchestrator** (vừa Python Orchestrator vừa Spring AI Orchestrator) để tránh phân mảnh prompt, memory và logic tool calling.
- Đưa **Option C (Spring AI 2.0.x điều phối Agent bên Java + Python chỉ làm ML Inference Server cho STT/TTS/Vision)** vào danh mục **nghiên cứu kiến trúc tương lai** sau khi hệ thống lõi ổn định.

## Alternatives
1. **Option A — All Java (Spring AI + Cloud APIs):** Bỏ Python, nhưng bất lợi khi chạy STT/TTS/Vision local và lệch trọng tâm nghiên cứu AIoT.
2. **Option C ngay từ đầu:** Tăng độ phức tạp giao tiếp ngay ở MVP trước khi chứng minh được nhu cầu.

## Rationale
Giữ một điểm điều phối AI duy nhất tại Python giúp giảm nửa công sức bảo trì prompt/agent ở giai đoạn đầu, đồng thời giữ cửa mở nâng cấp sang Spring AI 2.0.x khi cần đánh giá so sánh học thuật.

## Consequences
- **Tích cực:** Rõ ràng, nhất quán, không xung đột orchestrator.
- **Tiêu cực:** Nếu muốn thử Spring AI sau này cần thiết kế tách lớp `Orchestrator` rõ ràng (đã được đảm bảo trong `LLD.md`).

## References
- [ADR-003: Ranh giới Java & Python](ADR-003-java-python-boundary.md)
- [Academic Research Guide](../07-research/academic-research-guide.md)
