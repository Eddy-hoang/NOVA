# 08 · Từ câu nói đến hành động và câu trả lời có nguồn

[Bản đồ](../README.md) · [Bài 07 — Điều khiển đèn](07-lenh-bat-den.md) · [Bài 09 — Thực hành](09-thuc-hanh-local.md)

**Mục tiêu** · Đọc được một lượt hội thoại, xác định điểm Java cần kiểm tra quyền và phân biệt lịch sử trò chuyện với kho tìm kiếm. Các ví dụ API, schema và luồng mục tiêu thuộc **Design-Only / Planned**. Dùng liên kết mã nguồn để đối chiếu từng bước.

## 1. Khi người dùng nói “Bật đèn bàn”

Một *turn* là một lượt người dùng gửi đầu vào và hệ thống phản hồi. Với văn bản, bắt đầu ở bước 2. Với giọng nói, đọc [ConversationService](../../apps/backend/src/main/java/com/nova/conversation/ConversationService.java) theo `processVoiceTurn` hoặc `processRobotVoiceTurn` và tìm các lời gọi `aiEngineClient`.

| Bước | Dữ liệu vào → ra | Nơi đọc và điều cần kiểm tra |
| --- | --- | --- |
| 1. STT (*Speech-to-Text*, nhận dạng lời nói) | Âm thanh → “Bật đèn bàn” | [AiEngineClient](../../apps/backend/src/main/java/com/nova/integration/ai/AiEngineClient.java), `transcribeSpeech`. Nếu nghe nhầm “bật” thành “tắt”, kiểm tra bản chép lời trước. |
| 2. Lập kế hoạch | Văn bản và ngữ cảnh → đề xuất gọi công cụ | [TurnOrchestrator.plan_turn](../../apps/ai-engine/app/orchestrator/agent.py) gọi LLM (*Large Language Model*, mô hình ngôn ngữ lớn). So tên và đối số với [danh sách công cụ](../../apps/ai-engine/app/tools/registry.py). |
| 3. Quyết định thực thi | Đề xuất → kết quả từng hành động | [AiToolExecutionGateway.executeProposedTools](../../apps/backend/src/main/java/com/nova/conversation/AiToolExecutionGateway.java). Tìm `executeSetPower` rồi lần tiếp đến `IotDeviceService.sendCommand`. |
| 4. Diễn đạt | Kết quả → câu trả lời | Tìm `synthesizeToolResponse` trong Java và `build_final_response` trong Python. Đối chiếu lời trả lời với trạng thái lệnh. |
| 5. TTS (*Text-to-Speech*, tổng hợp tiếng nói) | Văn bản → âm thanh | Tìm `synthesizeSpeech`. Nếu nội dung đúng nhưng robot im lặng, kiểm tra riêng bước tạo âm và phát âm. |

Trong **Voice Phase A**, người dùng nhấn để nói rồi chờ robot trả lời (*half-duplex*, luân phiên nói và nghe). **Phase B** là mục tiêu mở rộng với truyền âm liên tục, phát hiện tiếng nói (VAD), từ đánh thức và ngắt lời. Xem [quyết định kiến trúc âm thanh](../04-adr/ADR-008-voice-communication-architecture.md).

### Công cụ nào thực sự làm thay đổi dữ liệu?

Ví dụ giản lược về đề xuất *tool call* (yêu cầu gọi một chức năng), viết dưới dạng mã giả.

```text
iot.set_power(deviceId = đèn_bàn, power = true)
```

`đèn_bàn` đại diện cho UUID thiết bị trong ngữ cảnh. Nếu có hai đèn trùng tên, cách xử lý an toàn là yêu cầu người dùng xác định đúng đèn. Khi được phép thực thi, `executeSetPower` đổi `true` thành `TURN_ON` rồi đi chung [đường gửi lệnh với Web](07-lenh-bat-den.md). Với `learning.start_pomodoro`, xem [LearningCoreService](../../apps/backend/src/main/java/com/nova/learning/LearningCoreService.java) để tìm cách quản lý phiên học theo người dùng.

**Năm điều cần rà soát theo thiết kế** khi thêm công cụ mới. Đây là tiêu chí review, mức đáp ứng cần được kiểm tra trên từng nhánh mã.

1. Xác thực (*authentication*) người gọi. Lấy `userId`, `tenantId`, `sessionId` từ ngữ cảnh bảo mật của Java. Token nội bộ giữa hai dịch vụ chỉ dùng cho việc xác thực dịch vụ.
2. Phân quyền (*authorization*) trên đúng tài nguyên. Người đã đăng nhập vẫn có thể thiếu quyền điều khiển đèn cụ thể.
3. Đối chiếu danh sách cho phép (*allowlist*) và kiểm tra kiểu, giới hạn tham số. Ví dụ `power` cần giá trị boolean.
4. Giới hạn tần suất và kiểm tra quy tắc an toàn, yêu cầu xác nhận nếu hành động cần xác nhận.
5. Ghi nhật ký kiểm toán (*audit log*) trước và sau hành động. Theo dõi mã lệnh để phân biệt đã gửi, bị từ chối và thiết bị đã xác nhận.

