# ADR-004: Phân tách Quyền Sở hữu Schema & Database Roles trên PostgreSQL

## Status
Accepted (2026-12-01)

## Context
Cả Java và Python đều cần lưu trữ dữ liệu trên PostgreSQL (kèm `pgvector` cho AI). Nếu để cả hai cùng kết nối bằng tài khoản `postgres` superuser vào chung schema `public`, rủi ro ghi đè dữ liệu hoặc xung đột migration (Flyway vs Alembic) là rất cao.

## Decision
Dùng chung một cụm PostgreSQL 16 + `pgvector`, tách cứng 2 schema và 4 database roles tối thiểu quyền:
- Schema `core`: thuộc **Java + Flyway** (`nova_core_migrator` cho migration, `nova_core_app` cho runtime).
- Schema `ai`: thuộc **Python + SQLAlchemy + Alembic** (`nova_ai_migrator` cho migration, `nova_ai_app` cho runtime).
- Cấm dùng `superuser` ở runtime; cấm tạo Foreign Key xuyên schema; cấm truy cập chéo bảng. Dữ liệu cần thiết được truyền qua `/internal/v1/...`.

## Alternatives
1. **Chạy 2 PostgreSQL instance riêng biệt:** Tốn RAM hơn trên máy phát triển cá nhân, tăng độ phức tạp backup đồng thời không cần thiết cho MVP.
2. **Dùng chung 1 schema `public`:** Gây xung đột công cụ migration và vi phạm nguyên tắc đóng gói dịch vụ.

## Rationale
Tách schema + tách role cấp PostgreSQL đạt được sự cô lập tương đương 2 database logic trong khi chỉ tốn tài nguyên của 1 container PostgreSQL.

## Consequences
- **Tích cực:** Đảm bảo an toàn dữ liệu tuyệt đối giữa 2 backend; dễ tách thành 2 server vật lý trong tương lai nếu muốn.
- **Tiêu cực:** Xóa tài liệu/tenant đòi hỏi cơ chế Deletion Propagation từ Java gọi sang Internal API của Python.

## References
- [Database Design](../03-contracts/database-design.md)
