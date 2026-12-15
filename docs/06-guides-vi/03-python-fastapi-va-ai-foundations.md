# Giáo trình 03: Python, FastAPI, Async & Nền tảng AI / LLM / RAG / Agent / Tool Calling

> **Trạng thái áp dụng trong NOVA:** Tài liệu giáo trình cho `apps/ai-engine` (triển khai ở Phase 3 & Phase 8).

**Thực hành** · [Theo một lượt hội thoại và truy vấn RAG](08-ai-va-du-lieu.md) · [Bản đồ dự án](../README.md)

---

## 1. Python, FastAPI & Lập trình Bất đồng bộ (Async Programming)
- **Python** là ngôn ngữ phổ biến nhất cho AI nhờ hệ sinh thái thư viện C/C++ cực mạnh (`PyTorch`, `NumPy`, `Transformers`, `faster-whisper`).
- **FastAPI** là web framework hiện đại dùng **Type Hints** + **Pydantic** để tự động validate JSON và sinh tài liệu OpenAPI, chạy trên ASGI server (**Uvicorn**).
- **Async (`async def` / `await`):** Cho phép 1 tiến trình Python xử lý hàng trăm yêu cầu chờ mạng đồng thời (như chờ OpenAI/Gemini API hay truy vấn `pgvector`) mà không block event loop. **Lưu ý:** Tác vụ nặng CPU (chạy model Whisper local) phải đẩy ra threadpool (`run_in_executor`) hoặc worker riêng để không làm đứng event loop của FastAPI.

---

## 2. Từ AI → Machine Learning → Deep Learning → Transformers → LLM
- **Artificial Intelligence (AI):** Mọi kỹ thuật giúp máy móc thực hiện hành vi thông minh.
- **Machine Learning (ML):** Máy tự học quy luật từ dữ liệu thay vì lập trình cứng `if/else`.
- **Deep Learning (DL):** Nhánh của ML dùng mạng nơ-ron nhiều lớp (Neural Networks) để học đặc trưng phức tạp (âm thanh, hình ảnh, ngôn ngữ).
- **Transformers:** Kiến trúc mạng nơ-ron đột phá (2017) dựa trên cơ chế **Self-Attention**, cho phép mô hình hiểu ngữ cảnh xa giữa các từ trong câu song song và cực kỳ hiệu quả.
- **LLM (Large Language Model):** Mô hình ngôn ngữ lớn xây trên Transformers (GPT, Gemini, Qwen, Llama), được huấn luyện dự đoán token tiếp theo trên kho văn bản khổng lồ và tinh chỉnh để làm theo chỉ dẫn (Instruction Tuning).

---

## 3. Embedding, Vector Database & RAG (Retrieval-Augmented Generation)

```mermaid
flowchart LR
    Doc["Tài liệu PDF bài giảng"] -->|"Chunking (500 tokens)"| Chk["Các đoạn văn bản"]
    Chk -->|"Embedding Model"| Vec["Vector số thực [0.12, -0.45, ...]"]
    Vec -->|"Lưu vào schema ai"| PG[("PostgreSQL + pgvector")]
    Q["Câu hỏi sinh viên"] -->|"Embedding Model"| QVec["Vector câu hỏi"]
    QVec -->|"Cosine Similarity Search"| PG
    PG -->|"Top-k đoạn liên quan"| LLM["LLM sinh câu trả lời có trích dẫn"]
```

- **Embedding:** Biến văn bản thành một vector tọa độ (ví dụ 1024 hoặc 1536 chiều) sao cho hai câu đồng nghĩa nằm gần nhau trong không gian toán học.
- **Vector Database (`pgvector`):** Phần mở rộng giúp PostgreSQL lưu và tìm kiếm hàng xóm gần nhất (ANN — qua chỉ mục HNSW) cực nhanh.
- **RAG:** Thay vì bắt LLM "nhớ thuộc lòng" sách giáo khoa của bạn (dễ bịa đặt / hallucination), hệ thống tìm đúng đoạn tài liệu liên quan rồi đưa vào prompt cho LLM tổng hợp và trích dẫn nguồn.

---

## 4. AI Agent & Tool Calling (Function Calling)
- **AI Agent:** Hệ thống dùng LLM làm bộ não lập kế hoạch, có khả năng quan sát ngữ cảnh, nhớ lịch sử và gọi công cụ bên ngoài (Tools).
- **Tool Calling:** LLM không tự chạy code, mà sinh ra một khối JSON có cấu trúc khai báo tên hàm và tham số (ví dụ `{"toolName": "iot.control_device", "arguments": {"action": "TURN_ON"}}`).
- **Trong NOVA AIoT:** Python chỉ **đề xuất (Propose)** Tool Call. Java Spring Boot đóng vai trò "người gác cổng": kiểm tra quyền, kiểm tra thiết bị thuộc đúng chủ sở hữu rồi mới thực thi và trả kết quả thật lại cho AI nói với người dùng.

---

## 5. Lỗi thường gặp & Nguồn tham khảo
- **Lỗi thường gặp:** Chạy tác vụ đồng bộ nặng (`time.sleep` hoặc model inference) trực tiếp trong `async def` khiến FastAPI đứng hình toàn bộ các request khác.
- **Nguồn tham khảo:** [FastAPI Documentation](https://fastapi.tiangolo.com/), [pgvector GitHub](https://github.com/pgvector/pgvector), [Hugging Face Transformers Docs](https://huggingface.co/docs/transformers).
