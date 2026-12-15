# Đóng góp vào dự án NOVA AIoT (Contributing Guide)

> Đọc [bản đồ dự án](docs/README.md) và [chọn kiểm thử theo phần thay đổi](docs/06-guides-vi/09-thuc-hanh-local.md) trước khi mở pull request. Hợp đồng Phase 0 là **Design-Only / Planned**. Ghi rõ phần đã kiểm chứng trong mô tả thay đổi.

## 1. Nguyên tắc chung
1. Mọi thay đổi kiến trúc hoặc công nghệ lõi phải có **ADR (Architecture Decision Record)** đi kèm trong [docs/04-adr/](docs/04-adr/).
2. Luôn cập nhật đặc tả OpenAPI (`packages/api-contracts/`) và JSON Schema (`packages/protocol-specs/`) trước hoặc đồng thời với thay đổi code API/MQTT/WebSocket.
3. Không bao giờ commit secrets, API keys, chứng chỉ thật hoặc file `.env`.

## 2. Quy ước ngôn ngữ
- **Code, định danh (class, function, variable), tên bảng DB, API contract, Git commit:** Tiếng Anh chuẩn.
- **Tài liệu thiết kế, phân tích, hướng dẫn, báo cáo:** Tiếng Việt kết hợp thuật ngữ kỹ thuật Tiếng Anh.

## 3. Chiến lược nhánh & Commit (Git Workflow)
- Nhánh chính: `main` (luôn ổn định, có thể build/kiểm thử) và `develop` (tích hợp).
- Nhánh tính năng: `feat/<scope>-<short-desc>`, sửa lỗi: `fix/<scope>-<short-desc>`, tài liệu: `docs/<short-desc>`.
- Chuẩn commit message theo **Conventional Commits**:
  - `docs(arch): add database ownership ADR`
  - `feat(backend): implement pomodoro timer scheduler`
  - `fix(firmware): guard gpio45 strapping pin check`

## 4. Quy trình Review & Definition of Done
- Kiểm tra chéo với [AGENTS.md](AGENTS.md) để đảm bảo không vi phạm ranh giới Java ↔ Python và Database.
- Vượt qua toàn bộ kiểm thử tự động tương ứng (JUnit/Testcontainers, Pytest, Vitest/Playwright, hoặc script validate Phase 0).
