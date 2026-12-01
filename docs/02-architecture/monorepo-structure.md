# Monorepo Structure — Cấu trúc Repository `d:\AIOT`

> **Trạng thái hiện tại:** Phase 0 — Đã tạo sẵn cấu trúc thư mục khung (`.gitkeep`) và hệ thống tài liệu/hợp đồng. Mã nguồn ứng dụng sẽ được sinh dần từ Phase 2 trở đi.

---

## 1. Cây thư mục Tổng thể (`d:\AIOT`)

```text
d:\AIOT\
├── .github/
│   └── workflows/               # CI/CD GitHub Actions (Validate, Maven test, Pytest, Vite build)
├── apps/
│   ├── backend/                 # Java 21 LTS + Spring Boot 4.1.x + Maven Wrapper (Business Backend)
│   ├── ai-engine/               # Python 3.12 (venv) + FastAPI (Dedicated AI Engine)
│   ├── web/                     # React + Vite + TypeScript + Tailwind + shadcn/ui + Three.js
│   └── mobile/                  # Flutter + Dart + Riverpod
├── firmware/
│   ├── robot/                   # ESP32-S3-WROOM-1-N16R8-CAM (ESP-IDF + FreeRTOS + LVGL)
│   └── iot-nodes/               # Firmware cho các node IoT rời (đèn, cảm biến, relay)
├── hardware/                    # Sơ đồ chân, datasheet tham khảo, schematic, file CAD/Blender
├── packages/
│   ├── api-contracts/           # OpenAPI 3.1.0 specs (public-api.v1.yaml, internal-ai-api.v1.yaml)
│   ├── protocol-specs/          # JSON Schemas cho MQTT và WebSocket payloads
│   └── design-tokens/           # Biến màu sắc, typography dùng chung cho Web & Mobile
├── infrastructure/              # docker-compose.yml, Mosquitto config, Nginx, Postgres init scripts
├── tools/
│   ├── robot-simulator/         # Robot giả lập (WSS + MQTT) để dev/test trước khi có phần cứng
│   ├── iot-simulator/           # Thiết bị IoT giả lập (Đèn, Cảm biến) kết nối Mosquitto
│   └── benchmark/               # Bộ script đo độ trễ Voice, RAG Recall@k và tải hệ thống
├── scripts/                     # Tiện ích tự động hóa (validate_phase0.py, setup scripts)
├── tests/                       # Bộ kiểm thử tích hợp E2E đa dịch vụ
├── docs/
│   ├── 00-project-status/       # Báo cáo hoàn thành từng phase & bảng tiến độ tổng thể
│   ├── 01-product/              # PRD, SRS, Backlog/RTM, Risk Register
│   ├── 02-architecture/         # HLD, LLD, C4, UML/Sequence, Monorepo, Security & Privacy
│   ├── 03-contracts/            # Database Design, REST Spec, WebSocket/MQTT/Audio Protocol
│   ├── 04-adr/                  # Architecture Decision Records (ADR-001 .. ADR-015)
│   ├── 05-engineering/          # Hardware, AI, Simulation/Digital Twin, Testing, Roadmap, DevEnv
│   ├── 06-guides-vi/            # Giáo trình nền tảng bằng Tiếng Việt cho người mới
│   └── 07-research/             # Tài liệu phương pháp nghiên cứu khoa học & so sánh Xiaozhi AI
├── .editorconfig
├── .env.example
├── .gitattributes
├── .gitignore
├── AGENTS.md
├── CHANGELOG.md
├── CONTRIBUTING.md
├── README.md
└── SECURITY.md
```

---

## 2. Quy tắc Sở hữu Thư mục (Ownership Rules)
1. **Hợp đồng là trung tâm (`packages/api-contracts/` & `packages/protocol-specs/`):** Mọi thay đổi API hoặc MQTT payload phải sửa ở đây trước, sau đó mới sinh/cập nhật code trong `apps/backend`, `apps/ai-engine`, `apps/web`, `apps/mobile` và `firmware/`.
2. **Độc lập Runtime:**
   - `apps/backend/` chỉ chứa code Java/Maven và Flyway migrations cho schema `core`.
   - `apps/ai-engine/` chỉ chứa code Python/FastAPI và Alembic migrations cho schema `ai`.
   - Không chia sẻ trực tiếp model class hay ORM entity giữa Java và Python; chỉ chia sẻ qua OpenAPI / JSON Schema.
3. **Không lồng thư mục thừa:** `d:\AIOT` là gốc Git repository trực tiếp.