Python có thể kiểm tra cấu trúc đề xuất sớm. Java vẫn phải thực hiện các bước trên vì một đề xuất đúng định dạng vẫn có thể chỉ tới tài nguyên sai. [ADR-003](../04-adr/ADR-003-java-python-boundary.md) giải thích ranh giới này.

## 2. Khi người dùng hỏi “Theo đề cương, hạn nộp bài là ngày nào?”

RAG (*Retrieval-Augmented Generation*) là cách tìm đoạn tài liệu liên quan rồi dùng đoạn đó làm căn cứ trả lời. Giả sử đề cương ghi “Hạn nộp bài nhóm là ngày 20/11”. Đọc [RagService](../../apps/ai-engine/app/rag/service.py) theo hai thời điểm.

**Khi đưa tài liệu vào kho**

1. `index_document` dùng [chunker](../../apps/ai-engine/app/rag/chunker.py) chia văn bản thành các đoạn (*chunk*). Đoạn quá ngắn dễ tách ngày khỏi tên bài, đoạn quá dài dễ lẫn nhiều hạn nộp.
2. [Embedding provider](../../apps/ai-engine/app/rag/embeddings.py) biến tiêu đề và đoạn văn thành dãy số (*vector*) để so sánh với câu hỏi. Provider giả lập hữu ích để kiểm tra luồng, chất lượng tìm theo nghĩa cần đánh giá riêng.
3. [Vector store](../../apps/ai-engine/app/rag/store.py) lưu đoạn, vector và định danh tài liệu theo tenant. Kho trong bộ nhớ thuận tiện khi test, dữ liệu có thể mất khi tiến trình dừng. Với PostgreSQL, phần mở rộng pgvector hỗ trợ lưu và tìm vector.

**Khi đặt câu hỏi**

1. `retrieve` tạo vector câu hỏi, tìm trong phạm vi tenant và danh sách tài liệu nếu được chỉ định. `topK` giới hạn số kết quả lấy về.
2. `query` dựng các trích dẫn (*citations*) từ đoạn tìm được. Khi không có kết quả, kiểm tra tenant, tài liệu đã được lập chỉ mục và kho đang sử dụng trước khi đổi mô hình.
3. So câu trả lời “20/11” với trích dẫn. Nếu đoạn nói về bài cá nhân, câu trả lời thiếu căn cứ dù ngày trùng khớp. Nội dung tài liệu là dữ liệu có thể không đáng tin. Một câu trong tài liệu yêu cầu bật đèn không cấp quyền thực thi lệnh.

**Vision** phân tích hình ảnh. **OCR** (*Optical Character Recognition*) nhận dạng chữ trong ảnh. Nếu đề cương là ảnh, kiểm tra kết quả đọc chữ trước khi phân tích lỗi tìm kiếm. Xem [VisionService Java](../../apps/backend/src/main/java/com/nova/vision/VisionService.java) và [dịch vụ Python](../../apps/ai-engine/app/vision/service.py). Cần kiểm tra riêng bước đưa văn bản vào kho RAG, vì phân tích ảnh thành công chưa chứng minh tài liệu đã được lập chỉ mục.

## 3. Dữ liệu thuộc về ai?

*Schema* là không gian đặt tên trong PostgreSQL. *Migration* là thay đổi cấu trúc dữ liệu được quản lý theo phiên bản. Mỗi miền có tài khoản chạy ứng dụng và tài khoản riêng để thay đổi cấu trúc.

| Schema mục tiêu | Chủ sở hữu và ví dụ | Runtime / migration |
| --- | --- | --- |
| `core` | Java quản lý người dùng, lệnh, phiên học và lịch sử hội thoại. Xem [Flyway](../../apps/backend/src/main/resources/db/migration/). | `nova_core_app` / `nova_core_migrator` |
| `ai` | Python quản lý chỉ mục và vector phục vụ tìm kiếm. Xem [Alembic](../../apps/ai-engine/alembic/). | `nova_ai_app` / `nova_ai_migrator` |

Thiết kế cấm ghi chéo, khóa ngoại xuyên schema và dùng superuser khi chạy ứng dụng. Vì vậy, khi thiết kế xóa tài liệu phải kiểm tra cả việc xóa chỉ mục phía Python. Nếu một bên lỗi, cần biết cách thử lại và xác minh tài liệu không còn được truy xuất. Đọc [ADR-004](../04-adr/ADR-004-database-ownership-and-roles.md) và [ADR-014](../04-adr/ADR-014-privacy-and-data-retention.md).

**Bài tập** · Hai tenant cùng hỏi về hạn nộp, chỉ A có đề cương. Dự đoán B được thấy những trích dẫn nào. Mở [test_phase8_rag_vision_learning.py](../../apps/ai-engine/tests/unit/test_phase8_rag_vision_learning.py), tìm `test_rag_strict_cross_tenant_isolation` và kiểm tra kỳ vọng. B không được thấy đoạn của A, kể cả khi câu hỏi giống hệt.
