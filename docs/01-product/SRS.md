# SRS — Software Requirements Specification: NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline (Phiên bản 1.0)  
> **Quy chuẩn lỗi HTTP:** RFC 9457 Problem Details (`application/problem+json`)

---

## 1. Tổng quan Phạm vi Hệ thống
Tài liệu này đặc tả các yêu cầu chức năng (Functional Requirements — FR), yêu cầu phi chức năng (Non-Functional Requirements — NFR) và ràng buộc phần cứng/giao thức cho toàn bộ hệ thống NOVA AIoT.

---

## 2. Yêu cầu Chức năng (Functional Requirements)

### 2.1. Module Xác thực & Người dùng (`AUTH` / `USER` — Java Spring Boot)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-AUTH-01` | Hệ thống cho phép đăng ký tài khoản bằng email và mật khẩu mạnh (mật khẩu băm bằng BCrypt/Argon2). | Must |
| `FR-AUTH-02` | Đăng nhập trả về JWT Access Token (ngắn hạn, ví dụ 15 phút) và Refresh Token (lưu hash an toàn, có cơ chế revoke). | Must |
| `FR-AUTH-03` | Hỗ trợ RBAC tối thiểu hai vai trò `ROLE_USER` và `ROLE_ADMIN`, kèm phân tách dữ liệu theo `tenant_id` (người dùng chỉ thấy thiết bị/hội thoại thuộc hộ/tài khoản của mình). | Must |
| `FR-AUTH-04` | Từ chối mọi yêu cầu không hợp lệ và trả về đúng cấu trúc RFC 9457 (`401 Unauthorized`, `403 Forbidden`). | Must |

### 2.2. Module Quản lý Robot & Provisioning (`ROBOT` — Java Spring Boot)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-ROBOT-01` | Cho phép người dùng ghép nối (provision) robot mới bằng mã thiết bị / token kích hoạt một lần (hoặc BLE ở giai đoạn nâng cao). | Must |
| `FR-ROBOT-02` | Lưu trạng thái kết nối của robot (`ONLINE`, `OFFLINE`, `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`) và firmware version. | Must |
| `FR-ROBOT-03` | Hỗ trợ kết nối Robot giả lập (`robot-simulator`) dùng chung giao thức WSS/MQTT với robot thật. | Must |

### 2.3. Module Quản lý & Điều khiển IoT (`IOT` — Java Spring Boot)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-IOT-01` | CRUD thiết bị IoT (loại thiết bị: `LIGHT`, `FAN`, `PLUG`, `SENSOR`), gắn phòng/nhãn và trạng thái hiện tại. | Must |
| `FR-IOT-02` | Gửi lệnh điều khiển (`TURN_ON`, `TURN_OFF`, `SET_BRIGHTNESS`, v.v.) kèm `commandId` duy nhất (idempotency) qua Spring Integration MQTT tới Mosquitto. | Must |
| `FR-IOT-03` | Lắng nghe topic `/ack` và `/state` từ thiết bị để cập nhật trạng thái thực tế trong DB và đẩy sự kiện WebSocket tới Web/Mobile. Nếu quá timeout chưa có ACK, đánh dấu `TIMEOUT` và thông báo lỗi rõ ràng. | Must |
| `FR-IOT-04` | Ghi Audit Log cho mọi lệnh điều khiển thiết bị (ai gọi, từ nguồn nào: Web/Mobile/AI Voice, thời điểm, kết quả). | Must |

### 2.4. Module Hội thoại & Phiên Giọng nói (`CONV` — Java + Python)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-CONV-01` | Tạo và lưu trữ lịch sử hội thoại (`conversations`, `messages`) trong schema `core` thuộc Java. | Must |
| `FR-CONV-02` | **Voice Phase A (MVP):** Robot gửi audio Push-to-talk qua WSS tới Java Gateway; Java kiểm tra phiên/quyền rồi chuyển sang Python AI Engine để STT → LLM → TTS và trả âm thanh về Robot. | Must |
| `FR-CONV-03` | **Voice Phase B (Nâng cao):** Hỗ trợ audio streaming hai chiều, VAD, Wake Word, mã hóa Opus và ngắt lời (barge-in). | Should |

### 2.5. Module Học tập, Pomodoro & Nhắc nhở (`LEARN` — Java Spring Boot)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-LEARN-01` | Tạo, bắt đầu, tạm dừng, hoàn thành hoặc hủy phiên Pomodoro (`work_minutes`, `break_minutes`, `status`). | Must |
| `FR-LEARN-02` | Spring Scheduler theo dõi thời điểm kết thúc phiên để phát thông báo đồng bộ tới Robot (TTS/màn hình), Web và Mobile. | Must |
| `FR-LEARN-03` | Quản lý nhắc nhở (Reminders) một lần hoặc lặp lại theo cron đơn giản. | Should |

