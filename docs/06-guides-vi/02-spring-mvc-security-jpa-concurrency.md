# Giáo trình 02: Spring MVC, Spring Security (JWT/RBAC), JPA/Hibernate, Transactions & Java Concurrency

> **Trạng thái áp dụng trong NOVA:** Tài liệu giáo trình lý thuyết phục vụ Phase 0–2. Các đoạn mã minh họa là ví dụ thiết kế, chưa được tạo thành file source code.

---

## 1. Spring MVC (Xây dựng REST API)

### Nguyên lý hoạt động
Mọi HTTP Request vào `apps/backend` đều đi qua **`DispatcherServlet`** (Front Controller):
1. `DispatcherServlet` hỏi `HandlerMapping` xem URL `/api/v1/devices` ánh xạ tới `@RestController` nào.
2. `SecurityFilterChain` (Spring Security) kiểm tra JWT trước khi vào Controller.
3. Jackson chuyển JSON Request Body thành DTO (`Java Record`), chạy **Bean Validation** (`@NotBlank`, `@Min`, `@Max`).
4. Controller gọi Service thực thi nghiệp vụ, trả DTO kết quả hoặc ném Exception để `@RestControllerAdvice` chuyển thành **RFC 9457 `ProblemDetail`**.

---

## 2. Spring Security, JWT & RBAC

```mermaid
flowchart LR
    Req["HTTP Request + Bearer JWT"] --> Filter["JwtAuthenticationFilter"]
    Filter -->|"Token hợp lệ?"| Ctx["Lưu Authentication vào SecurityContext"]
    Ctx --> AuthZ["@PreAuthorize / RBAC + Tenant Ownership Check"]
    AuthZ --> Ctrl["Controller / Service"]
```

- **JWT (JSON Web Token):** Gồm 3 phần `Header.Payload.Signature` ngăn cách bởi dấu chấm. Payload chứa `sub` (`userId`), `tenantId`, `roles`, `exp`. Server không cần lưu session trạng thái trên RAM (stateless) mà chỉ cần xác minh chữ ký.
- **RBAC (Role-Based Access Control):** Phân quyền theo vai trò (`ROLE_USER`, `ROLE_ADMIN`). Trong NOVA, ngoài RBAC còn có **Ownership Check**: User A không bao giờ được bật đèn của User B dù cùng có `ROLE_USER`.

---

## 3. JPA, Hibernate & Database Transactions

### JPA vs Hibernate
- **JPA (Jakarta Persistence):** Bộ chuẩn giao diện (interface/annotations như `@Entity`, `@Table`, `@ManyToOne`).
- **Hibernate:** Thư viện triển khai (ORM engine) biến object Java thành câu lệnh SQL PostgreSQL.
- **Spring Data JPA:** Lớp tiện ích sinh sẵn CRUD và query từ tên hàm (ví dụ `findByIdAndTenantId(UUID id, UUID tenantId)`).

### `@Transactional` & ACID
Một giao dịch (Transaction) đảm bảo 4 tính chất **ACID** (Atomicity, Consistency, Isolation, Durability). Khi đặt `@Transactional` trên hàm Service:
- Ví dụ khi nhận lệnh bật đèn: ghi `iot_command_logs` và cập nhật trạng thái `PENDING` cùng lúc; nếu bước nào ném RuntimeException, Hibernate **rollback** toàn bộ để không bị dữ liệu nửa vời.
- **Lưu ý cực quan trọng:** Không giữ `@Transactional` mở trong lúc gọi mạng chậm (như gọi HTTP sang Python AI Engine hoặc chờ MQTT ACK) vì sẽ chiếm giữ Database Connection Pool gây nghẽn toàn hệ thống!

---

## 4. Java Concurrency & Virtual Threads (Java 21)
- **Thread truyền thống (Platform Thread):** Mỗi thread ánh xạ 1-1 với OS Thread (~1MB stack), chỉ mở được vài nghìn thread. Khi chờ AI Engine trả lời 2 giây hoặc giữ kết nối WebSocket, thread bị block lãng phí.
- **Virtual Threads (Project Loom trên Java 21):** Nhẹ gấp hàng trăm lần, do JVM lập lịch. Khi Virtual Thread chờ HTTP sang Python AI Engine hoặc chờ I/O database, JVM tự nhường OS Thread cho request khác → Spring Boot 4.1.x xử lý đồng thời rất nhiều kết nối WebSocket Robot & Client mà không tốn RAM.
- **Race Condition trong IoT:** Nếu Web và Robot cùng gửi lệnh vào 1 thiết bị trong tích tắc, dùng `X-Idempotency-Key` (unique constraint DB) và hàng đợi/versioning (`@Version` Optimistic Locking) để tránh ghi đè trạng thái sai.

---

## 5. Lỗi thường gặp & Nguồn tham khảo
- **N+1 Query Problem:** Load danh sách 20 cuộc hội thoại rồi vòng lặp load từng message gây 21 câu SQL. Khắc phục bằng `JOIN FETCH` hoặc DTO projection.
- **Nguồn tham khảo:** [Spring Security Reference](https://docs.spring.io/spring-security/reference/), [Spring Data JPA Docs](https://docs.spring.io/spring-data/jpa/reference/), [Java 21 Virtual Threads JEP 444](https://openjdk.org/jeps/444).
