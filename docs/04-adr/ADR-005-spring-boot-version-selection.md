# ADR-005: Lựa chọn Java 21 LTS và Spring Boot 4.1.x (Quản lý qua BOM & Maven Wrapper)

## Status
Accepted (2026-12-01)

## Context
Thời điểm lập kế hoạch (12/2026), nhánh Spring Boot 3.4.x/3.5.x đã kết thúc giai đoạn hỗ trợ mã nguồn mở miễn phí (OSS support). Spring khuyến nghị nâng cấp lên nhánh **Spring Boot 4.x** (dựa trên Spring Framework 7.0). Dự án NOVA AIoT mới khởi tạo hoàn toàn nên cần một baseline hiện đại, còn hỗ trợ bảo mật dài hạn.

## Decision
- Chọn **Java 21 LTS** (khuyến nghị bản phân phối **Eclipse Temurin**), tận dụng tốt Virtual Threads cho I/O mạng và WebSocket/MQTT.
- Chọn **Spring Boot 4.1.x stable** (bản vá ổn định mới nhất tại thời điểm triển khai Phase 2), build bằng **Maven + Maven Wrapper (`mvnw`)**.
- Quản lý toàn bộ phiên bản thư viện (`Spring Security`, `Spring Data JPA`, `Hibernate`, `Spring Integration MQTT`, `Spring WebSocket`, `Flyway`, `PostgreSQL Driver`, `JUnit 5`, `Testcontainers`) qua **Spring Boot BOM**. Không dùng `SNAPSHOT`, `Milestone` hay `RC` trong baseline MVP.
- Nếu ở Phase 2 phát hiện dependency blocker (ví dụ tương thích thư viện thứ 3 như MapStruct hoặc MQTT adapter), ghi nhận và điều chỉnh qua một ADR bổ sung sang phiên bản Spring Boot 4.x ổn định tương ứng.

## Alternatives
1. **Spring Boot 3.4.x / 3.5.x:** Đã hết vòng đời OSS support tính đến 12/2026, không phù hợp cho dự án mới khởi tạo.

## Rationale
Đảm bảo nhận bản vá bảo mật chính thức từ Spring, hỗ trợ native Spring Framework 7, Virtual Threads tối ưu và tương thích sẵn sàng với Spring AI 2.0.x nếu đánh giá ở giai đoạn sau.

## Consequences
- **Tích cực:** Không bị nợ kỹ thuật nâng cấp framework ngay sau khi ra MVP; tương thích HiveMQ MQTT client v3/v5 và Testcontainers Service Connections.
- **Tiêu cực:** Phải chạy bước kiểm tra dependency compatibility thực tế với Maven ở Phase 1/Phase 2 (hiện trên máy host chưa cài JDK 21/Maven).

## References
- [Dependency Compatibility & Open Decisions](../05-engineering/dependency-compatibility-and-open-decisions.md)
