# ADR-002: Chọn Kiến trúc Modular Monolith cho Java Backend (Không Microservices / Kafka / K8s ở MVP)

## Status
Accepted (2026-12-01)

## Context
Một hệ thống AIoT có nhiều domain (Auth, User, Robot, IoT, Conversation, Learning, Automation, Notification). Việc tách ngay thành 7–8 microservices kèm Kafka và Kubernetes sẽ tạo chi phí vận hành, network latency, distributed transaction và debug khổng lồ cho quy mô đồ án/MVP.

## Decision
Thiết kế `apps/backend` theo kiến trúc **Modular Monolith** trong một tiến trình Spring Boot duy nhất, tổ chức package theo **Feature-first Architecture** (`com.nova.<domain>.{controller,service,repository,entity,dto,mapper,event,exception}`). Không dùng Kubernetes hay Kafka trong giai đoạn MVP; chạy bằng Docker Compose.

## Alternatives
1. **Microservices + Kafka + Kubernetes ngay từ đầu:** Quá tải cho đội ngũ nhỏ/cá nhân, dễ thất bại vì độ phức tạp hạ tầng trước khi có sản phẩm chạy được.
2. **Layered Monolith truyền thống (gom chung toàn bộ controllers/services):** Dễ bị rối coupling khi số module tăng lên.

## Rationale
Modular Monolith giữ được ranh giới module sạch sẽ (giao tiếp qua Service Interface và Spring ApplicationEvent) nhưng vẫn deploy 1 file JAR, giao dịch ACID đơn giản trên 1 schema `core`, dễ test bằng Testcontainers.

## Consequences
- **Tích cực:** Tốc độ phát triển nhanh, dễ debug, dễ tách module thành service riêng về sau nếu thực sự cần scale độc lập.
- **Tiêu cực:** Cần kỷ luật review code (kiểm soát qua `AGENTS.md` / ArchUnit về sau) để các module không gọi chéo Repository của nhau.

## References
- [LLD — Low-Level Design](../02-architecture/LLD.md)
- [Development Roadmap](../05-engineering/development-roadmap.md)
