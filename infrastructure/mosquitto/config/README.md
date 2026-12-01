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
   - Dùng `nova_backend_svc` subscribe cả hai topic telemetry và chờ broker xác nhận subscription. Dùng UUID đầy đủ khi chạy.
   - Dùng tài khoản thiết bị publish một bản tin có mã nhận diện riêng vào topic đúng tenant. Chỉ tiếp tục khi subscriber đã nhận đúng bản tin.
   - Giữ nguyên kết nối, tài khoản và deviceId. Publish bản tin thứ hai vào topic sai tenant bằng MQTT 5, QoS 1. Kiểm tra broker trả PUBACK “Not authorized” và subscriber không nhận bản tin thứ hai.
