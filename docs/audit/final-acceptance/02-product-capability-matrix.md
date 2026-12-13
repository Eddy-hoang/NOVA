# Product Capability Matrix

Mẫu số gồm 93 hạng mục có thể đánh giá, bám theo yêu cầu và Master Plan. Một dòng có thể gộp các thao tác cùng luồng, hoặc tách client và backend khi mức kiểm chứng khác nhau. Mỗi dòng có một trạng thái ưu tiên. `BLOCKED` có thể đi cùng nguồn đã triển khai. Y/N/S ghi nguồn đầy đủ, vắng, hoặc khung. W/M là Web/Mobile. QA là môi trường test. Cấp tích hợp bao gồm test chạy qua nhiều lớp, kể cả khi đầu mút có fixture như mô tả trong cột Runtime. Cấp simulator là vòng có robot/node giả lập. Hai cấp có thể cùng xuất hiện trong thực tế, bảng đếm theo trạng thái chính.

- Triển khai có mã cho phạm vi của dòng 74/93 (79.6%). Khung chưa được tính là triển khai.
- Kiểm thử hành vi 62/93 (66.7%), gồm U/I/S/R/P. Compile được đếm riêng. Các dòng blocked có thể đã có test con, không tính là qua toàn bộ hành vi của dòng.
- Vượt mức unit với phạm vi ghi trong cột Runtime 53/93 (57.0%), gồm I/S/R/P. Trong đó 36 tích hợp, 6 mô phỏng, 5 provider thật có bằng chứng lịch sử và 6 phần cứng đã có bằng chứng.
- Nghiệm thu phần cứng 6/17 (35.3%). Mẫu số là các dòng được đánh dấu phần cứng khi lập ma trận, gồm cơ khí, OTA và các luồng cần thiết bị thật. Xem [chi tiết phần cứng](05-firmware-hardware-acceptance.md).
- Có build nhưng thiếu test hành vi tương ứng 5. Khung hoặc UI chưa có hành vi đầy đủ 8. Trong đó 5 dòng có UI cho phần liên quan nhưng thiếu hành vi được yêu cầu. Chưa có mã 10, gồm cả một số mục blocked. Chỉ có mã với trạng thái IMPLEMENTED 0. Blocked 9. FAILED 1 theo phạm vi từng dòng. Tổng số hạng mục có xác nhận USER_ACCEPTED 0/93, vì bộ hồ sơ chưa có biên bản xác nhận theo từng hạng mục.

