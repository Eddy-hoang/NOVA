# NOVA Learning

| Bước | Kết quả quan sát và mức chứng cứ |
| --- | --- |
| 1. Đưa tài liệu vào | Knowledge Web gửi JSON text/title/metadata vào Java. Chưa xác nhận pipeline upload và giải mã PDF thực. |
| 2. Xử lý | Python chunk text có kiểm giới hạn và metadata. |
| 3. Embeddings | Hash mặc định offline. Gemini adapter tùy cấu hình; chất lượng corpus thật và Recall@k chưa đo. |
| 4. Lưu vector | Alembic ai.document_chunks đã khởi tạo trên Compose. Chưa xác nhận round-trip live pgvector của toàn chuỗi trong audit. |
| 5–7. Hỏi, retrieve, citations | Audit live đưa text qua Java và Python mock/hash, nhận citation đúng tài liệu. Tenant khác không thấy tài liệu, nhận HTTP 403 khi chỉ rõ ID và không nhận citation khi không chỉ ID. Store ở lần này là in-memory. |
| 8–10. Sinh Quiz, nộp và lưu điểm | **FAIL live.** Java gửi difficulty thường và FastAPI chỉ nhận EASY/MEDIUM/HARD. POST tạo quiz trả 400, nên bước nộp và ghi điểm bị chặn trong luồng này. Testcontainers với upstream emulated vẫn qua. |
| 11–12. Flashcards và analytics | Audit live tạo deck thành công. Analytics trả 1 document, 1 indexed chunk, 1 deck, 0 quiz và 0 quiz attempt. Phép review thẻ chưa chạy live. |
| 13. Hiển thị khách | Web có routes Knowledge/Learning; Mobile Learning hiện là timer/reminder cục bộ. |

Hợp đồng hỗ trợ xóa tài liệu và quyền tenant. Chưa đo xử lý PDF hỏng, upload lớn, chất lượng phục hồi, lan truyền xóa trên pgvector live và đồng bộ Mobile. [KnowledgeController](../../../apps/backend/src/main/java/com/nova/knowledge/KnowledgeController.java) · [RAG](../../../apps/ai-engine/app/rag/) · [Phase 8](../../00-project-status/phase-8-completion-report.md) · [Scenarios](13-system-e2e-results.md)

Lỗi tương thích Quiz nằm ở `normalizeDifficulty` trong [Java LearningPhase8Service](../../../apps/backend/src/main/java/com/nova/learning/LearningPhase8Service.java#L732) và `QuizGenerateRequest` trong [Python](../../../apps/ai-engine/app/schemas/learning.py#L72). Java còn cho phép số câu cao hơn giới hạn Python (20 so với 10) và số thẻ cao hơn (30 so với 15). Cần thống nhất hợp đồng và thêm test Java→FastAPI thực cho giá trị mặc định, ba mức difficulty và hai biên giới hạn. Audit ghi nhận, không đổi mã ứng dụng.
