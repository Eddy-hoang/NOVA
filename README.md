# NOVA AIoT — Trợ lý Robot AI, Học tập & Nhà thông minh


**NOVA AIoT** là nền tảng AIoT tích hợp 3 miền sản phẩm trên một hệ sinh thái thống nhất:
1. **AI Companion:** Robot đồng hành để bàn dùng ESP32-S3 có khả năng giao tiếp giọng nói tự nhiên, biểu cảm màn hình LVGL và tương tác cảm xúc.
2. **AI Learning Assistant:** Trợ lý học tập tích hợp Pomodoro, nhắc nhở lịch học, hỏi đáp tài liệu bằng RAG (pgvector) và OCR/Vision hỗ trợ bài tập.
3. **AIoT Smart Hub:** Trung tâm điều khiển thiết bị thông minh qua giọng nói, Web Dashboard và Mobile App sử dụng MQTT/TLS với kiểm soát quyền chặt chẽ.

---

## Kiến trúc tổng thể (Java Business Backend + Python AI Engine)

```mermaid
flowchart LR
    subgraph Clients["Tầng Client & Phần cứng"]
        Web["Web Dashboard<br/>React + Vite + TS + Three.js"]
        Mobile["Mobile App<br/>Flutter + Dart + Riverpod"]
        Robot["ESP32-S3 Robot<br/>ESP-IDF + FreeRTOS + LVGL"]
        IoT["IoT Nodes<br/>Đèn, Cảm biến, Relay"]
    end

    subgraph JavaCore["Java 21 + Spring Boot 4.1.x (Modular Monolith)"]
        GW["REST /api/v1 + WSS Gateway<br/>Spring Security + JWT"]
        Biz["Business Modules<br/>Auth, User, Robot, IoT, Learning,<br/>Conversation, Automation, Audit"]
        MQTT["Spring Integration MQTT<br/>& Scheduler"]
    end

    subgraph PythonAI["Python FastAPI (AI Engine)"]
        Speech["Speech Pipeline<br/>STT / TTS / Audio"]
        Orch["AI Orchestrator<br/>LLM + Tool Proposals + Memory"]
        VR["Vision / OCR / RAG<br/>Embeddings + Evaluation"]
    end

    subgraph Infra["Hạ tầng & Dữ liệu"]
        PGCore[("PostgreSQL schema: core<br/>(Flyway - nova_core_app)")]
        PGAI[("PostgreSQL + pgvector schema: ai<br/>(Alembic - nova_ai_app)")]
        Broker["Mosquitto<br/>MQTT/TLS Broker"]
    end

    Web & Mobile <-->|"HTTPS REST + WSS"| GW
    Robot <-->|"WSS (Audio) / MQTT/TLS"| GW
    GW --> Biz
    Biz <--> PGCore
    Biz <-->|"Internal HTTP /internal/v1 + WS<br/>(Service Auth)"| Orch
    Orch <--> Speech & VR
    VR <--> PGAI
    Biz --> MQTT
    MQTT <-->|"MQTT/TLS"| Broker
    Broker <--> Robot & IoT
```

---

## Technology Stack Chính thức

| Lĩnh vực | Công nghệ đề xuất | Ghi chú |
| :--- | :--- | :--- |
| **Embedded** | ESP32-S3-WROOM-1-N16R8-CAM, ESP-IDF `v5.4.4`, C/C++, FreeRTOS, LVGL | Đã flash & xác minh trên `COM11` (`wifi=1 ws=1`, mic/speaker/ST7789/OV3660+ESP-WHO); hỗ trợ thêm cầu nối ESP32-WROOM-32 IoT |
| **Business Backend** | Java 21 LTS, Spring Boot `4.1.x`, Maven Wrapper | Quản lý version qua Spring Boot BOM; **độc quyền nghiệp vụ & API** (tách biệt hoàn toàn với Web FE) |
| **AI Engine** | Python (`3.12+` venv), FastAPI, AI Provider Adapters | Hỗ trợ Mock / Cloud (`gemini-3.5-flash-lite`) / Local (`faster-whisper`, `piper`) |
| **Web Frontend** | React + Vite + TypeScript + Tailwind CSS + shadcn/ui | SPA tĩnh phục vụ qua Nginx cho IoT Dashboard realtime & 3D; **không dùng Next.js** (tránh dư thừa tầng Node BFF) |
| **Mobile App** | Flutter + Dart + Riverpod | Dùng chung OpenAPI `/api/v1` với Web |
| **Database** | PostgreSQL + `pgvector`, Flyway (`core`), Alembic (`ai`) | Phân tách role & schema tuyệt đối |
| **IoT & Realtime** | Mosquitto (MQTT/TLS), WebSocket (WSS), BLE (Provisioning) | Audio chia 2 pha: Push-to-talk (Phase A) → Streaming (Phase B) |
| **3D & Digital Twin** | Blender, Three.js, WebGL, glTF/GLB | Triển khai ở Phase 9 |
| **Infrastructure & CI** | Docker Compose, Nginx, GitHub Actions | Không dùng Kafka/Kubernetes ở MVP |
| **Testing** | JUnit 5, Mockito, Testcontainers, Pytest, Vitest, Playwright | Simulator-first trước khi gắn phần cứng thật |

