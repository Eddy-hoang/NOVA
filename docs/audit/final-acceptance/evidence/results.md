# Bằng chứng nghiệm thu cục bộ

Đợt kiểm tra ngày 2026-12-13. Git HEAD 63cec235c670b691c097c70ebf6fa5dae95c7c6f, `main`, working tree có cả file sửa và file mới. Các dòng dưới không chứa token, địa chỉ thiết bị riêng hoặc secret. Chỉ các hàng có “lịch sử” lấy từ những lần chạy trước.

| Thao tác | Kết quả trực tiếp |
| --- | --- |
| Java Maven/Testcontainers qua backend-build.ps1 | 8 suite, 13 test pass, 0 fail/error/skip, BUILD SUCCESS |
| Python AI pytest với mode mock | 28 pass, 3 skip provider opt-in, 0 fail; cảnh báo deprecation từ pytest-asyncio/Starlette |
| AI health qua FastAPI TestClient | providerMode, llmProvider, sttProvider và ttsProvider đều báo mock |
| Flutter analyze và flutter test --no-pub | Analyze sạch, 23 pass, 0 fail |
| Android APK debug apksigner verify --verbose | Verifies, chữ ký v2 true. Đã cài emulator và đăng nhập ở checkpoint lịch sử |
| Vite production build | PASS; main khoảng 501 kB và Digital Twin khoảng 654 kB, Vite báo cảnh báo kích thước |
| Vitest 1 worker lần đầu cùng nhiều job host | 29 pass, 1 timeout tại test validate đăng ký bằng Zod, timeout 15 s |
| Vitest 1 worker chạy lại sau khi tải thấp hơn | 30 pass, 0 fail, gồm test đăng ký trước đó |
| Firmware và simulator host pytest | 33 pass, 0 fail |
| ESP-IDF build node từ phiên trước audit, tiến trình hoàn tất trong audit | nova_smart_light.bin 530304 B, nova_env_sensor.bin 514528 B, cả hai tạo ELF/ảnh và qua size check |
| Robot candidate từ checkpoint | nova_robot.bin 1069552 B, SHA-256 095ce8188e9cd77da3c1458447c072d856947b6ca8a66dcd3fa1470fab7869fe |
| UART COM11, DTR/RTS false | state=IDLE wifi=1 provisioned=1 ws=0 lcd_drv=0 cam_drv=0 |
| Raw backup kiểm tệp và digest | 16777216 B, SHA-256 38EB5693DFB8B1422984BA616C8D9EE3097C18D313E5DB4129F23386C8011867 |
| File GLB gốc và GLB phân phối | SHA-256 trùng nhau 8264C3E0895A7DBEB3CB73E6B1B5BCC67D1949376B944F8ACC026273677E0AD2 |
| Edge headless chạy bundle cục bộ | Landing render, Digital Twin canvas WebGL Active và HAPPY với API fixture |
| Docker development | nova-postgres và nova-mosquitto healthy; dev PostgreSQL trả core 31 bảng gồm metadata, không có hàng ai trong truy vấn bảng |
| Validator Phase 0 và OpenAPI public/internal | PASS; trước khi thêm audit, 59 required paths, 15 ADR, 378 links và 23 Mermaid blocks |
| GitHub Actions theo push SHA audit | GitHub API trả 404 cho repository được chỉ định qua connector. Chưa xác minh chạy từ xa. Workflow hiện nằm trong working tree |
| npm audit cả dev và runtime | 9 mục package-level, gồm 4 moderate, 3 high, 2 critical. 2 critical là Vitest và tinypool trong nhóm dev |
| npm audit --omit=dev | 3 mục package-level, 2 high (react-router, zod) và 1 moderate (react-router-dom) |
| Learning HTTP live trên container Java/Python mock, DB dev và hai tenant audit mới | PASS tài liệu text, chunk/hash/retrieve/citation, từ chối ID tenant khác 403, Flashcards. FAIL Quiz generation với HTTP 400 ở cả FastAPI và REST public. Analytics trả documents=1, indexedChunks=1, quizzes=0, quizAttempts=0, flashcardDecks=1. |

## Ảnh chụp browser

[Landing](web-landing.png) chạy bundle Vite, không backend trong lượt chụp. [Digital Twin](web-digital-twin-fixture.png) là giao diện thực trên Edge/SwiftShader với API fixture. Badge WS Reconnecting và metadata robot thiếu trong fixture có chủ đích, nên ảnh chỉ chứng minh renderer, GLB và HAPPY. Nhãn v1.0 RC nằm trong giao diện hiện tại, không phản ánh quyết định nghiệm thu. [Vị trí nhãn](../../../../apps/web/src/components/AppLayout.tsx)

## Bằng chứng lịch sử ngoài lần chạy mới

- [Demo hybrid thật Phase 3.1](../../../00-project-status/phase-3.1-completion-report.md) ghi 8 lượt, lệnh tới MQTT simulator nhận ACK, không chứng minh đèn vật lý hay lượt mic người thật trên ESP32.
- [Phase 9 Compose/WSS và AVD](../../../00-project-status/phase-9-progress-report.md) ghi kết nối device/client WSS, event commit, ACK và TLS bằng simulator/CA thử. AVD đã qua login, Dashboard, WS. Audit không xóa volume để chạy lại smoke helper.
- [MAC và phần cứng Phase 4](../../../00-project-status/phase-4-completion-report.md) ghi nhận loopback và nạp cũ; đợt audit chỉ UART chẩn đoán, không ghi Flash.

Bối cảnh test local không dùng để kết luận zero-vulnerability hay production ready.
