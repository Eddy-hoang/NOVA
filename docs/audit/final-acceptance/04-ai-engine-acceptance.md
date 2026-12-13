# Nghiệm thu AI Engine

| Năng lực | Đường chạy hiện có | Cấp bằng chứng |
| --- | --- | --- |
| Suy luận Gemini và tiếng Việt | Gemini adapter; native function calling, fallback có kiểm soát, Java mới được thực thi | REAL_PROVIDER_VERIFIED lịch sử Phase 3.1 |
| Faster Whisper | Local tiny, xử lý WAV 16 kHz và VAD sơ bộ phía STT khi cấu hình hỗ trợ | REAL_PROVIDER_VERIFIED lịch sử cho đường STT, không đồng nghĩa có VAD streaming |
| Piper | Local vi_VN, tổng hợp WAV | REAL_PROVIDER_VERIFIED lịch sử |
| Multi-turn, clarification, extraction | Java lưu lịch sử và truyền context; Python đề xuất tool và arguments hoặc hỏi lại | E2E lịch sử và regression mock |
| Personality, emotion | Prompt/persona và trường emotion trong pipeline; cần corpus đánh giá riêng | Code và test, chất lượng tổng quát chưa đo |
| Prompt injection | Tách instructions, context và allowlist; Java kiểm quyền, tham số và safety | Test các ca đã chọn, không có chứng nhận bảo vệ tuyệt đối |
| Long-term memory | Java lưu consent/memory và capability RAG liên quan | QA trên fixture, chưa kiểm nghiệm retention/forget đầu cuối |
| Embedding, retrieval, citations | Hash embeddings offline, Gemini adapter tùy cấu hình, store memory hoặc pgvector; response có citations | Test mock/local, migration ai đã qua Compose; chưa có Recall@k thực địa |
| Vision/OCR | Mock trả mô tả theo digest/mime, Gemini adapter gọi model khi cấu hình | Mock/fixture; chưa nghiệm thu Gemini Vision hoặc ảnh OV3660 thật |
| AI Tutor, Quiz, Flashcards | API Python và điều phối/lưu kết quả trong Java | Fixture/mock/contract; giá trị sư phạm chưa chấm trên corpus thật |
| Wake word, VAD streaming, Opus, barge-in, AEC | Đặc tả Voice B; Flow được báo cáo là Push-to-Talk Phase A | NOT_IMPLEMENTED ở runtime đang nghiệm thu |

[Provider Vision](../../../apps/ai-engine/app/vision/provider.py) · [Embeddings](../../../apps/ai-engine/app/rag/embeddings.py) · [Pgvector](../../../apps/ai-engine/app/rag/store.py) · [Cấu hình AI](../../../apps/ai-engine/app/core/config.py)

## Eval và latency

Tập intent tiếng Việt lịch sử 55 mẫu trên Gemini 3.5 Flash Lite đạt 54/55, 98,18%. Tool selection và argument accuracy 100% theo cách chấm của báo cáo. Đường hybrid voice E2E lịch sử có 8 lượt; benchmark warm có 5 lượt text, 5 lượt voice và 1 lượt cold mỗi loại. WER 0,6429, CER 0,3652 đo trên audio tổng hợp Piper; số câu trong phép WER/CER chưa xác lập từ báo cáo, nên không suy rộng sang micro, môi trường ồn hoặc các vùng giọng. Phase 3 mock có p50/p95 59,5/67,8 ms text và 95,7/108,1 ms voice. Phase 3.1 ghi thời gian chuỗi STT+LLM+TTS 9332,0 ms ở một lượt cold, 2872,6 ms ở một lượt warm và 1677,0 ms cho một lượt Turn On MQTT+ACK. Kết quả lịch sử và dữ liệu mới được tách trong [hồ sơ test](evidence/results.md). Không có cuộc gọi provider trả phí trong đợt nghiệm thu này. [Báo cáo Phase 3.1](../../00-project-status/phase-3.1-completion-report.md)

Bảng benchmark hybrid của Phase 3.1 ghi warm text p50/p95 1.591,92/1.722,96 ms và warm voice 4.448,85/5.226,91 ms. Cỡ mẫu thấp để giữ quota. Đây là latency đầu cuối ở cấu hình lịch sử, khác số đo từng đoạn pipeline. Python có 12 khai báo route internal ở thư mục API v1 theo source audit. [API Python](../../../apps/ai-engine/app/api/v1/)
