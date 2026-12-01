# NOVA AIoT — Java Business Backend (`apps/backend`)

> **Trạng thái hiện tại:** **M2.2 Minimal Skeleton (Chưa biên dịch — bị chặn do máy chưa cài JDK 21 Temurin và Docker Desktop chưa chạy).**

## Cấu trúc hiện có
- [pom.xml](pom.xml): Cấu hình Java 21 + Spring Boot 4.1.x BOM (`Spring MVC`, `Security`, `Data JPA`, `Flyway`, `PostgreSQL`, `WebSocket`, `Actuator`, `Testcontainers`).
- [application.yml](src/main/resources/application.yml): Cấu hình profile `dev`, `test`, `prod`, bật Java 21 Virtual Threads và tách user `nova_core_app` (runtime) vs `nova_core_migrator` (Flyway).
- [V1__init_phase2_core_tables.sql](src/main/resources/db/migration/V1__init_phase2_core_tables.sql): Flyway migration khởi tạo 13 bảng Phase 2 trong schema `core`.
- [V2__enforce_iot_tenant_foreign_keys.sql](src/main/resources/db/migration/V2__enforce_iot_tenant_foreign_keys.sql): Ràng buộc cặp tenant/thiết bị cho lệnh và telemetry. Flyway chạy V1 rồi V2 trên database mới, hoặc V2 trên database đã có V1. Nếu dữ liệu cũ lệch tenant, V2 thất bại và rollback trong transaction PostgreSQL. Cần đối chiếu chủ sở hữu để sửa dữ liệu trước khi chạy lại. Khi đã áp dụng, mọi thay đổi constraint tiếp theo phải qua migration mới.
- `com.nova.NovaApplication` & `com.nova.common.GlobalExceptionHandler` (chuẩn RFC 9457 `ProblemDetail`).

## Các bước tiếp theo ngay khi có JDK 21 + Docker
1. Khởi tạo Maven Wrapper (hoặc chạy `mvn -N wrapper:wrapper` nếu đã cài Maven; hoặc tải `mvnw` chuẩn) trong `apps/backend/`.
2. Chạy `.\mvnw.cmd test-compile` để xác minh Spring Boot 4.1.x BOM và bổ sung artifact MQTT client tương thích (`M2.6`).
3. Triển khai tuần tự từng slice `M2.3` (Auth JWT/RBAC) → `M2.4` (Robot) → `M2.6` (IoT + MQTT).