---

## Trạng thái Triển khai Hiện tại

| Pha | Nội dung chính | Trạng thái |
| :--- | :--- | :--- |
| **Phase 0 – 1** | Kiến trúc, Hợp đồng OpenAPI 3.1, Hạ tầng Docker (`pgvector`, `Mosquitto`), Khám phá `ESP32-S3` (`COM11`) | Hoàn thành *(Phase 1 ~75%)* |
| **Phase 2** | Business Backend Java Spring Boot (`core` schema, Auth/JWT, MQTT ACK, Audit) + Robot & IoT Simulators | Hoàn thành |
| **Phase 3 & 3.1** | Python AI Engine (FastAPI), Hybrid Voice thật (`Gemini` + `Faster Whisper` + `Piper`), Tool Calling Guardrails & Eval tiếng Việt | Hoàn thành (Real Hybrid Verified) |
| **Phase 4** | Firmware `ESP-IDF v5.4.4` (`firmware/robot/`): Audio, WebSocket, ST7789 LVGL, OV3660 + ESP-WHO | **Đang hoàn thiện** *(đã chạy thực tế trên `COM11`; chờ soak test)* |
| **Phase 5** | Web Dashboard **NOVA Studio** (`apps/web`: React + Vite + TS, Robots/IoT/Chat CRUD & thanh cuộn, WSS realtime) | Hoàn thành (`33/33` Vitest, `0` tsc errors) |
| **Phase 6** | Mobile App (`apps/mobile`: Flutter + Dart + Riverpod, `23/23` tests, APK debug trên AVD Android 35) | Đang hoàn thiện |
| **Phase 7** | AIoT Smart Hub (Rooms, Scenes, Automations, Reminders, Pomodoro + cầu nối ESP32-WROOM-32 Đèn/Quạt thật) | Hoàn thành *(trừ Telemetry Charts & MQTT/TLS prod)* |
| **Phase 8** | RAG (`pgvector`), Consented Memory, Vision/OCR, Tutor/Quiz/Flashcards & Voice Phase B | Nghiệm thu một phần *(Voice Phase B chưa triển khai)* |
| **Phase 9** | 3D Digital Twin (Three.js/GLB), OTA Manifest & Docker Compose Production | Đang hoàn thiện *(chưa chốt `HOLD v1.0`)* |

---

## Danh mục Tài liệu Kỹ thuật & Báo cáo

### 0. Trạng thái, Quy tắc & Báo cáo Các Pha
- [AGENTS.md](AGENTS.md) — Quy tắc bắt buộc cho AI Coding Agents
- [Project Progress Tracker](docs/00-project-status/project-progress.md) — Theo dõi tiến độ toàn vòng đời dự án
- [Phase 0 Completion Report](docs/00-project-status/phase-0-completion-report.md) — Báo cáo hoàn thành & kiểm định Phase 0
- [Phase 3 Completion Report](docs/00-project-status/phase-3-completion-report.md) — Báo cáo tích hợp Java ↔ Python AI Engine (Mock Mode)
- [Phase 3.1 Completion Report](docs/00-project-status/phase-3.1-completion-report.md) — Báo cáo kích hoạt Real AI Providers & Voice E2E
- [Phase 4 Progress & Pre-Flash Safety Gate](docs/00-project-status/phase-4-completion-report.md) — Báo cáo chuẩn bị Firmware ESP32-S3 & Gate an toàn trước khi flash
- [ESP32-S3 Firmware README](firmware/robot/README.md) — Hướng dẫn build, monitor & backup an toàn firmware robot

