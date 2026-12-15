# 09 · Chạy thử và tìm lỗi trên Windows

[Bản đồ dự án](../README.md) · [Luồng IoT](07-lenh-bat-den.md) · [Luồng AI](08-ai-va-du-lieu.md)

Chạy các khối PowerShell từ thư mục gốc có `AGENTS.md`. Chọn mức phù hợp với việc đang làm. Các địa chỉ API và schema là mốc đối chiếu **Design-Only / Planned**. Kết quả bên dưới là điều cần quan sát trên máy bạn.

## Mức 1 · Kiểm tra giao diện mà không cần dịch vụ nền

Dùng Node.js 22 và npm. Trong bản clone mới, chạy `npm.cmd --prefix apps/web ci` để cài từ [package-lock.json](../../apps/web/package-lock.json). Nếu đã có đúng dependencies, bỏ qua bước này vì `ci` tạo lại `node_modules`.

```powershell
node --version
npm.cmd --prefix apps/web test -- src/__tests__/robots-iot.test.tsx
```

[package.json](../../apps/web/package.json) định nghĩa `test` là `vitest run`. Vitest dùng môi trường giả lập trình duyệt và [test IoT](../../apps/web/src/__tests__/robots-iot.test.tsx) giả lập phản hồi mạng. Tìm `passed` ở cuối. Muốn tập trung vào một ca, chạy lại với bộ lọc.

```powershell
npm.cmd --prefix apps/web test -- src/__tests__/robots-iot.test.tsx -t "dispatches IoT"
```

Đọc phần thiết lập dữ liệu, thao tác `Turn on` và hai lần kiểm tra trạng thái. Bạn vừa kiểm tra cách giao diện diễn giải phản hồi. Để kiểm tra Java xử lý lệnh, chuyển sang mức 2.

## Mức 2 · Chạy một kiểm thử theo module

### Java Backend

Cần JDK 21, `JAVA_HOME` đúng và Docker Engine đang chạy để Testcontainers tạo môi trường tích hợp. Maven Wrapper có thể cần mạng trong lần đầu.

```powershell
java -version
docker info
Push-Location apps/backend
try {
    .\mvnw.cmd "-Dtest=IotCommandIntegrationTest" test
} finally {
    Pop-Location
}
```

Xem dòng `Tests run`, `Failures`, `Errors` và `Skipped`. [Lớp test](../../apps/backend/src/test/java/com/nova/iot/IotCommandIntegrationTest.java) dùng `disabledWithoutDocker = true` nên cần kiểm tra số test thực chạy ngay cả khi Maven báo thành công. Khi cần chạy cả module, dùng [backend-build.ps1](../../scripts/backend-build.ps1).

### Python AI Engine

Dùng Python 3.12 trở lên, ưu tiên 3.12 cho môi trường mới. [Script setup](../../scripts/ai-engine-setup.ps1) cài gói vào môi trường ảo `apps/ai-engine/.venv`. Kiểm tra Python mặc định trước khi chạy lần đầu.

```powershell
.\scripts\ai-engine-setup.ps1 -Extras test
Push-Location apps/ai-engine
try {
    .\.venv\Scripts\python.exe -m pytest tests/unit/test_phase8_rag_vision_learning.py -k rag_strict_cross_tenant_isolation
} finally {
    Pop-Location
}
```

Kỳ vọng ca kiểm tra cách ly dữ liệu giữa hai tenant đạt. Các ca khác có thể hiện `deselected` do bộ lọc `-k`. Muốn biết nguồn dữ liệu có phải PostgreSQL thật hay không, đọc phần chuẩn bị `client` trong [file test](../../apps/ai-engine/tests/unit/test_phase8_rag_vision_learning.py).

## Mức 3 · Nối Web với các dịch vụ local

Chỉ làm phần này trên môi trường phát triển riêng. Chuẩn bị Node và dependencies ở mức 1, JDK 21, Docker Desktop và Python nếu dùng AI. Cấu hình dev khác cấu hình triển khai công khai.

### Chuẩn bị một lần

1. Tạo cấu hình riêng nếu chưa có. Giữ nguyên cấu hình của máy đã cài.

   ```powershell
   if (-not (Test-Path -LiteralPath .env)) {
       Copy-Item -LiteralPath .env.example -Destination .env
   }
   ```

