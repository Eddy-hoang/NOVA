# ADR-001: Thay đổi Technology Stack — Loại bỏ Next.js, Chọn React + Vite + Java Spring Boot + Python FastAPI

## Status
Accepted (2026-12-01)

## Context
Dự án NOVA AIoT ban đầu cân nhắc dùng Next.js kiêm một phần backend cùng Python FastAPI. Tuy nhiên, định hướng mới chuyển sang phát triển theo chuẩn **Enterprise Application** (chú trọng kiến trúc phần mềm Java, bảo mật, quản lý nghiệp vụ phức tạp) kết hợp AI chuyên sâu và Embedded IoT. Phần lớn giao diện Web của NOVA là dashboard sau đăng nhập (chat realtime, trạng thái thiết bị IoT, Pomodoro, Digital Twin 3D), không đặt nặng SEO hay Server-Side Rendering (SSR).

## Decision
- **Loại bỏ Next.js** khỏi toàn bộ stack dự án.
- Sử dụng **React + Vite + TypeScript + Tailwind CSS + shadcn/ui** làm Web Frontend SPA thuần túy.
- Sử dụng **Java 21 LTS + Spring Boot** làm Business Backend chính.
- Giữ **Python FastAPI** làm AI Engine chuyên biệt (Option B).
- Giữ **Flutter** cho Mobile App và **ESP-IDF + C/C++** cho ESP32-S3.

## Alternatives
1. **Spring Boot + Thymeleaf:** Đơn giản hơn về triển khai nhưng hạn chế với dashboard tương tác cao, chat realtime, animation và Three.js Digital Twin.
2. **Next.js + Spring Boot + FastAPI:** Dư thừa lớp BFF của Next.js, tăng gánh nặng vận hành trong khi React + Vite đủ gọn và tách biệt hoàn toàn với backend Java.

## Rationale
- Tách sạch Frontend (SPA) và Backend (REST/OpenAPI + WSS), cho phép React Web và Flutter Mobile dùng chung một bộ API `/api/v1` của Spring Boot.
- Kết hợp đúng thế mạnh: Java cho nghiệp vụ Enterprise/IoT, Python cho AI/Speech/Vision/RAG.

## Consequences
- **Tích cực:** Kiến trúc rõ vai trò, dễ kiểm thử độc lập, bao phủ cả 3 lĩnh vực Java SE/EE, AI Engineering và Embedded IoT.
- **Tiêu cực:** Vận hành đồng thời 2 dịch vụ backend (Java + Python) đòi hỏi hợp đồng API (`/internal/v1`) và Docker Compose chuẩn chỉnh ngay từ đầu.

## References
- [HLD — High-Level Design](../02-architecture/HLD.md)
- [ADR-003: Phân tách trách nhiệm Java và Python](ADR-003-java-python-boundary.md)
