# Changelog — NOVA AIoT

Tất cả các thay đổi đáng chú ý của dự án được ghi nhận tại đây theo chuẩn [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.1.0-phase0] - 2026-12-01
### Added
- Khởi tạo cấu trúc monorepo tại `d:\AIOT` (bao gồm `apps/`, `firmware/`, `hardware/`, `packages/`, `infrastructure/`, `tools/`, `tests/`, `scripts/`, `docs/`, `.github/workflows/`).
- Thiết lập bộ quy tắc phát triển cho AI Coding Agent tại `AGENTS.md`.
- Hoàn thiện bộ tài liệu kiến trúc & đặc tả Phase 0 theo stack **React + Vite + Java 21 Spring Boot 4.1.x + Python FastAPI + Flutter + ESP32-S3 + PostgreSQL/pgvector + Mosquitto**.
- Tạo hợp đồng OpenAPI 3.1 (`packages/api-contracts/`) theo chuẩn RFC 9457 Problem Details và JSON Schemas (`packages/protocol-specs/`) cho MQTT & WebSocket.
- Tạo bộ 15 Architecture Decision Records (`docs/04-adr/`), tài liệu Hardware/AI/Simulation/Testing/Roadmap và bộ giáo trình kỹ thuật tiếng Việt (`docs/06-guides-vi/`).