2. Theo [.env.example](../../.env.example), thay giá trị mẫu cho tài khoản PostgreSQL, MQTT, khóa ký JWT của người dùng và khóa nội bộ. JWT (*JSON Web Token*) là token chứa thông tin đã ký. Dùng hai khóa riêng và đúng định dạng từng biến. Để thử với dữ liệu giả, chọn `mock` cho `LLM_PROVIDER`, `STT_PROVIDER` và `TTS_PROVIDER`. Giữ khóa dịch vụ đám mây ngoài mã nguồn, ảnh chụp và biến `VITE_*` vì trình duyệt có thể đọc cấu hình Web.
3. Chuẩn bị [tài khoản Mosquitto và ACL](../../infrastructure/mosquitto/config/README.md). ACL là danh sách quyền đọc và gửi tin theo topic. Đối chiếu tài khoản backend và healthcheck với `.env`. **Chỉ dùng tùy chọn `-c` khi tạo tệp passwd lần đầu**, vì nó có thể ghi đè tài khoản sẵn có. Tài khoản thiết bị cần khớp thiết bị đang thử.
4. Nếu dùng AI, hoàn thành bước setup Python ở mức 2. Kiểm tra `INTERNAL_AI_BASE_URL` của Java trỏ đúng cổng AI.

### Khởi động và kiểm tra

Mỗi dòng chạy dịch vụ lâu dài cần cửa sổ PowerShell riêng tại gốc repo. Đợi dịch vụ trước sẵn sàng rồi mới sang dòng tiếp theo.

| Thứ tự | Lệnh | Quan sát |
| --- | --- | --- |
| 1 | `.\scripts\infra-up.ps1` | Kiểm tra `docker compose --env-file .env -f infrastructure/docker-compose.yml ps`. PostgreSQL và Mosquitto cần chạy ổn định. |
| 2 | `.\scripts\ai-engine-run.ps1` | Khi dùng AI, [script](../../scripts/ai-engine-run.ps1) mặc định mở Uvicorn tại `127.0.0.1:8000`. |
| 3 | `.\scripts\backend-run.ps1` | Đợi Spring Boot khởi động và kiểm tra HTTP bên dưới. |
| 4 | `npm.cmd --prefix apps/web run dev` | Mở [Web local](http://localhost:5173). [Vite](../../apps/web/vite.config.ts) chuyển tiếp `/api` và `/ws` tới cổng 8080. |

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/health'
```

[HealthController](../../apps/backend/src/main/java/com/nova/common/HealthController.java) trả `status`, `service` và `timestamp`. Giá trị `UP` ở đây chỉ xác nhận Java trả lời HTTP. Muốn kiểm tra ACK, tiếp tục với [IoT simulator](../../tools/iot-simulator/README.md). Muốn kiểm tra giao tiếp robot, dùng [robot simulator](../../tools/robot-simulator/README.md). Ghi rõ khi dùng giả lập. Chân camera, LCD và mức tiêu thụ điện chưa đo trên board là **TBD / Verification Required**. Đọc [checklist phần cứng](../05-engineering/hardware-verification-checklist.md) trước khi đấu nối.

### Tìm lỗi từ dấu hiệu đầu tiên

| Dấu hiệu | Kiểm tra trước | Cách khoanh vùng |
| --- | --- | --- |
| Web mở được nhưng đăng nhập lỗi | DevTools → Network, xem URL và mã HTTP | Gọi health trực tiếp. Nếu cổng Java đã đổi, so với proxy Vite. |
| HTTP 401 hoặc 403 | Phiên đăng nhập, tenant và quyền tài nguyên | Đăng nhập lại khi token hết hạn. Nếu còn 403, kiểm tra quyền trên chính thiết bị đó. |
| Broker khởi động lại liên tục | `docker logs --tail 40 nova-mosquitto` | Kiểm tra đường dẫn passwd, ACL và tên tài khoản. Che thông tin nhạy cảm khi chia sẻ log. |
| Java kết nối DB thất bại sau khi đổi mật khẩu | So cổng host và tài khoản với cấu hình lúc tạo volume | Kiểm tra thông tin khởi tạo cũ trước khi đổi lại. Giữ volume để tránh mất dữ liệu. |
| Đèn chờ ACK quá lâu | Ghi lại `commandId` và trạng thái cuối | So topic, tenant, thiết bị và ACK theo [bài 07](07-lenh-bat-den.md). |
| Lệnh trực tiếp chạy, giọng nói lỗi | Thử cùng nội dung bằng văn bản | Nếu văn bản chạy, kiểm tra thu/phát âm và STT/TTS. Nếu cả hai lỗi, kiểm tra kết nối Java ↔ Python và cấu hình provider. |

Khi xong, dừng Web, Java và Python bằng `Ctrl+C` trong từng cửa sổ. Nếu bạn đã bật hạ tầng riêng cho buổi thử, chạy [`.\scripts\infra-down.ps1`](../../scripts/infra-down.ps1) để dừng container và giữ volume.

**Bài tập** · Viết một ghi chú gồm thao tác, kết quả mong đợi, kết quả thực tế và phạm vi đã kiểm tra. Ví dụ “Test Web đi từ PENDING_ACK sang ACKNOWLEDGED sau Check ACK, dùng mock, chưa chạy broker”. Dùng ghi chú này trong [pull request](../../CONTRIBUTING.md).
