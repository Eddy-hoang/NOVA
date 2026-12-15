# NOVA AIoT — Trợ lý Robot AI, Học tập & Nhà thông minh

NOVA kết hợp robot để bàn, trợ lý học tập và điều khiển nhà thông minh. Ví dụ, bạn có thể tìm hiểu cách hệ thống xử lý câu “Bật đèn bàn rồi bắt đầu học 25 phút”. Cùng một câu nhưng chỉ thao tác bật đèn cần phản hồi từ thiết bị.

**Mới tham gia?** [Bắt đầu với bản đồ dự án](docs/README.md) · [Theo dấu một lệnh bật đèn](docs/06-guides-vi/07-lenh-bat-den.md) · [Hiểu AI, giọng nói và dữ liệu](docs/06-guides-vi/08-ai-va-du-lieu.md) · [Chạy local và tìm lỗi](docs/06-guides-vi/09-thuc-hanh-local.md)

> **Phạm vi** · Kiến trúc và hợp đồng Phase 0 là **Design-Only / Planned**. Repo có mã và kiểm thử để đối chiếu. [Biên bản đánh giá v1.0](docs/audit/final-acceptance/18-final-release-decision.md) ghi **HOLD**, phù hợp demo có kiểm soát. Xem [việc còn mở](docs/audit/final-acceptance/15-remaining-work.md) trước khi lên kế hoạch triển khai.

## Setup — chuẩn bị Web trên Windows

Cần Node.js 22 và npm. Từ thư mục gốc của bản clone mới, chạy trong PowerShell. Lệnh đầu cài đúng các phiên bản trong lockfile và tạo lại thư mục `node_modules` của Web.

```powershell
npm.cmd --prefix apps/web ci
```

## Quickstart — thử luồng IoT

```powershell
npm.cmd --prefix apps/web test -- src/__tests__/robots-iot.test.tsx
```

Vitest chạy giao diện với phản hồi giả lập. Tìm kết quả `passed` và xem [test bật/tắt](apps/web/src/__tests__/robots-iot.test.tsx) để biết khi nào Web đổi từ chờ sang thành công. Bài này chạy độc lập với Docker, khóa AI và ESP32.

Muốn mở giao diện? Chạy `npm.cmd --prefix apps/web run dev` rồi vào [localhost:5173](http://localhost:5173). Đăng nhập cần backend. Xem [hướng dẫn local](docs/06-guides-vi/09-thuc-hanh-local.md) và [quy trình đóng góp](CONTRIBUTING.md).

## Kiến trúc mục tiêu · Design-Only / Planned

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
        PGCore[("PostgreSQL schema: core<br/>(Flyway / runtime nova_core_app)")]
        PGAI[("PostgreSQL + pgvector schema: ai<br/>(Alembic / runtime nova_ai_app)")]
        Broker["Mosquitto<br/>MQTT/TLS Broker"]
    end

    Web & Mobile <-->|"HTTPS REST + WSS"| GW
    Robot <-->|"WSS (Audio)"| GW
    GW --> Biz
    Biz <--> PGCore
    Biz <-->|"Internal HTTP /internal/v1<br/>(Service Auth)"| Orch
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
| **Embedded** | ESP32-S3-WROOM-1-N16R8-CAM, ESP-IDF `v5.4.4`, C/C++, FreeRTOS, LVGL | Xác minh từng board theo [checklist](docs/05-engineering/hardware-verification-checklist.md). Chân camera, LCD và công suất chưa đo là TBD |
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

## Đọc tiến độ theo bằng chứng

| Bạn cần biết gì? | Tài liệu |
| --- | --- |
| Mục tiêu từng giai đoạn | [Lộ trình Phase 0–9](docs/05-engineering/development-roadmap.md) |
| Tính năng nào đã được thử, dùng mock hay thiết bị thật? | [Ma trận nghiệm thu](docs/audit/final-acceptance/02-product-capability-matrix.md) |
| Có thể trình diễn gì? | [Kịch bản demo](docs/audit/final-acceptance/17-demo-scenarios.md) |
| Tại sao chưa phát hành? | [Các tiêu chí v1.0](docs/audit/final-acceptance/18-final-release-decision.md) |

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

### 3. Design-Only / Planned · Cơ sở dữ liệu & Hợp đồng Giao tiếp (`docs/03-contracts/` & `packages/`)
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
- [07. Từ nút bật đèn đến phản hồi thiết bị](docs/06-guides-vi/07-lenh-bat-den.md)
- [08. Từ câu nói đến hành động và câu trả lời có nguồn](docs/06-guides-vi/08-ai-va-du-lieu.md)
- [09. Chạy thử và tìm lỗi trên Windows](docs/06-guides-vi/09-thuc-hanh-local.md)
- [Academic Research & Benchmark Methodology](docs/07-research/academic-research-guide.md)
