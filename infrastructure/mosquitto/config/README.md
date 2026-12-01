# Mosquitto Local Authentication & ACL Setup

Tệp `passwd` chứa hash mật khẩu không được commit lên Git. Trước khi khởi chạy Mosquitto trong Phase 2, tạo tệp `passwd` cục bộ bằng container Mosquitto:

```powershell
# 1. Tạo tệp passwd và tài khoản dịch vụ cho Java Backend (cần -it để nhập mật khẩu tương tác)
docker run --rm -it -v "${PWD}\infrastructure\mosquitto\config:/mosquitto/config" eclipse-mosquitto:2 `
  mosquitto_passwd -c /mosquitto/config/passwd nova_backend_svc

# 2. Tạo tài khoản tối thiểu quyền cho Docker healthcheck (khớp MQTT_HEALTHCHECK_PASSWORD trong .env)
docker run --rm -it -v "${PWD}\infrastructure\mosquitto\config:/mosquitto/config" eclipse-mosquitto:2 `
  mosquitto_passwd /mosquitto/config/passwd nova_healthcheck

# 3. Thêm tài khoản mẫu cho thiết bị/simulator (và thêm block ACL gắn đúng cặp tenantId/deviceId vào acl.conf)
docker run --rm -it -v "${PWD}\infrastructure\mosquitto\config:/mosquitto/config" eclipse-mosquitto:2 `
  mosquitto_passwd /mosquitto/config/passwd 22222222-2222-4222-8222-222222222222
```

## Kiểm tra Đăng nhập & Regression Test ACL 2 chiều (Phase 2)
Sau khi bật container `nova-mosquitto`:
1. **Kiểm tra đăng nhập tài khoản vừa tạo:**
   ```powershell
   docker exec nova-mosquitto mosquitto_sub -h 127.0.0.1 -p 1883 -u nova_healthcheck -P "<HEALTHCHECK_PASS>" -t '$SYS/broker/uptime' -C 1 -W 3
   ```
2. **Kiểm tra ACL 2 chiều theo cặp `tenantId/deviceId`:**
   - **Đúng tenant (Phải thành công):** Publish bằng user thiết bị `2222...` vào `nova/4444.../devices/2222.../telemetry`.
   - **Sai tenant cùng tài khoản (Phải bị từ chối):** Publish bằng cùng user `2222...` vào `nova/9999.../devices/2222.../telemetry` và kiểm tra log/subscriber `nova_backend_svc` không nhận được bản tin.
