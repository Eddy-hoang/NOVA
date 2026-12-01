# Local AI Hardware Assessment — Đánh giá Năng lực Chạy AI Cục bộ

> **Dựa trên dữ liệu đo thực tế ngày 2026-12-01** từ máy phát triển hiện tại.

---

## 1. Cấu hình Phần cứng Hiện có
- **CPU:** 13th Gen Intel Core i5-13420H (8 nhân, 12 luồng, hỗ trợ AVX2).
- **RAM:** 15.68 GB vật lý (**lúc audit chỉ còn ~0.94 GB trống** do các ứng dụng đang mở).
- **GPU:** Intel UHD Graphics tích hợp — **Không có GPU NVIDIA rời, không có CUDA**.

---

## 2. Khả năng Chạy Từng Tác vụ AI trên Máy Hiện tại

| Tác vụ AI | Khả năng chạy Local (CPU-Only) | Mức RAM ước tính | Đánh giá & Khuyến nghị cho NOVA |
| :--- | :--- | :---: | :--- |
| **`MockAIProvider`** | Chạy tức thì trên mọi máy | < 50 MB | **Mặc định khi dev & chạy CI** |
| **Local STT (`faster-whisper` `tiny`/`base` `int8`)** | Chạy nhanh trên i5-13420H (~0.3–0.8s cho câu 5s) | ~400–800 MB | **Khả thi tốt** ở chế độ CPU-only |
| **Local STT (`faster-whisper` `small` `int8`)** | Chạy khá trên i5-13420H (~1–2s cho câu 5s) | ~1.0–1.5 GB | **Khuyến nghị thử nghiệm** cho tiếng Việt offline |
| **Local STT (`medium` / `large-v3`)** | Chậm trên CPU (~5–15s+) | 3–6 GB | Không khuyến nghị cho Voice realtime nếu không có GPU |
| **Local TTS (`Piper TTS`)** | Rất nhẹ và nhanh trên CPU | ~200–400 MB | Khả thi tốt; cần đánh giá độ tự nhiên tiếng Việt ở Phase 3 |
| **Local LLM (Ollama 7B–8B Q4)** | Chậm (~5–12 token/s trên CPU) và chiếm 5–6 GB RAM | 5–7 GB | **Cẩn thận tràn RAM** nếu chạy cùng lúc Windows + Docker + Spring Boot + IDE (16 GB tổng). |
| **Local Embedding (`bge-m3` / `e5-base`)** | Chạy ổn trên CPU cho tài liệu học tập cá nhân | ~1–2 GB | Khả thi cho Phase 8 |

---

## 3. Chiến lược Tài nguyên RAM (16 GB Budget)
Khi chạy đồng thời Docker Desktop (WSL2 + PostgreSQL + Mosquitto), Spring Boot JVM, IDE và trình duyệt, tổng RAM tiêu thụ dễ đạt **11–13 GB**. Vì vậy:
1. **Giai đoạn MVP (Phase 2–5):** Sử dụng **`MockAIProvider`** hoặc **`CloudAIProvider`** cho LLM + TTS; chỉ chạy Local Whisper (`tiny`/`small`) khi cần test offline.
2. Cấu hình giới hạn RAM cho WSL2 (`.wslconfig`, ví dụ `memory=4GB`) để Docker không chiếm hết bộ nhớ máy Windows.
