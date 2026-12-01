# ADR-006: Lựa chọn Python Runtime & Profile CPU/GPU cho AI Engine

## Status
Accepted (2026-12-01)

## Context
Máy phát triển hiện tại có `Python 3.13.5` và chưa xác nhận sự tồn tại của GPU NVIDIA/CUDA (`nvidia-smi` không khả dụng). Hệ sinh thái AI/Speech/Vision (`PyTorch`, `Transformers`, `faster-whisper`, `CTranslate2`, `ONNX Runtime`, `OpenCV`, `NumPy`) thường có độ trễ phát hành binary wheels và tương thích C++ extension với Python 3.13 mới.

## Decision
- Giữ nguyên `Python 3.13.5` trên máy host (không tự ý gỡ hoặc sửa `PATH` hệ thống).
- Đề xuất **Python 3.12** làm baseline tiêu chuẩn trong virtualenv/Docker container cho `apps/ai-engine`, dùng dependency lockfile (`uv.lock` hoặc `requirements.lock`).
- Thiết kế hai profile cài đặt: **CPU-only** (mặc định cho dev/CI) và **GPU/CUDA** (tùy chọn khi triển khai trên máy có card NVIDIA).

## Alternatives
1. **Dùng trực tiếp Python 3.13.5 của host cho toàn bộ AI stack:** Nguy cơ gặp lỗi `No matching distribution found` hoặc build từ source C++ với `ctranslate2` / `onnxruntime` / CUDA wheels.

## Rationale
Python 3.12 có độ trưởng thành cao nhất cho các thư viện AI biên dịch C++/CUDA, giảm thiểu lỗi cài đặt môi trường cho lập trình viên mới.

## Consequences
- **Tích cực:** Build Docker và môi trường dev ổn định, tránh kẹt dependency ở Phase 3.
- **Tiêu cực:** Cần kiểm tra và chốt phiên bản Python 3.12 trong container/pyenv ở Phase 1.

## References
- [AI Engineering](../05-engineering/ai-engineering.md)
- [Dependency Compatibility & Open Decisions](../05-engineering/dependency-compatibility-and-open-decisions.md)
