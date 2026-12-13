# Ma trận nghiệm thu Phase 0–9

Phạm vi đối chiếu gồm [Master Execution Plan](../../00-project-status/master-execution-plan.md), [Phase 4 WBS](../../00-project-status/phase-4-master-plan.md), [Roadmap](../../05-engineering/development-roadmap.md) và Definition of Done tại [PRD](../../01-product/PRD.md). [SRS](../../01-product/SRS.md), [HLD](../../02-architecture/HLD.md), [LLD](../../02-architecture/LLD.md), [ADR](../../04-adr/), [thiết kế DB](../../03-contracts/database-design.md), [kế hoạch phần cứng](../../05-engineering/hardware-test-plan.md) và [chiến lược kiểm thử](../../05-engineering/testing-strategy.md) dùng để đối chiếu mục tiêu với bằng chứng. Tài liệu gốc có mô tả Phase 4 chờ flash và Phase 5–9 chưa triển khai. Working tree và báo cáo checkpoint mới cho thấy trạng thái khác, nên các dòng dưới lấy hiện trạng làm chuẩn.

| Phase | Mục tiêu | Đã triển khai | Đã kiểm thử | Chưa nghiệm thu | Blocker | Tiến độ |
| --- | --- | --- | --- | --- | --- | --- |
| 0 | Kiến trúc, ADR, hợp đồng | Option B, OpenAPI và schema MQTT/WS | Validator đường dẫn, Mermaid, OpenAPI | Đồng bộ README/CHANGELOG với hiện trạng | Phần tài liệu | Đạt mục tiêu thiết kế |
| 1 | Môi trường và thẩm định board | Docker dev, kiểm tra UART và công cụ build | PostgreSQL/Mosquitto healthy, artifact có thật | Biên bản pin/current draw, restore DB | Cần bàn đo | Đạt phần môi trường |
| 2 | Java + MQTT + WS + simulator | Auth, robot, device, tenant, audit | Testcontainers, lịch sử Phase 2 E2E 21 bước, smoke WSS Compose | Vòng device thật | Thiết bị vật lý | Đạt cổng simulator |
| 3 / 3.1 | Voice Phase A và tool calling | Mock và đường hybrid Gemini/STT/TTS | AI test; E2E mock và hybrid lịch sử | Tái kiểm provider, audio người thật đầu cuối trên board | Quota/cho phép provider, robot | Đạt cổng prototype hybrid |
| 4 | Robot ESP32-S3 tích hợp ngoại vi | Firmware, Wi-Fi, NVS, audio, WS, LCD/camera/PTT có guard | Build/host, audio loopback lịch sử, UART | ACK thật, GPIO, LCD/camera/PTT, nghe và soak | COM11 và thiết bị đo, giữ firmware hiện tại | Nghiệm thu một phần |
| 5 | Web Dashboard, Realtime, Chat/IoT | 14 trang/component route chính, API client | Vitest, browser smoke, WSS simulator | Browser E2E thao tác trên backend cho mọi route | Còn kiểm chứng | Đạt cổng build/UI test |
| 6 | Companion App Flutter | Auth, Dashboard, Robot, Chat, IoT, Learning cục bộ, Profile | Flutter test; AVD login/Dashboard/WS lịch sử | Điện thoại, camera/mic, soak, APK/AAB release | Thiết bị và khóa ký | Nghiệm thu Android debug một phần |
| 7 | Smart Hub và Automation | Rooms/scenes, manual automation, telemetry, IoT templates | Testcontainers, Vitest, host, build node | Trigger nền, node thật, cảm biến hiệu chuẩn, Sensor → Rule → ACK | Driver/pin/thiết bị; logic trigger | Nghiệm thu phần mềm một phần |
| 8 | Advanced AI/Learning + Voice B | RAG, Vision adapter, memory, quiz/flashcard/tutor | Testcontainers, pytest, Vitest; migration ai trong Compose | PDF thực, pgvector E2E và Recall@k, provider Vision thật, P8-03 | Cần corpus/AI được phép và Phase A vật lý | Nghiệm thu Learning một phần |
| 9 | Digital Twin, OTA, CI và phát hành | GLB/STL/Blender, OTA registry và firmware, Docker/CI | Edge, Compose WSS, kiểm hash, rollback host | Vỏ thật, thử OTA, remote CI, release signing | Bàn đo, COM11, release workflow | In progress |

Các tỷ lệ triển khai, test, nghiệm thu và phần cứng lấy từ [ma trận năng lực](02-product-capability-matrix.md). Tỷ lệ release lấy từ [các cổng phát hành](18-final-release-decision.md). Mục ghi đạt ở một Phase chỉ áp dụng cho phạm vi đã ghi trong dòng.
