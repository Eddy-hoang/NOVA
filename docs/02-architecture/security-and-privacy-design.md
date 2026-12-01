# Security, Threat Model & Privacy Design — NOVA AIoT

> **Trạng thái tài liệu:** Phase 0 — Design-Only Baseline  
> **Phạm vi:** Bảo mật người dùng, thiết bị IoT/Robot, AI Tool Calling, dữ liệu giọng nói/camera và tuân thủ giấy phép mã nguồn mở.

---

## 1. Phân tích Mối đe dọa theo Mô hình STRIDE (Threat Model)

| Phân loại STRIDE | Kịch bản tấn công tiêu biểu trong NOVA | Biện pháp phòng vệ bắt buộc |
| :--- | :--- | :--- |
| **S — Spoofing** (Giả mạo danh tính) | Kẻ tấn công giả mạo ESP32-S3 Robot hoặc giả danh service Java gọi vào `/internal/v1` của Python. | - Robot dùng `deviceToken` / Client Cert riêng khi nối WSS/MQTT.<br/>- Java ↔ Python dùng Signed Internal Service Token + mạng nội bộ Docker. |
| **T — Tampering** (Giả mạo dữ liệu) | Chèn/sửa gói tin MQTT trên mạng Wi-Fi để bật tắt thiết bị trái phép; Prompt Injection ép LLM phát lệnh sai. | - MQTT/TLS + Topic ACL theo `tenantId/deviceId`.<br/>- Java kiểm tra Allowlist + Ownership + Schema cho mọi AI Tool Call. |
| **R — Repudiation** (Chối bỏ hành vi) | Không biết thiết bị bị bật do người dùng, do AI hay do lỗi hệ thống. | - Ghi `core.audit_logs` bất biến cho mọi lệnh quan trọng kèm `actor_type`, `request_id`, `source`. |
| **I — Information Disclosure** (Lộ lọt dữ liệu) | Lộ ghi âm giọng nói, ảnh camera, token API hoặc lỗi IDOR xem thiết bị nhà khác. | - Kiểm tra `tenant_id` trên mọi truy vấn SQL.<br/>- Tách quyền DB (`nova_core_app` vs `nova_ai_app`).<br/>- Mã hóa đường truyền HTTPS/WSS/MQTT-TLS. |
| **D — Denial of Service** (Từ chối dịch vụ) | Flood audio frames hoặc gọi LLM/STT liên tục gây treo thread hoặc cháy hạn mức API. | - Giới hạn buffer audio tối đa (ví dụ 30s cho PTT Phase A), rate-limit theo user/device, timeout Java→Python, dùng Virtual Threads Java 21. |
| **E — Elevation of Privilege** (Leo thang đặc quyền) | User thường gọi endpoint admin hoặc tài khoản app DB dùng quyền `superuser` đọc/sửa bảng hệ thống. | - Spring Security RBAC (`@PreAuthorize`).<br/>- Cấm `superuser` ở runtime DB. |

---

## 2. Xác thực & Phân quyền Đa tầng

### 2.1. Người dùng (Web & Mobile → Spring Boot)
- **Access Token:** JWT ký bằng HS256/RS256 (khuyến nghị RS256/EdDSA khi lên staging/prod), thời hạn ngắn (15 phút), chứa `sub` (`userId`), `tenantId`, `roles`.
- **Refresh Token:** Chuỗi ngẫu nhiên mật mã học lưu dạng **hash (SHA-256)** trong `core.refresh_tokens`, có rotation và thu hồi khi logout.
- **Tenant Isolation:** Mọi bảng nghiệp vụ trong schema `core` và bảng vector trong schema `ai` đều mang cột `tenant_id`.

### 2.2. Bảo mật Ghép nối Thiết bị & MQTT ACL
- Mỗi thiết bị được cấp thông tin xác thực riêng khi provision (mã kích hoạt 1 lần TTL 10 phút → đổi lấy credential riêng).
- **Mosquitto ACL:** Robot/IoT chỉ được phép `publish` và `subscribe` đúng nhánh `nova/{tenantId}/devices/{deviceId}/#`. Cấm wildcard `#` cho thiết bị đầu cuối; chỉ tài khoản dịch vụ `nova_backend_svc` của Spring Boot mới có quyền subscribe tổng hợp để điều phối.

