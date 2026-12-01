# HLD — High-Level Design: NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline  
> **Phong cách kiến trúc:** Modular Monolith (Java 21 + Spring Boot 4.1.x) kết hợp Specialized AI Service (Python FastAPI)

---

## 1. Triết lý Kiến trúc (Architecture Philosophy)
1. **Đơn giản có kỷ luật (Disciplined Simplicity):** Không dùng Microservices phân tán, Kafka hay Kubernetes ở MVP. Toàn bộ nghiệp vụ cốt lõi nằm gọn trong một **Java Modular Monolith** có ranh giới module rõ ràng; toàn bộ xử lý AI nằm trong một **Python FastAPI AI Engine**.
2. **Phân tách Trách nhiệm Tuyệt đối:**
   - **Java = Hệ thần kinh & Xương sống (Source of Truth for Business):** AuthN/AuthZ, quản lý thiết bị, điều khiển MQTT, lưu lịch sử hội thoại, Pomodoro, nhắc nhở, tự động hóa, Audit Logs.
   - **Python = Bộ não AI (Stateless/Vector AI Layer):** STT, TTS, xử lý âm thanh, LLM inference, Vision/OCR, Embeddings, RAG retrieval, AI evaluation.
3. **Zero Trust đối với AI Output:** LLM có thể nhầm hoặc bị Prompt Injection. Mọi Tool Call từ Python chỉ là **đề xuất (Proposed Tool Call)** — Java luôn kiểm tra lại quyền và tham số trước khi thực thi.

---

## 2. Sơ đồ Thành phần Mức Cao

```mermaid
flowchart TB
    subgraph Edge["Clients & Edge Devices"]
        W["Web App (React + Vite + TS)"]
        M["Mobile App (Flutter + Riverpod)"]
        R["ESP32-S3 Robot / Robot Simulator"]
        I["IoT Nodes / IoT Simulator"]
    end

    subgraph EdgeProxy["Reverse Proxy / TLS Termination"]
        NX["Nginx (HTTPS / WSS)"]
    end

    subgraph Backend["apps/backend — Java 21 Spring Boot 4.1.x"]
        API["REST Controllers (/api/v1)"]
        WS["WebSocket Gateway (/ws)"]
        SEC["Spring Security (JWT + RBAC)"]
        MOD["Business Modules<br/>(auth, user, robot, iot, conversation,<br/>learning, automation, notification)"]
        INT["Integration Layer<br/>(HTTP Client → Python, Spring Integration MQTT)"]
        SCH["Spring Scheduler (Pomodoro & Reminders)"]
    end

    subgraph AI["apps/ai-engine — Python FastAPI"]
        IAPI["Internal API (/internal/v1 + WS)"]
        ORCH["AI Orchestrator & Memory"]
        SP["Speech (STT / TTS)"]
        VR["Vision / OCR / RAG"]
        PROV["AI Provider Adapters (Mock / Cloud / Local)"]
    end

    subgraph Data["Data & Messaging"]
        PG[("PostgreSQL 16 + pgvector<br/>schema: core | schema: ai")]
        MQ["Mosquitto MQTT/TLS Broker"]
        RD[("Redis (Optional Cache)")]
    end

    W & M -->|"HTTPS + WSS"| NX --> API & WS
    R -->|"WSS (Audio/Control)"| NX
    API & WS --> SEC --> MOD
    MOD --> SCH
    MOD <-->|"JPA / Flyway (nova_core_app)"| PG
    MOD <-->|"Optional"| RD
    MOD --> INT
    INT <-->|"Internal HTTP + WS (Service Auth)"| IAPI
    IAPI --> ORCH --> SP & VR
    SP & VR --> PROV
    VR <-->|"SQLAlchemy / Alembic (nova_ai_app)"| PG
    INT <-->|"MQTT/TLS"| MQ
    MQ <-->|"MQTT/TLS"| R & I
```

---

## 3. Chiến lược Tích hợp Java ↔ Python

### 3.1. Kênh giao tiếp
- **Internal REST `/internal/v1/...`:** Dùng cho STT (upload/base64 đoạn audio ngắn Phase A), LLM turn orchestration, RAG ingest/query, Vision/OCR.
- **Internal WebSocket `/internal/v1/ws/audio`:** Dùng ở Phase B cho streaming audio thời gian thực độ trễ thấp giữa Spring Boot Gateway và Python Speech Pipeline.

### 3.2. Độ tin cậy: Timeout, Retry, Idempotency & Cancellation
| Cơ chế | Quy định thiết kế |
| :--- | :--- |
| **Request Tracing** | Mọi request đi qua Gateway đều được gán `X-Request-Id` (UUIDv7/v4) và truyền xuyên suốt từ Java → Python → Log → MQTT `correlationId`. |
| **Idempotency** | Các thao tác ghi hoặc ra lệnh IoT mang header `X-Idempotency-Key` hoặc `commandId`. Retry không được bật đèn 2 lần hay tạo 2 Pomodoro trùng nhau. |
| **Timeout Budget** | HTTP client Java → Python có connect timeout ngắn (2s) và read timeout theo từng loại tác vụ: STT (10s), LLM Turn (20s), TTS (10s), RAG Ingest (60s async). |
| **Retry Policy** | Chỉ retry với lỗi mạng tạm thời (`502/503/Timeout`) trên các endpoint idempotent hoặc read-only; **KHÔNG tự động retry** lệnh điều khiển IoT khi chưa rõ trạng thái ACK mà phải đánh dấu `UNKNOWN/TIMEOUT`. |
| **Cancellation** | Khi người dùng hủy phiên nói (hoặc barge-in ở Phase B), Java đóng/gửi tín hiệu cancel tới Python để dừng sinh TTS/LLM, tiết kiệm token và CPU. |
| **Error Propagation** | Python trả lỗi theo chuẩn **RFC 9457 Problem Details**. Java map lỗi nội bộ thành thông báo an toàn cho client (không rò rỉ stack trace hay prompt nội bộ). |

---

## 4. Giám sát Hệ thống (Observability)
- **Health & Metrics:** Dùng `Spring Boot Actuator` (`/actuator/health`, `/actuator/metrics`, `/actuator/prometheus`) và endpoint `/internal/v1/health` bên Python.
- **Structured Logging:** Log định dạng JSON gồm `timestamp`, `level`, `service`, `requestId`, `tenantId` (ẩn danh PII), `latencyMs`.
- **Auditability:** Mọi lệnh thay đổi trạng thái IoT và quyền truy cập đều được lưu vĩnh viễn ở bảng `core.audit_logs`.
