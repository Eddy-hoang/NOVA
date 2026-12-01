# C4 Architecture Diagrams — NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline (Mermaid C4 Architecture)

---

## Level 1: System Context Diagram (Ngữ cảnh Hệ thống)

```mermaid
flowchart TB
    User["Người dùng (Sinh viên / Gia đình)<br/>Điều khiển qua Giọng nói, Web & Mobile"]
    Admin["Quản trị viên Hệ thống<br/>Giám sát vận hành & phân quyền"]

    NOVA["<b>Hệ thống NOVA AIoT</b><br/>Robot Đồng hành + Trợ lý Học tập + Smart Hub"]

    CloudAI["Cloud AI Providers (Tùy chọn)<br/>OpenAI / Gemini / Speech APIs"]
    Hardware["Phần cứng Vật lý<br/>ESP32-S3 Robot & Thiết bị IoT"]

    User <-->|"Giọng nói, Giao diện Web/Mobile"| NOVA
    Admin -->|"Quản trị, Cấu hình, Xem Audit"| NOVA
    NOVA <-->|"HTTPS API (khi bật Cloud Profile)"| CloudAI
    NOVA <-->|"WSS / MQTT/TLS"| Hardware
```

---

## Level 2: Container Diagram (Kiến trúc các Container)

```mermaid
flowchart TB
    User["Người dùng"]

    subgraph Clients["Client Applications"]
        Web["<b>Web Dashboard</b><br/>React + Vite + TypeScript<br/>Tailwind + shadcn/ui + Three.js"]
        Mobile["<b>Mobile App</b><br/>Flutter + Dart + Riverpod"]
        Robot["<b>Robot Firmware / Simulator</b><br/>ESP32-S3 (ESP-IDF + LVGL)<br/>hoặc Python Robot Simulator"]
        IoT["<b>IoT Nodes / Simulator</b><br/>Đèn học, Cảm biến, Relay"]
    end

    subgraph Server["Docker Compose Stack"]
        Nginx["<b>Nginx Reverse Proxy</b><br/>HTTPS & WSS Termination"]
        Java["<b>Business Backend</b><br/>Java 21 + Spring Boot 4.1.x<br/>Modular Monolith"]
        Python["<b>AI Engine</b><br/>Python + FastAPI<br/>STT, TTS, LLM, RAG, Vision"]
        Mosquitto["<b>Mosquitto Broker</b><br/>MQTT/TLS v3.1.1 / v5"]
        PG[("<b>PostgreSQL 16 + pgvector</b><br/>schema: core (Java)<br/>schema: ai (Python)")]
        Redis[("<b>Redis (Optional)</b><br/>Cache / Rate Limiter")]
    end

    User --> Web & Mobile & Robot
    Web & Mobile -->|"HTTPS / WSS"| Nginx
    Robot -->|"WSS (Audio)"| Nginx
    Nginx --> Java
    Java <-->|"JPA / JDBC (nova_core_app)"| PG
    Java <-->|"Optional"| Redis
    Java <-->|"Internal HTTP /internal/v1 + WS"| Python
    Python <-->|"SQLAlchemy (nova_ai_app)"| PG
    Java <-->|"MQTT/TLS"| Mosquitto
    Mosquitto <-->|"MQTT/TLS"| Robot & IoT
```

---

## Level 3: Component Diagram — Java Business Backend (`apps/backend`)

```mermaid
flowchart LR
    subgraph Gateway["Web & Realtime Layer"]
        AuthCtrl["AuthController"]
        DeviceCtrl["DeviceController"]
        LearnCtrl["LearningController"]
        WsHandler["WebSocketGatewayHandler"]
        SecFilter["JwtSecurityFilter & RBAC"]
    end

    subgraph Domain["Core Domain Services"]
        AuthSvc["AuthService"]
        RobotSvc["RobotService"]
        IotSvc["IotCommandService"]
        ConvSvc["ConversationTurnService"]
        LearnSvc["Pomodoro & ReminderService"]
        AuditSvc["AuditLogService"]
    end

    subgraph Integration["Integration & Persistence"]
        ToolGuard["AiToolValidationService"]
        AiClient["AiEngineHttpClient"]
        MqttOut["MqttCommandGateway"]
        MqttIn["MqttAckInboundHandler"]
        JpaRepos["Spring Data JPA Repositories"]
    end

    SecFilter --> AuthCtrl & DeviceCtrl & LearnCtrl & WsHandler
    AuthCtrl --> AuthSvc
    DeviceCtrl --> IotSvc
    LearnCtrl --> LearnSvc
    WsHandler --> ConvSvc & RobotSvc
    ConvSvc --> AiClient
    ConvSvc --> ToolGuard
    ToolGuard --> IotSvc & LearnSvc & AuditSvc
    IotSvc --> MqttOut & AuditSvc & JpaRepos
    MqttIn --> IotSvc
    AuthSvc & RobotSvc & ConvSvc & LearnSvc --> JpaRepos
```

---

## Level 3: Component Diagram — Python AI Engine (`apps/ai-engine`)

```mermaid
flowchart LR
    subgraph API["FastAPI Router Layer (/internal/v1)"]
        AuthMW["ServiceAuthMiddleware<br/>& RequestIdContext"]
        SpeechAPI["SpeechRouter<br/>(/stt, /tts)"]
        OrchAPI["OrchestratorRouter<br/>(/turn)"]
        RagAPI["RagRouter<br/>(/documents, /query)"]
        VisionAPI["VisionRouter<br/>(/analyze)"]
    end

    subgraph CoreAI["AI Core Pipelines"]
        SpeechPipe["AudioPreprocess & SpeechService"]
        TurnOrch["TurnOrchestrator<br/>(Prompt + Tool Proposal)"]
        RagPipe["Chunker + PgVectorRetriever"]
        MemPipe["MemorySummarizer"]
    end

    subgraph Providers["Provider Abstraction"]
        Factory["AIProviderFactory"]
        Mock["MockAIProvider"]
        Cloud["CloudProvider (OpenAI/Gemini)"]
        Local["LocalProvider (Whisper/Piper/Local LLM)"]
    end

    AuthMW --> SpeechAPI & OrchAPI & RagAPI & VisionAPI
    SpeechAPI --> SpeechPipe --> Factory
    OrchAPI --> TurnOrch --> MemPipe & RagPipe & Factory
    RagAPI --> RagPipe --> Factory
    Factory --> Mock & Cloud & Local
```