### 2.3. Bảo mật Giao tiếp Nội bộ (Java ↔ Python)
- Python FastAPI không mở cổng ra Internet trực tiếp (chỉ lắng nghe trên mạng nội bộ Docker hoặc `127.0.0.1`).
- Mọi request `/internal/v1/*` phải kèm header `X-Internal-Auth` (Signed JWT ngắn hạn giữa backend và AI engine) + `X-Request-Id`.

---

## 3. Bảo mật AI Tool Calling & Chống Prompt Injection
1. **Nguyên tắc Tách Dữ liệu & Chỉ dẫn:** Tài liệu người dùng tải lên (RAG) hoặc kết quả OCR **luôn được bọc như dữ liệu không đáng tin cậy (untrusted context)**, không bao giờ gộp vào System Prompt cấp cao.
2. **Allowlist & Schema Validation:** Python chỉ được đề xuất các tool có trong danh sách khai báo. Java chạy `Bean Validation` và kiểm tra giá trị biên (ví dụ độ sáng `0..100`, Pomodoro `5..120` phút).
3. **Device Ownership Enforcement:** Dù prompt có chứa `"bật đèn ID abc-xyz"`, Java luôn lọc bằng `WHERE id = :deviceId AND tenant_id = :authenticatedTenantId`.
4. **Hành động nhạy cảm:** Các thiết bị gắn cờ `is_critical = true` (ví dụ khóa cửa, bình nóng lạnh — nếu bổ sung sau này) yêu cầu xác nhận 2 bước qua App, AI không được tự kích hoạt.

---

## 4. Chính sách Quyền riêng tư, Lưu trữ & Xóa dữ liệu (Privacy & Data Retention)
1. **Quyền Micro & Camera:**
   - **Phase A:** Micro trên ESP32-S3 **chỉ thu âm khi người dùng nhấn giữ/kích hoạt nút Push-to-Talk** kèm đèn LED báo hiệu vật lý.
   - **Camera:** Mặc định tắt; chỉ chụp khung hình đơn lẻ khi người dùng kích hoạt tính năng OCR/Vision. Không stream video 24/7 khi chưa có sự đồng ý rõ ràng.
2. **Chính sách Lưu giữ Dữ liệu (Data Retention):**
   - **Audio thô (Raw WAV/PCM):** Mặc định **không lưu vĩnh viễn** sau khi STT xong (xóa khỏi bộ nhớ tạm ngay sau khi phiên kết thúc; chỉ lưu nếu user bật opt-in phục vụ debug/đánh giá).
   - **Lịch sử hội thoại text (`core.messages`):** Lưu tối đa 90 ngày (có thể cấu hình xóa thủ công bất cứ lúc nào).
   - **Audit Logs (`core.audit_logs`):** Lưu 180 ngày phục vụ truy vết bảo mật.
3. **Lan truyền Xóa dữ liệu (Deletion Propagation Java → Python):**
   - Khi người dùng xóa một tài liệu học tập hoặc xóa tài khoản trên Java, Java đánh dấu `DELETING` ở schema `core` và gọi `DELETE /internal/v1/rag/documents/{id}` (hoặc `/internal/v1/tenants/{tenantId}/data`) sang Python để xóa vector tương ứng trong schema `ai` (kèm cơ chế outbox/retry nếu Python tạm gián đoạn).
4. **Quản lý Secrets:** Tuyệt đối không lưu API key trong mã nguồn hay Git; dùng `.env` (dev) và Docker Secrets / Vault / CI Secrets Manager (staging/prod).

---

## 5. Quản lý Giấy phép Mã nguồn mở (Open-Source License Management & Attribution)
- Sử dụng công cụ kiểm tra license ở CI (`mvn license:aggregate-third-party-report`, `pip-licenses`, `license-checker` cho npm) trước khi phát hành.
- Ưu tiên các thư viện có giấy phép thân thiện: **Apache 2.0, MIT, BSD-2/3-Clause**.
- Tránh đưa thư viện **GPL/AGPL** vào mã nguồn lõi nếu không muốn bị ràng buộc công khai toàn bộ mã nguồn sản phẩm (riêng công cụ chạy độc lập như Mosquitto EPL-2.0/EDL-1.0 hoặc PostgreSQL License hoàn toàn an toàn khi chạy dạng container dịch vụ).
- Mọi thành phần tham khảo từ cộng đồng (ví dụ kiến trúc tham chiếu giao thức từ Xiaozhi AI) phải được ghi nhận rõ nguồn gốc tại tài liệu nghiên cứu và tệp `NOTICE`/`ATTRIBUTION` khi phát hành.
