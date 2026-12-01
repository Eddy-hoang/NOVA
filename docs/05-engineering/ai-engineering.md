# AI Engineering, Providers & Evaluation — NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline

---

## 1. Kiến trúc AI Engine (`apps/ai-engine`)
Python FastAPI đóng vai trò **AI Engine duy nhất** trong kiến trúc Option B, tổ chức theo mô hình **Provider Abstraction**:
- **Orchestrator:** Quản lý prompt, ngữ cảnh hội thoại ngắn hạn, truy vấn bộ nhớ dài hạn/RAG và sinh danh sách `ProposedToolCall`.
- **Speech Pipeline:** Tiền xử lý PCM 16kHz, chạy STT (Speech-to-Text) và TTS (Text-to-Speech).
- **RAG & Long-term Memory:** Chia nhỏ tài liệu (chunking), tạo vector embedding lưu trong PostgreSQL schema `ai` (`pgvector`) và tìm kiếm ngữ nghĩa theo `tenant_id`.
- **Vision & OCR (Phase 8):** Phân tích ảnh chụp từ camera ESP32-S3 hoặc ảnh bài tập người dùng tải lên.

---

## 2. Chiến lược Chọn Provider & So sánh Local AI vs Cloud AI

| Tiêu chí | `MockAIProvider` | `CloudAIProvider` (OpenAI / Gemini) | `LocalAIProvider` (Whisper / Piper / Ollama) |
| :--- | :--- | :--- | :--- |
| **Mục đích** | Dev local & CI/CD | MVP chất lượng cao, tiếng Việt tốt | Bảo mật riêng tư, giảm chi phí API dài hạn |
| **Chi phí API** | 0 VND | Trả theo token / phút audio | 0 VND (tốn điện & phần cứng máy chủ) |
| **Tài nguyên máy** | Cực nhẹ | Rất nhẹ | Cao (CPU đa nhân hoặc GPU VRAM 6–12GB+) |
| **Đánh giá Tiếng Việt** | Dữ liệu mẫu cố định | STT/LLM/TTS tiếng Việt rất tự nhiên | `faster-whisper` (`small`/`medium`) rất tốt cho tiếng Việt; TTS local (`Piper` / `VITS`) cần nghe kiểm định chất lượng thực tế |

### Bảng Định hướng Mô hình Tham chiếu (Cần Benchmark ở Phase 3 & 8)
| Tác vụ | Cloud Candidates | Local Candidates (CPU / GPU) |
| :--- | :--- | :--- |
| **STT (Tiếng Việt)** | OpenAI Whisper API / Gemini Audio / Google STT | `faster-whisper` (`base`/`small` cho CPU; `medium`/`large-v3-turbo` cho GPU) |
| **TTS (Tiếng Việt)** | OpenAI TTS / Google Cloud TTS / ElevenLabs | `Piper TTS` (model tiếng Việt nếu có chất lượng đạt) hoặc `Edge-TTS` (chỉ dev tham khảo, không khuyến nghị prod) |
| **LLM & Tool Calling** | Gemini Flash / Pro hoặc GPT-4o-mini / GPT-4.1-mini | Ollama (`Qwen2.5` 7B/14B hoặc `Llama 3.1` 8B) — cần test độ chính xác JSON Tool Calling |
| **Embedding (RAG)** | `text-embedding-3-small` / Gemini Embedding | `bge-m3` hoặc `multilingual-e5-base` (hỗ trợ tiếng Việt rất tốt) |

---

## 3. Yêu cầu Phần cứng & Hai Profile Triển khai (CPU-Only vs GPU)
Vì máy phát triển hiện tại chưa xác minh có GPU NVIDIA/CUDA:
1. **CPU-Only Profile (Mặc định):**
   - Dùng `MockAIProvider` hoặc `CloudAIProvider` cho LLM/TTS; có thể chạy `faster-whisper` bản `small` (`int8`) trên CPU hiện đại cho thử nghiệm offline.
   - Không ép cài `torch` CUDA nặng trong profile dev cơ bản.
2. **GPU-Enabled Profile (Tùy chọn):**
   - Dành cho máy có GPU NVIDIA (>= 8 GB VRAM) với CUDA driver tương thích, chạy `faster-whisper` (`medium`/`large-v3-turbo`) và Local LLM qua Ollama/vLLM.

---

## 4. Ước tính Chi phí AI (AI Cost Estimation — Tham khảo thiết kế)
- **Trong phát triển & CI:** **\$0/tháng** nhờ sử dụng `MockAIProvider` mặc định.
- **Thử nghiệm Cloud MVP (ước tính cho 1 sinh viên dùng ~30 lượt thoại/ngày):**
  - Chi phí phụ thuộc giá provider tại thời điểm sử dụng (STT tính theo phút + LLM input/output token + TTS theo ký tự). Biện pháp kiểm soát chi phí: giới hạn độ dài PTT tối đa 30s, cache câu trả lời phổ biến/âm thanh hệ thống (ví dụ *"Đã bật đèn học"*) và đặt hard budget cap trên dashboard nhà cung cấp.

---

## 5. Bảo mật Tool Calling & Phòng vệ Prompt Injection
1. Tách ranh giới **System Instruction** và **Untrusted Context** (nội dung RAG, văn bản OCR, tên thiết bị).
2. Python ép LLM trả JSON theo schema cố định; loại bỏ mọi tool call không nằm trong danh sách cho phép trước khi trả về Java.
3. Java thực thi tầng xác thực cuối cùng (Ownership + RBAC + Bean Validation + Audit Log).

---

## 6. Phương pháp Đánh giá Chất lượng AI (AI Evaluation Methodology)
- **STT:** Word Error Rate (**WER**) / Character Error Rate (**CER**) trên tập câu lệnh tiếng Việt pha thuật ngữ tiếng Anh (ví dụ *"bật đèn học và đặt Pomodoro"*).
- **Tool Calling Accuracy:** Tỷ lệ sinh đúng tên tool và tham số JSON trên bộ 50–100 câu lệnh kiểm thử chuẩn (bao gồm câu bẫy Prompt Injection).
- **RAG Retrieval:** Recall@k và Faithfulness (câu trả lời có bám sát tài liệu trích dẫn hay bịa đặt không).
- **End-to-End Latency:** Đo p50/p95 từng chặng `STT + LLM + Java Tool Exec + TTS`.