### 1. Sản phẩm & Yêu cầu (`docs/01-product/`)
- [PRD — Product Requirements Document](docs/01-product/PRD.md)
- [SRS — Software Requirements Specification](docs/01-product/SRS.md)
- [Product Backlog, Acceptance Criteria & RTM](docs/01-product/product-backlog-and-rtm.md)
- [Risk Register](docs/01-product/risk-register.md)

### 2. Kiến trúc & Bảo mật (`docs/02-architecture/`)
- [HLD — High-Level Design](docs/02-architecture/HLD.md)
- [LLD — Low-Level Design](docs/02-architecture/LLD.md)
- [C4 Architecture Diagrams](docs/02-architecture/c4-diagrams.md)
- [UML & Sequence Diagrams](docs/02-architecture/uml-and-sequences.md)
- [Monorepo Structure](docs/02-architecture/monorepo-structure.md)
- [Security, Threat Model & Privacy Design](docs/02-architecture/security-and-privacy-design.md)

### 3. Cơ sở dữ liệu & Hợp đồng Giao tiếp (`docs/03-contracts/` & `packages/`)
- [Database Design (PostgreSQL + pgvector)](docs/03-contracts/database-design.md)
- [REST API Specification (RFC 9457)](docs/03-contracts/rest-api-spec.md)
- [WebSocket, MQTT & Audio Protocol Specification](docs/03-contracts/websocket-mqtt-protocol.md)
- [OpenAPI Public API v1](packages/api-contracts/public-api.v1.yaml)
- [OpenAPI Internal AI API v1](packages/api-contracts/internal-ai-api.v1.yaml)
- [Protocol JSON Schemas](packages/protocol-specs/)

### 4. Quyết định Kiến trúc (`docs/04-adr/`)
- Toàn bộ 15 tài liệu ADR từ [ADR-001](docs/04-adr/ADR-001-tech-stack-revision.md) đến [ADR-015](docs/04-adr/ADR-015-open-source-reuse-strategy.md)

### 5. Kỹ thuật Chuyên sâu (`docs/05-engineering/`)
- [Hardware Engineering & Verification Checklist](docs/05-engineering/hardware-engineering.md)
- [AI Engineering, Providers & Evaluation](docs/05-engineering/ai-engineering.md)
- [Simulation & Digital Twin Architecture](docs/05-engineering/simulation-and-digital-twin.md)
- [Testing Strategy](docs/05-engineering/testing-strategy.md)
- [Development Roadmap (Phase 0 – Phase 9)](docs/05-engineering/development-roadmap.md)
- [Developer Environment & Git Workflow](docs/05-engineering/dev-environment-and-workflow.md)
- [Dependency Compatibility & Unresolved Decisions](docs/05-engineering/dependency-compatibility-and-open-decisions.md)

### 6. Giáo trình Kỹ thuật Tiếng Việt (`docs/06-guides-vi/`) & Nghiên cứu (`docs/07-research/`)
- [01. Java, JVM & Spring Boot Foundations](docs/06-guides-vi/01-java-jvm-va-spring-boot.md)
- [02. Spring MVC, Security, JPA & Concurrency](docs/06-guides-vi/02-spring-mvc-security-jpa-concurrency.md)
- [03. Python, FastAPI & Nền tảng AI/LLM/RAG](docs/06-guides-vi/03-python-fastapi-va-ai-foundations.md)
- [04. Digital Audio, STT, TTS, VAD, Wake Word & Opus](docs/06-guides-vi/04-digital-audio-va-voice-ai.md)
- [05. ESP32-S3, FreeRTOS & Giao thức IoT](docs/06-guides-vi/05-embedded-esp32-va-iot-protocols.md)
- [06. React, TypeScript, Flutter, PostgreSQL, Docker & 3D](docs/06-guides-vi/06-frontend-mobile-infra-va-3d.md)
- [07. Academic Research & Benchmark Methodology](docs/07-research/academic-research-guide.md)
