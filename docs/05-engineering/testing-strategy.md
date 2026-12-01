# Testing Strategy — Chiến lược Kiểm thử Đa tầng NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline

---

## 1. Tháp Kiểm thử (Testing Pyramid)

```mermaid
flowchart TB
    E2E["E2E & HIL Tests<br/>Playwright (Web) + Simulators + ESP32-S3 HIL"]
    INT["Integration & Contract Tests<br/>Testcontainers (PG + Mosquitto) + OpenAPI Contract"]
    UNIT["Unit Tests (Nhanh, Chạy mỗi lần commit)<br/>JUnit 5 + Mockito (Java) | Pytest MockAI (Python) | Vitest (Web)"]

    E2E --> INT --> UNIT
```

---

## 2. Phạm vi Kiểm thử theo Từng Thành phần

| Thành phần | Công cụ | Chiến lược & Trường hợp bắt buộc |
| :--- | :--- | :--- |
| **Java Backend (`apps/backend`)** | **JUnit 5, Mockito, Spring Boot Test, Testcontainers** | - **Unit Test:** Kiểm tra logic `PomodoroService`, `AiToolValidationService` (allowlist, ownership, bean validation).<br/>- **Integration Test (Testcontainers):** Dùng container thật **PostgreSQL 16 + pgvector** và **Mosquitto** qua Spring Boot Service Connections để test Flyway migration, RBAC/IDOR (user A không đụng được device user B), gửi lệnh MQTT và nhận ACK.<br/>- **Security Negative Test:** Kiểm tra kết nối bằng `nova_core_app` bị PostgreSQL từ chối nếu cố query schema `ai`. |
| **Python AI Engine (`apps/ai-engine`)** | **Pytest, httpx (TestClient)** | - Luôn chạy với `MockAIProvider` trong CI (không gọi API trả phí).<br/>- Test phân tích JSON Tool Calling, kiểm tra Prompt Injection defense, test RFC 9457 error formatting, test Alembic migration trên schema `ai`. |
| **Hợp đồng Giao tiếp (Contract Testing)** | **OpenAPI Validator + JSON Schema** | - Kiểm tra payload thực tế Java gửi sang Python và nhận về khớp 100% với `internal-ai-api.v1.yaml`.<br/>- Kiểm tra payload Simulator phát qua MQTT khớp `packages/protocol-specs/*.schema.json`. |
| **Web Frontend (`apps/web`)** | **Vitest, React Testing Library, Playwright** | - Component test cho UI trạng thái Pomodoro, bảng thiết bị IoT.<br/>- Playwright E2E test luồng đăng nhập → bật đèn (qua IoT Simulator) → xem đồng bộ trạng thái. |
| **Mobile (`apps/mobile`)** | **Flutter Test (`flutter_test`)** | - Unit test cho Riverpod providers & API client; widget test cho màn hình chính. |
| **Embedded (`firmware/robot`)** | **ESP-IDF Unity Test + Hardware-in-the-Loop (HIL)** | - Unit test parser audio frame trên host/target; test ổn định kết nối Wi-Fi/WSS/MQTT và đo dòng thực tế trên board ESP32-S3. |
