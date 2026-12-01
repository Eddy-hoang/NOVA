# UML & Sequence Diagrams — NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline

---

## 1. Luồng E2E Chuẩn: *"NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"* (Voice Phase A — Push-to-Talk)

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng
    participant Robot as ESP32-S3 Robot<br/>(hoặc Robot Simulator)
    participant JavaGW as Spring Boot<br/>WebSocket/REST Gateway
    participant PythonAI as Python FastAPI<br/>AI Engine
    participant JavaBiz as Spring Boot<br/>ToolGuard + IoT + Learning
    participant MQTT as Mosquitto Broker
    participant Lamp as Đèn học IoT<br/>(hoặc IoT Simulator)
    participant Clients as Web & Mobile Apps

    User->>Robot: Nhấn nút PTT & nói: "NOVA ơi, bật đèn học và đặt Pomodoro 25 phút"
    Robot->>JavaGW: WSS Audio Frames (PCM 16kHz + sessionId)
    JavaGW->>JavaGW: Xác thực Device Token, tạo requestId & lưu session
    JavaGW->>PythonAI: POST /internal/v1/speech/stt (Audio + X-Request-Id)
    PythonAI-->>JavaGW: 200 OK { text: "NOVA ơi, bật đèn học và đặt Pomodoro 25 phút" }

    JavaGW->>JavaBiz: Lấy danh sách thiết bị & ngữ cảnh thuộc tenantId
    JavaGW->>PythonAI: POST /internal/v1/orchestrator/turn (text + allowedDeviceMetadata)
    PythonAI-->>JavaGW: 200 OK { proposedTools: [iot.control_device(lamp, ON), learning.start_pomodoro(25)] }

    Note over JavaBiz: Python KHÔNG tự chạy lệnh! Java kiểm tra an toàn:
    JavaBiz->>JavaBiz: 1. Validate Allowlist & Schema<br/>2. Check Device Ownership (tenantId)<br/>3. Check Rate Limit
    JavaBiz->>MQTT: Publish nova/{tenantId}/devices/{lampId}/command (QoS 1, commandId)
    MQTT->>Lamp: Chuyển tiếp lệnh bật đèn
    Lamp-->>MQTT: Publish .../ack { commandId, status: "SUCCESS", state: "ON" }
    MQTT-->>JavaBiz: Spring Integration MQTT nhận ACK
    JavaBiz->>JavaBiz: Tạo Pomodoro 25 phút trong PostgreSQL (schema core) + Ghi Audit Log

    JavaBiz->>Clients: Đẩy sự kiện WSS (Lamp=ON, Pomodoro=RUNNING 25:00)
    JavaGW->>PythonAI: POST /internal/v1/speech/tts (Nội dung xác nhận theo kết quả thực tế)
    PythonAI-->>JavaGW: Audio TTS ("Đã bật đèn học và bắt đầu Pomodoro 25 phút")
    JavaGW-->>Robot: Trả audio TTS + lệnh cập nhật màn hình LVGL
    Robot-->>User: Phát giọng nói & hiển thị đồng hồ 25:00
```

---

## 2. Luồng Đăng nhập JWT & Ghép nối Robot (Auth & Provisioning)

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng
    participant Web as React Web / Flutter App
    participant Java as Spring Boot (Auth & Robot)
    participant DB as PostgreSQL (schema: core)
    participant Robot as ESP32-S3 Robot

    User->>Web: Nhập email & mật khẩu
    Web->>Java: POST /api/v1/auth/login
    Java->>DB: Kiểm tra user & password hash
    DB-->>Java: User + Roles + TenantId
    Java-->>Web: 200 OK (Access JWT + Refresh Token)

    User->>Web: Yêu cầu mã ghép nối Robot mới
    Web->>Java: POST /api/v1/robots/pairing-tokens (Bearer JWT)
    Java->>DB: Lưu pairing_token (TTL 10 phút, dùng 1 lần)
    Java-->>Web: 201 Created { pairingCode, expiresAt }

    User->>Robot: Nhập pairingCode qua Wi-Fi Captive Portal / BLE
    Robot->>Java: POST /api/v1/robots/provision { hardwareUid, pairingCode }
    Java->>DB: Verify pairingCode, gán tenantId, sinh deviceSecret
    Java-->>Robot: 200 OK { robotId, deviceToken, mqttBrokerConfig }
```

---

## 3. Luồng Nạp tài liệu & Hỏi đáp RAG (Phase 8)

```mermaid
sequenceDiagram
    autonumber
    actor User as Sinh viên
    participant Web as React Web App
    participant Java as Spring Boot (Learning)
    participant Python as Python AI Engine (RAG)
    participant PG as PostgreSQL<br/>(core & ai schemas)

    User->>Web: Tải lên tài liệu PDF bài giảng
    Web->>Java: POST /api/v1/learning/documents (multipart/form-data)
    Java->>Java: Validate kích thước/MIME, lưu metadata vào core.learning_documents
    Java->>Python: POST /internal/v1/rag/documents (documentId, tenantId, fileStream)
    Python->>Python: Extract text → Chunking → Embedding Vector
    Python->>PG: Lưu vào ai.document_chunks & ai.embeddings (pgvector, role nova_ai_app)
    Python-->>Java: 202 Accepted / 200 OK { chunkCount }
    Java->>PG: Cập nhật status=INDEXED trong core.learning_documents (role nova_core_app)
    Java-->>Web: 201 Created { documentId, status: "INDEXED" }

    User->>Web: Hỏi "Tóm tắt chương FreeRTOS Queue"
    Web->>Java: POST /api/v1/conversations/{id}/messages
    Java->>Python: POST /internal/v1/orchestrator/turn (kèm tenantId)
    Python->>PG: Semantic Search trên ai.embeddings lọc theo tenant_id
    PG-->>Python: Top-k chunks kèm page/citation
    Python-->>Java: Câu trả lời kèm citations[]
    Java-->>Web: Trả kết quả & lưu core.messages
```

---

## 4. State Diagrams — Vòng đời Thiết bị IoT & Phiên Pomodoro

```mermaid
stateDiagram-v2
    [*] --> PROVISIONING
    PROVISIONING --> OFFLINE: Ghép nối hoàn tất
    OFFLINE --> ONLINE: MQTT Connect + State Publish
    ONLINE --> COMMAND_PENDING: Nhận Command từ Java
    COMMAND_PENDING --> ONLINE: Nhận ACK thành công
    COMMAND_PENDING --> COMMAND_TIMEOUT: Quá hạn chờ ACK
    COMMAND_TIMEOUT --> ONLINE: Sync lại trạng thái
    ONLINE --> OFFLINE: Ngắt kết nối / LWT Triggered
```

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> RUNNING: Start Pomodoro
    RUNNING --> PAUSED: User Pause
    PAUSED --> RUNNING: User Resume
    RUNNING --> COMPLETED: Hết giờ (Spring Scheduler)
    RUNNING --> CANCELLED: User Cancel
    PAUSED --> CANCELLED: User Cancel
    COMPLETED --> [*]
    CANCELLED --> [*]
```