| ID | Module | Chức năng | Mã nguồn | UI | API | Database | Runtime | Test | Trạng thái nghiệm thu | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| C001 | Core | Kiến trúc Option B và hợp đồng API | Y | - | 3.1 | - | Local | DOC | `INTEGRATION_VERIFIED` | [DOC](01-phase-completion-matrix.md) |
| C002 | Core | Đăng ký, đăng nhập và hồ sơ | Y | W/M | REST | core | QA | JAVA,MOB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [MOB](07-mobile-acceptance.md) |
| C003 | Core | JWT, refresh và logout | Y | W/M | REST | core | QA | JAVA,WEB,MOB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md), [MOB](07-mobile-acceptance.md) |
| C004 | Core | RBAC, ủy quyền theo tenant | Y | W/M | REST | core | QA | JAVA | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md) |
| C005 | Core | Quản lý người dùng ngoài hồ sơ hiện có | N | - | - | - | - | - | `NOT_IMPLEMENTED` | — |
| C006 | Core | PostgreSQL, Flyway và role runtime | Y | - | - | core | Docker | JAVA,OPS | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C007 | Core | Tách schema AI bằng Alembic và quyền riêng | Y | - | - | ai | Docker | JAVA,OPS | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C008 | Core | Audit log quyết định nghiệp vụ | Y | - | Internal | core | QA | JAVA | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md) |
| C009 | Core | RFC 9457 và kiểm tra đầu vào | Y | W/M | REST | - | QA | JAVA,WEB,MOB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md), [MOB](07-mobile-acceptance.md) |
| C010 | Core | Hội thoại và lưu lịch sử nhiều lượt | Y | W/M | REST | core | Mock AI | JAVA,AI,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md), [WEB](06-web-acceptance.md) |
| C011 | Core | AI Tool Execution Gateway qua Java | Y | W/M | REST | core | Mock/sim | JAVA,AI | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md) |
| C012 | Robot | Boot, Flash/PSRAM và FreeRTOS | Y | - | - | - | COM11 | HW | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md) |
| C013 | Robot | NVS, Wi-Fi và lệnh diag | Y | - | - | NVS | COM11 | HW | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md) |
| C014 | Robot | Ghép cặp và token thiết bị | Y | W/M | REST | core | Sim | JAVA,OPS | `SIMULATOR_VERIFIED` | [JAVA](03-backend-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C015 | Robot | WebSocket và heartbeat robot | Y | W/M | WS | core | LAN lịch sử | HW,OPS | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C016 | Robot | Online/offline và tự reconnect | Y | W/M | WS | core | Sim/Host | JAVA,OPS | `SIMULATOR_VERIFIED` | [JAVA](03-backend-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C017 | Robot | Thu hồi token thiết bị, vòng đời vận hành | S | - | - | core | Entity/revokedAt, chưa có API công khai | - | `SCAFFOLD_ONLY` | [JAVA](03-backend-acceptance.md) |
| C018 | Robot | ACK âm lượng và độ sáng trên robot thật | Y | W/M | REST/WS | core | Sim | JAVA,OPS | `SIMULATOR_VERIFIED` | [JAVA](03-backend-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C019 | Robot | INMP441 sample capture | Y | - | UART | - | COM11 | HW | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md) |
| C020 | Robot | MAX98357A playback loopback | Y | - | UART | - | COM11 | HW | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md) |
| C021 | Robot | PTT vật lý và giọng người thật đầu cuối | Y | - | REST | - | Chờ board | HW | `BLOCKED` | [HW](05-firmware-hardware-acceptance.md) |
| C022 | Robot | Biểu cảm trên SPI LCD và LVGL | Y | W | WS | - | Guarded/host | HOST | `UNIT_TEST_VERIFIED` | [HOST](05-firmware-hardware-acceptance.md) |
| C023 | Robot | Camera OV3660 capture | Y | - | REST | - | Guarded | - | `BLOCKED` | — |
| C024 | Robot | Xiaozhi raw backup | Y | - | UART | File | COM11 lịch sử | HW | `PHYSICAL_VERIFIED` | [HW](05-firmware-hardware-acceptance.md) |
| C025 | Robot | Recovery restore lên board | Y | - | UART | File | Chưa chạy | - | `BLOCKED` | — |
| C026 | Robot | Soak, nguồn và ngoại vi đồng thời | Y | - | UART | - | Chưa chạy | - | `BLOCKED` | — |
| C027 | AI | Gemini inference và tiếng Việt | Y | W/M | Internal | core | Cloud lịch sử | REAL | `REAL_PROVIDER_VERIFIED` | [REAL](04-ai-engine-acceptance.md) |
| C028 | AI | Faster Whisper local STT | Y | W/M | Internal | - | Local lịch sử | REAL | `REAL_PROVIDER_VERIFIED` | [REAL](04-ai-engine-acceptance.md) |
| C029 | AI | Piper local TTS | Y | W/M | Internal | - | Local lịch sử | REAL | `REAL_PROVIDER_VERIFIED` | [REAL](04-ai-engine-acceptance.md) |
| C030 | AI | Native Tool Calling và intent/arguments | Y | W/M | Internal | core | Hybrid lịch sử | REAL | `REAL_PROVIDER_VERIFIED` | [REAL](04-ai-engine-acceptance.md) |
| C031 | AI | Clarification và context hội thoại | Y | W/M | Internal | core | Hybrid/Mock | REAL,AI | `REAL_PROVIDER_VERIFIED` | [REAL](04-ai-engine-acceptance.md), [AI](04-ai-engine-acceptance.md) |
| C032 | AI | AI personality và nhãn cảm xúc | Y | W/M | Internal | core | Mock | AI | `UNIT_TEST_VERIFIED` | [AI](04-ai-engine-acceptance.md) |
| C033 | AI | Chặn prompt injection và fallback | Y | W/M | Internal | core | Mock/guards | AI,JAVA | `INTEGRATION_VERIFIED` | [AI](04-ai-engine-acceptance.md), [JAVA](03-backend-acceptance.md) |
| C034 | AI | Memory có đồng ý và xóa | Y | W | REST | core | QA | JAVA,AI | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md) |
| C035 | AI | Wake word NOVA ơi | N | - | - | - | - | - | `NOT_IMPLEMENTED` | — |
| C036 | AI | VAD, streaming duplex và Opus | N | - | Spec | - | - | - | `NOT_IMPLEMENTED` | — |
| C037 | AI | Barge-in và AEC | N | - | Spec | - | - | - | `NOT_IMPLEMENTED` | — |
| C038 | Web | Landing, theme và responsive | Y | W | - | - | Browser/Vitest | WEB | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md) |
| C039 | Web | Dashboard và đăng ký/đăng nhập | Y | W | REST | core | Vitest/API fixture | WEB | `UNIT_TEST_VERIFIED` | [WEB](06-web-acceptance.md) |
| C040 | Web | Robot list, pairing và settings | Y | W | REST/WS | core | Vitest/API fixture | WEB,OPS | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md), [OPS](12-deployment-acceptance.md) |
| C041 | Web | Chat, lịch sử và Push-to-Talk WAV | Y | W | REST | core | Vitest/mock | WEB,REAL | `UNIT_TEST_VERIFIED` | [WEB](06-web-acceptance.md), [REAL](04-ai-engine-acceptance.md) |
| C042 | Web | IoT control và trạng thái ACK | Y | W | REST/WS | core | Vitest/sim | WEB,JAVA | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md), [JAVA](03-backend-acceptance.md) |
| C043 | Web | Telemetry history theo tenant | Y | W | REST | core | Vitest/Testcontainers | JAVA,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md) |
| C044 | Web | Rooms, Scenes và Automation UI | Y | W | REST | core | Vitest | WEB,JAVA | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md), [JAVA](03-backend-acceptance.md) |
| C045 | Web | Reminders và Pomodoro | Y | W | REST | core | Vitest | WEB,JAVA | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md), [JAVA](03-backend-acceptance.md) |
| C046 | Web | Knowledge, Vision và AI Learning | Y | W | REST | core/ai | Vitest/mock | WEB,AI,JAVA | `INTEGRATION_VERIFIED` | [WEB](06-web-acceptance.md), [AI](04-ai-engine-acceptance.md), [JAVA](03-backend-acceptance.md) |
| C047 | Web | Settings và điều khoản riêng tư | Y | W | REST | core | Source/Vitest | WEB | `UNIT_TEST_VERIFIED` | [WEB](06-web-acceptance.md) |
| C048 | Mobile | Splash, onboarding, login và Dashboard | Y | M | REST/WS | core | AVD lịch sử | MOB | `INTEGRATION_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C049 | Mobile | Đăng ký và phục hồi session | Y | M | REST | core | Tests | MOB | `UNIT_TEST_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C050 | Mobile | Danh sách robot, QR pairing, settings | Y | M | REST | core | Build | MOB | `BUILD_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C051 | Mobile | BLE provisioning trọn vòng | S | M | - | - | Readiness | - | `SCAFFOLD_ONLY` | — |
| C052 | Mobile | Text chat và PTT WAV/playback | Y | M | REST | core | Build | MOB | `BUILD_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C053 | Mobile | IoT controls và event realtime | Y | M | REST/WS | core | AVD WS, control chưa | MOB | `UNIT_TEST_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C054 | Mobile | Scenes và Automations | N | - | - | - | - | - | `NOT_IMPLEMENTED` | — |
| C055 | Mobile | Pomodoro, reminders và notifications | Y | M | Local | Cục bộ | Build | MOB | `BUILD_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C056 | Mobile | Knowledge, Quiz, Flashcards và analytics | N | - | - | - | - | - | `NOT_IMPLEMENTED` | — |
| C057 | Mobile | Profile, secure storage và hồi phục mạng | Y | M | REST/WS | core | AVD/Tests auth | MOB | `INTEGRATION_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C058 | Mobile | APK debug có chữ ký | Y | M | - | - | AVD | MOB | `INTEGRATION_VERIFIED` | [MOB](07-mobile-acceptance.md) |
| C059 | Mobile | APK/AAB release phân phối | N | - | - | - | Chờ ký | - | `BLOCKED` | — |
| C060 | IoT | MQTT broker, TLS và topic ACL | Y | - | MQTT | - | Compose | OPS | `INTEGRATION_VERIFIED` | [OPS](12-deployment-acceptance.md) |
| C061 | IoT | Đăng ký device, mệnh lệnh và QoS | Y | W/M | REST/MQTT | core | Simulator | JAVA,HOST | `SIMULATOR_VERIFIED` | [JAVA](03-backend-acceptance.md), [HOST](05-firmware-hardware-acceptance.md) |
| C062 | IoT | MQTT ACK, LWT và cập nhật state | Y | W/M | MQTT/WS | core | Simulator | JAVA,HOST | `SIMULATOR_VERIFIED` | [JAVA](03-backend-acceptance.md), [HOST](05-firmware-hardware-acceptance.md) |
| C063 | IoT | Smart Light GPIO/PWM | Y | - | MQTT | - | Compile | HOST | `BUILD_VERIFIED` | [HOST](05-firmware-hardware-acceptance.md) |
| C064 | IoT | Driver cảm biến nhiệt độ và độ ẩm | S | - | MQTT | - | Firmware guard | HOST | `SCAFFOLD_ONLY` | [HOST](05-firmware-hardware-acceptance.md) |
| C065 | IoT | Telemetry nhiệt độ, độ ẩm thật | N | - | MQTT | - | Chờ module | - | `BLOCKED` | — |
| C066 | IoT | Telem persistence và lịch sử Web | Y | W | REST/MQTT | core | Testcontainers/Vitest | JAVA,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md) |
| C067 | IoT | Scenes chạy thủ công | Y | W | REST | core | QA/mock publisher | JAVA,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md) |
| C068 | IoT | Automation run thủ công, cooldown và loop guard | Y | W | REST | core | QA/mock publisher | JAVA,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [WEB](06-web-acceptance.md) |
| C069 | IoT | Automation trigger nền và lịch | S | W | REST config | core | Source hạn chế | - | `SCAFFOLD_ONLY` | — |
| C070 | IoT | Presets Study/Sleep chạy đa thiết bị đầu cuối | S | W | REST Scenes | core | Chưa chạy | - | `SCAFFOLD_ONLY` | — |
| C071 | Learning | Tạo tài liệu từ text và metadata | Y | W | REST | core | QA/mock upstream | JAVA,AI | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md) |
| C072 | Learning | Upload PDF thực và extraction pipeline | S | W | REST JSON | core | Chưa có pipeline PDF xác minh | - | `SCAFFOLD_ONLY` | — |
| C073 | Learning | Chunk, hash embeddings và truy xuất | Y | W | Internal | ai/memory | Mock/local eval | AI | `UNIT_TEST_VERIFIED` | [AI](04-ai-engine-acceptance.md) |
| C074 | Learning | Pgvector index/search/xóa qua API đầy đủ | Y | W | Internal | ai | Migration đã chạy | OPS | `BUILD_VERIFIED` | [OPS](12-deployment-acceptance.md) |
| C075 | Learning | Semantic embeddings thật và Recall@k | S | W | Internal | ai | Adapter chờ eval | - | `SCAFFOLD_ONLY` | — |
| C076 | Learning | Câu trả lời có citations và tenant guard | Y | W | REST | core/ai | Fixtures/mock | JAVA,AI,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md), [WEB](06-web-acceptance.md) |
| C077 | Learning | Vision/OCR Web bằng ảnh test | Y | W | REST | core | Mock/fixtures | JAVA,AI | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md) |
| C078 | Learning | AI Tutor và Quiz, nộp bài/lưu điểm | Y | W | REST | core | Live Quiz HTTP 400, test Tutor/Quiz dùng mock | JAVA,AI,WEB | `FAILED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md), [WEB](06-web-acceptance.md) |
| C079 | Learning | Flashcards, review và analytics | Y | W | REST | core | Mock/QA | JAVA,AI,WEB | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md), [AI](04-ai-engine-acceptance.md), [WEB](06-web-acceptance.md) |
| C080 | Twin | Blender/GLB/STL tài sản | Y | W | Asset | - | Edge/Files | TWIN | `INTEGRATION_VERIFIED` | [TWIN](10-digital-twin-acceptance.md) |
| C081 | Twin | WebGL, materials, lighting, camera và animation | Y | W | Asset | - | Edge fixture | TWIN | `INTEGRATION_VERIFIED` | [TWIN](10-digital-twin-acceptance.md) |
| C082 | Twin | Biểu cảm và đồng bộ từ heartbeat | Y | W | WS/REST | core | Backend sim + Web fixture | OPS,WEB,TWIN | `SIMULATOR_VERIFIED` | [OPS](12-deployment-acceptance.md), [WEB](06-web-acceptance.md), [TWIN](10-digital-twin-acceptance.md) |
| C083 | Twin | Vỏ đo lắp thật và in 3D | S | - | - | - | Chờ đo | - | `BLOCKED` | — |
| C084 | OTA | Registry, manifest và withdraw | Y | W | REST | core | Testcontainers | JAVA | `INTEGRATION_VERIFIED` | [JAVA](03-backend-acceptance.md) |
| C085 | OTA | SHA-256 và kích thước ảnh | Y | - | CLI/UART | - | Host | HOST | `UNIT_TEST_VERIFIED` | [HOST](05-firmware-hardware-acceptance.md) |
| C086 | OTA | Tải/ghi OTA và xác nhận boot/rollback | Y | - | HTTPS/UART | - | Compile/Host policy | HOST | `BLOCKED` | [HOST](05-firmware-hardware-acceptance.md) |
| C087 | Ops | Dev Compose và health/readiness cục bộ | Y | - | REST | - | Docker | OPS | `INTEGRATION_VERIFIED` | [OPS](12-deployment-acceptance.md) |
| C088 | Ops | Production images và gateway HTTPS/WSS | Y | - | REST/WS | - | Docker cục bộ | OPS | `INTEGRATION_VERIFIED` | [OPS](12-deployment-acceptance.md) |
| C089 | Ops | Backup và restore PostgreSQL đã diễn tập | S | - | - | Volume | Chưa chạy | - | `SCAFFOLD_ONLY` | — |
| C090 | Ops | Logs và observability tối thiểu | Y | - | Health | - | Local | OPS | `INTEGRATION_VERIFIED` | [OPS](12-deployment-acceptance.md) |
| C091 | Ops | Monitoring/alerting production | N | - | - | - | - | - | `NOT_IMPLEMENTED` | — |
| C092 | Ops | GitHub Actions workflow xanh | Y | - | - | - | YAML cục bộ | - | `BLOCKED` | — |
| C093 | Ops | Staging hoặc production public | N | - | - | - | Chưa triển khai | - | `NOT_IMPLEMENTED` | — |
