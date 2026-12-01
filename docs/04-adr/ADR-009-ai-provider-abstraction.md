# ADR-009: Trừu tượng hóa AI Provider (Cloud, Local và Mock AI Provider)

## Status
Accepted (2026-12-01)

## Context
Phát triển và chạy CI/CD nếu phụ thuộc trực tiếp vào API AI trả phí (OpenAI/Gemini) sẽ gây tốn kém, chậm và dễ fail khi mất mạng hoặc hết quota. Đồng thời người dùng cần linh hoạt chuyển giữa Cloud AI (chất lượng cao) và Local AI (riêng tư, chạy trên máy cá nhân).

## Decision
Xây dựng tầng **AI Provider Abstraction** trong `apps/ai-engine/app/providers/` với các interface chuẩn (`STTProvider`, `TTSProvider`, `LLMProvider`, `EmbeddingProvider`, `VisionProvider`) và tối thiểu 3 implementation:
1. `MockAIProvider`: Trả kết quả xác định (deterministic) cho dev local & CI, **0 đồng chi phí**.
2. `CloudAIProvider`: Gọi OpenAI / Gemini APIs qua adapter.
3. `LocalAIProvider`: Chạy `faster-whisper` / Piper / Ollama hoặc Transformers cục bộ (profile CPU-only hoặc GPU).

## Alternatives
1. **Gọi thẳng SDK OpenAI khắp nơi trong code:** Khóa chặt vào 1 nhà cung cấp, không test tự động được nếu thiếu API key.

## Rationale
Đảm bảo khả năng kiểm thử 100% offline/CI và linh hoạt thay đổi model theo chi phí/phần cứng.

## Consequences
- **Tích cực:** CI chạy nhanh và miễn phí; dễ làm benchmark so sánh giữa Local và Cloud model.
- **Tiêu cực:** Cần duy trì bộ interface chung cho mọi provider.

## References
- [AI Engineering](../05-engineering/ai-engineering.md)
