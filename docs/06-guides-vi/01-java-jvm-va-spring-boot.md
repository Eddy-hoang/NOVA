# Giáo trình 01: Java, JVM, OOP, Spring Framework, Spring Boot, IoC & Dependency Injection

> **Trạng thái áp dụng trong NOVA:** Tài liệu giáo trình phục vụ Phase 0–2. Các đoạn mã minh họa dưới đây là **ví dụ thiết kế tham khảo**, mã nguồn `apps/backend` sẽ được khởi tạo ở Phase 2.

---

## 1. Java & JVM (Java Virtual Machine)

### Định nghĩa & Nguyên lý hoạt động
- **Java** là ngôn ngữ lập trình hướng đối tượng (OOP), kiểu tĩnh mạnh (strongly-typed), nổi tiếng với tính ổn định và hệ sinh thái Enterprise.
- **JVM (Java Virtual Machine)** là "máy ảo" thực thi mã Java. Thay vì biên dịch thẳng ra mã máy Windows (`.exe`) hay Linux, trình biên dịch `javac` biên dịch file `.java` thành **Bytecode (`.class`)**. Khi chạy, JVM đọc Bytecode, dùng trình biên dịch **JIT (Just-In-Time)** tối ưu các đoạn code chạy nhiều lần thành mã máy gốc, đồng thời tự động dọn rác bộ nhớ bằng **Garbage Collector (GC)**.

```mermaid
flowchart LR
    Src["Mã nguồn .java"] -->|"javac"| Byte["Bytecode .class"]
    Byte -->|"ClassLoader"| JVM["JVM Memory<br/>Heap (Objects) & Stack (Threads)"]
    JVM -->|"Interpreter + JIT Compiler"| CPU["Mã máy OS (Windows / Linux)"]
```

### Lập trình Hướng đối tượng (OOP) trong NOVA
- **Encapsulation (Đóng gói):** Bảo vệ trạng thái bên trong Entity (ví dụ `PomodoroSession` không cho gán trực tiếp `status = COMPLETED` mà phải đi qua phương thức `complete()`).
- **Abstraction & Polymorphism (Trừu tượng & Đa hình):** Định nghĩa interface `ToolExecutor` để xử lý đồng nhất nhiều loại tool (`IotToolExecutor`, `LearningToolExecutor`) mà không phải viết `if/else` khổng lồ.

---

## 2. Spring Framework, IoC & Dependency Injection (DI)

### Vấn đề nếu không có IoC/DI
Nếu `IotDeviceController` tự khởi tạo `new IotDeviceService(new MqttGateway(new ...))`, toàn bộ code bị gắn chặt (tight coupling), rất khó thay thế bằng mock khi viết unit test.

### IoC (Inversion of Control) & Dependency Injection
- **IoC Container (`ApplicationContext`):** Thay vì bạn tự dùng `new` để tạo các object nghiệp vụ, **Spring** chịu trách nhiệm khởi tạo, kết nối và quản lý vòng đời các object đó (gọi là **Spring Beans**).
- **Dependency Injection (DI):** Spring tự động "tiêm" các dependency vào lớp thông qua Constructor (**Constructor Injection** — chuẩn khuyến nghị vì đảm bảo bất biến `final` và dễ viết Unit Test).

```java
// Ví dụ minh họa thiết kế (Design-Only — chưa tồn tại trong repo ở Phase 0)
@Service
public class IotCommandService {
    private final IotDeviceRepository deviceRepository;
    private final MqttCommandGateway mqttGateway;

    // Spring IoC tự động tiêm 2 bean qua constructor
    public IotCommandService(IotDeviceRepository deviceRepository, MqttCommandGateway mqttGateway) {
        this.deviceRepository = deviceRepository;
        this.mqttGateway = mqttGateway;
    }
}
```

---

## 3. Spring Framework vs Spring Boot
- **Spring Framework:** Bộ lõi mạnh mẽ nhưng đòi hỏi cấu hình thủ công nhiều (DispatcherServlet, Jackson, DataSource, Security).
- **Spring Boot:** Xây dựng trên Spring Framework với triết lý **Convention over Configuration** và **Auto-Configuration** + **Embedded Tomcat** + **BOM (Bill of Materials)**. Chỉ cần khai báo `spring-boot-starter-web` trong `pom.xml`, bạn có ngay REST API server hoàn chỉnh mà không cần tự nối hàng chục file cấu hình.
- **Ứng dụng trong NOVA:** `apps/backend` dự kiến dùng **Java 21 LTS + Spring Boot 4.1.x** làm Modular Monolith quản lý toàn bộ nghiệp vụ.

---

## 4. Lỗi thường gặp & Nguồn tham khảo
- **Lỗi thường gặp:**
  1. *Field Injection (`@Autowired` trên field)*: Khó test unit và dễ che giấu phụ thuộc vòng (Circular Dependency). Luôn dùng Constructor Injection.
  2. *Circular Dependency (`Service A` gọi `Service B` và ngược lại)*: Dấu hiệu cần tách event (`ApplicationEvent`) hoặc thiết kế lại ranh giới module.
- **Nguồn tham khảo chính thức:** [Spring Framework Documentation](https://docs.spring.io/spring-framework/reference/), [Spring Boot Reference](https://docs.spring.io/spring-boot/index.html), [Oracle Java 21 Docs](https://docs.oracle.com/en/java/javase/21/).