### 2.6. Module Tự động hóa (`AUTO` — Java Spring Boot)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-AUTO-01` | Cho phép tạo luật tự động hóa đơn giản dạng Trigger (trạng thái cảm biến hoặc sự kiện Pomodoro) → Action (gửi lệnh IoT hoặc nhắc nhở). | Could |

### 2.7. Module AI Engine (`AI` — Python FastAPI)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-AI-01` | Cung cấp Internal API `/internal/v1/speech/stt` và `/internal/v1/speech/tts` qua `AIProvider` abstraction (hỗ trợ `mock`, `cloud`, `local`). | Must |
| `FR-AI-02` | Cung cấp `/internal/v1/orchestrator/turn` nhận text/ngữ cảnh, sinh câu trả lời tự nhiên và danh sách **Proposed Tool Calls** có cấu trúc JSON chặt chẽ. | Must |
| `FR-AI-03` | Tuyệt đối không thực thi lệnh IoT trực tiếp trong Python; sau khi Java thực thi các Tool Call hợp lệ, Java gửi kết quả thực tế lại cho Python (hoặc định dạng phản hồi) để tổng hợp câu trả lời trung thực. | Must |
| `FR-AI-04` | Hỗ trợ `/internal/v1/rag/documents` (ingest, chunking, embedding vào `ai.embeddings` dùng `pgvector`) và `/internal/v1/rag/query`. | Should |
| `FR-AI-05` | Hỗ trợ `/internal/v1/vision/analyze` và OCR cho ảnh bài tập/tài liệu ở Phase 8. | Could |

### 2.8. Module Giả lập (`SIM` — Tools)
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :--- |
| `FR-SIM-01` | Cung cấp `robot-simulator` (CLI/Script) giả lập gửi file WAV/PCM hoặc text test qua WSS và nhận TTS + hiển thị trạng thái như robot thật. | Must |
| `FR-SIM-02` | Cung cấp `iot-simulator` (CLI/Script) giả lập đèn học/cảm biến kết nối Mosquitto MQTT, nhận command, trả ACK và phát telemetry định kỳ. | Must |

---

## 3. Yêu cầu Phi chức năng (Non-Functional Requirements — NFR)

| Mã | Nhóm | Yêu cầu cụ thể | Mục tiêu đo lường |
| :--- | :--- | :--- | :--- |
| `NFR-PERF-01` | Hiệu năng | Độ trễ REST API nghiệp vụ (không gọi AI) | p95 < 150 ms trong mạng LAN/local |
| `NFR-PERF-02` | Hiệu năng Voice | Độ trễ tổng hợp Voice Phase A (Mock/Cloud nhanh) từ khi nhả nút PTT đến khi có phản hồi đầu tiên | Mục tiêu thiết kế < 2.5s (cloud) / < 0.5s (mock); đo đạc benchmark cụ thể ở Phase 3 |
| `NFR-SEC-01` | Bảo mật | Cô lập quyền Database và cấm superuser runtime | 100% kết nối runtime dùng `nova_core_app` và `nova_ai_app` |
| `NFR-SEC-02` | Bảo mật AI | Chống Prompt Injection điều khiển thiết bị trái phép | 100% Tool Call qua Java RBAC + Ownership + Bean Validation + Allowlist |
| `NFR-SEC-03` | Truyền tải | Mã hóa đường truyền ở môi trường staging/prod | HTTPS, WSS, MQTT/TLS |
| `NFR-REL-01` | Độ tin cậy IoT | Lệnh điều khiển IoT dùng MQTT QoS 1 và Idempotency key | Không thực thi trùng lặp khi mạng retry trong cửa sổ idempotency |
| `NFR-REL-02` | Khả năng chịu lỗi | Java xử lý timeout/circuit-break khi Python AI Engine chậm hoặc sập | Trả RFC 9457 `503/504` có kiểm soát, không treo thread pool |
| `NFR-OBS-01` | Giám sát | Structured logging có `X-Request-Id` xuyên suốt Web → Java → Python | Truy vết được 100% request từ log |
| `NFR-MAINT-01` | Bảo trì | Modular Monolith tuân thủ ranh giới module | Không phụ thuộc vòng giữa các module Java |

---

## 4. Ràng buộc Phần cứng & Môi trường (Constraints)
- **Phần cứng Robot:** Kit `ESP32-S3-WROOM-1-N16R8-CAM` (16MB Flash, 8MB PSRAM Octal). Các chân chưa xác minh (`LCD controller`, `resolution`, `camera pinout`, `GPIO19/20/45` conflicts) phải vượt qua [Hardware Verification Checklist](../05-engineering/hardware-engineering.md) ở Phase 1 trước khi viết driver chính thức.
- **Môi trường AI:** Không mặc định máy chủ phát triển có GPU NVIDIA/CUDA; mọi tính năng AI cục bộ phải có profile CPU-only hoặc fallback sang Cloud/Mock.
- **Môi trường Java:** Java 21 LTS (Eclipse Temurin) + Spring Boot 4.1.x + Maven Wrapper.
