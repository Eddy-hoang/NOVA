# Infrastructure Setup — Cấu hình Hạ tầng Docker Compose (Phase 1)

> **Tệp cấu hình:** [docker-compose.yml](../../infrastructure/docker-compose.yml)  
> **Trạng thái hiện tại:** Đã tạo và validate cú pháp (`docker compose config`). Chưa khởi chạy container vì Docker Desktop daemon đang tắt lúc kiểm tra.

---

## 1. Thành phần Hạ tầng

| Dịch vụ | Image | Cổng Bind Local | Named Volume | Health Check |
| :--- | :--- | :---: | :--- | :--- |
| **PostgreSQL + pgvector** | `pgvector/pgvector:pg16` | `127.0.0.1:5432` | `nova_pg_data` | `pg_isready` |
| **Mosquitto MQTT** | `eclipse-mosquitto:2` | `127.0.0.1:1883` | `nova_mosquitto_data`, `nova_mosquitto_log` | `mosquitto_sub $SYS` |
| **Redis *(Optional profile: `cache`)*** | `redis:7-alpine` | `127.0.0.1:6379` | `nova_redis_data` | `redis-cli ping` |

### Bảo mật Hạ tầng Bắt buộc
- Tất cả cổng chỉ bind vào **`127.0.0.1`**, không mở ra `0.0.0.0` (public LAN/Internet).
- Script [01-init-schemas-and-roles.sh](../../infrastructure/postgres/init/01-init-schemas-and-roles.sh) tạo sẵn extension `vector` và 4 role tách biệt:
  - `nova_core_migrator` & `nova_core_app` (chỉ truy cập `core`).
  - `nova_ai_migrator` & `nova_ai_app` (chỉ truy cập `ai`).
- Mosquitto cấu hình `allow_anonymous false` kèm [acl.conf](../../infrastructure/mosquitto/config/acl.conf). Mọi rule thiết bị trong `acl.conf` **bắt buộc gắn cứng cặp `tenantId/deviceId`**, không dùng `+` cho `tenantId`.
- Docker healthcheck của Mosquitto đăng nhập bằng tài khoản tối thiểu quyền `nova_healthcheck` (`topic read $SYS/broker/uptime`) và **không fallback sang `pgrep`**, đảm bảo chỉ báo `healthy` khi xác thực MQTT hoạt động thật.

---

## 2. Hướng dẫn Khởi chạy & Xác minh (Khi bắt đầu Phase 2)
1. Sao chép `.env.example` thành `.env` tại `d:\AIOT\.env` và đổi toàn bộ giá trị `CHANGE_ME_*` (bao gồm thử nghiệm mật khẩu có ký tự đặc biệt như dấu nháy đơn `'` để xác nhận init script không lỗi SQL).
2. Tạo tệp `passwd` cho Mosquitto (lưu ý dùng `docker run --rm -it` cho `mosquitto_passwd -c`) theo hướng dẫn tại [mosquitto/config/README.md](../../infrastructure/mosquitto/config/README.md), tạo đủ `nova_backend_svc`, `nova_healthcheck` và tài khoản thiết bị mẫu.
3. Bật **Docker Desktop** trên Windows.
4. Chạy hạ tầng lõi trên volume mới:
   ```powershell
   docker compose --env-file d:\AIOT\.env -f d:\AIOT\infrastructure\docker-compose.yml up -d
   docker compose --env-file d:\AIOT\.env -f d:\AIOT\infrastructure\docker-compose.yml ps
   ```
5. Kiểm tra role DB phân tách: thử kết nối bằng `nova_core_app` và chạy `SELECT * FROM ai.ai_documents` → phải bị PostgreSQL từ chối (`permission denied for schema ai`).
6. Kiểm tra regression ACL MQTT 2 chiều: cùng một tài khoản thiết bị phải publish được vào đúng `tenantId/deviceId` của mình và bị từ chối khi publish vào cùng `deviceId` dưới `tenantId` khác.
