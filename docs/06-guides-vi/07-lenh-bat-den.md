# 07 · Từ nút bật đèn đến phản hồi thiết bị

[Bản đồ dự án](../README.md) · [Bài tiếp theo — AI và dữ liệu](08-ai-va-du-lieu.md)

**Mục tiêu** · Giải thích vì sao giao diện có thể hiện “đang chờ” dù yêu cầu HTTP đã thành công. Ví dụ hợp đồng thuộc **Phase 0 · Design-Only / Planned**. Các liên kết dẫn tới mã và test để tự đối chiếu.

## Ba kênh liên lạc

- **HTTP** hoạt động theo cặp yêu cầu và phản hồi. Web gửi yêu cầu tạo lệnh, sau đó có thể hỏi trạng thái bằng một yêu cầu khác.
- **MQTT** chuyển thông điệp qua một máy chủ trung gian (*broker*), ở đây là Mosquitto. Thiết bị đăng ký nhận tin trên một chủ đề (*topic*). Java gửi tin đến chủ đề tương ứng mà không cần biết địa chỉ IP của đèn.
- **WebSocket** giữ kết nối mở để máy chủ có thể chủ động báo thay đổi. Với bài này hãy xem riêng nút `Check ACK`, vì nó minh họa cách hỏi lại qua HTTP. WSS là WebSocket có mã hóa TLS.

**ACK** viết tắt của *acknowledgement*, phản hồi xác nhận. Ở đây ta cần kết quả do ứng dụng trên thiết bị báo về. Xác nhận chuyển tin ở tầng MQTT chỉ cho biết tiến độ chuyển tin.

```mermaid
sequenceDiagram
    participant W as Web
    participant J as Java
    participant DB as PostgreSQL
    participant M as Mosquitto
    participant D as Đèn
    W->>J: TURN_ON và khóa chống gửi trùng
    J->>J: Kiểm tra quyền và khóa
    J->>DB: Lưu lệnh PENDING_ACK và nhật ký
    DB-->>J: Commit
    J->>M: Gửi lệnh kèm commandId
    J-->>W: 202 Accepted và commandId
    M->>D: Chuyển lệnh
    D->>M: ACK kèm commandId và kết quả
    M->>J: Chuyển ACK
    J->>DB: Cập nhật kết quả
    W->>J: Check ACK theo commandId
    J-->>W: ACKNOWLEDGED nếu thiết bị báo SUCCESS
```

Sơ đồ chọn một thứ tự dễ quan sát. ACK có thể đến rất nhanh, thậm chí trước khi trình duyệt nhận phản hồi HTTP. Nếu bấm kiểm tra quá sớm bạn vẫn có thể thấy `PENDING_ACK`.

## Đọc mã theo thứ tự gọi

### 1. Trình duyệt tạo yêu cầu

Tìm `.sendCommand(` trong [IotPage.tsx](../../apps/web/src/pages/IotPage.tsx), sau đó mở `devicesApi.sendCommand` trong [api.ts](../../apps/web/src/lib/api.ts). Trang chọn hành động, còn API client đóng gói đường dẫn, header và nội dung. Ví dụ rút gọn, đã lược bỏ thông tin đăng nhập và dùng ký hiệu thay cho UUID (mã định danh duy nhất).

```http
POST /api/v1/devices/{deviceId}/commands HTTP/1.1
Content-Type: application/json
X-Idempotency-Key: {key}

{"action":"TURN_ON","parameters":{}}
```

| Mã | Ai tạo hoặc cung cấp? | Dùng để làm gì? |
| --- | --- | --- |
| `tenantId` | Java lấy từ ngữ cảnh đăng nhập | Giới hạn dữ liệu theo không gian quản lý (*tenant*) |
| `deviceId` | Web chọn từ danh sách | Chỉ định đèn đích, Java phải kiểm tra quyền |
| `X-Idempotency-Key` | Client tạo cho một ý định | Nhận biết lần gửi lại cùng yêu cầu |
| `commandId` | Java tạo cho lệnh mới | Ghép ACK với bản ghi và tra cứu trạng thái |

### 2. Java tiếp nhận và quyết định

Mở [IotDeviceController.sendCommand](../../apps/backend/src/main/java/com/nova/iot/IotDeviceController.java). Ghép `@RequestMapping` trên lớp và `@PostMapping` trên phương thức để có đường dẫn đầy đủ. `@RequestHeader` lấy khóa, `@RequestBody` đọc JSON và `@Valid` yêu cầu kiểm tra các ràng buộc đã khai báo. `CurrentUser.from(authentication)` lấy ngữ cảnh người gọi.

Tiếp tục tới [IotDeviceService.sendCommand](../../apps/backend/src/main/java/com/nova/iot/IotDeviceService.java). Phân biệt ba vai trò trong Spring.

| Thành phần | Trách nhiệm trong ví dụ |
| --- | --- |
| Controller | Chuyển HTTP thành tham số Java, quy định HTTP `202 Accepted` |
| Service | Kiểm tra thiết bị, xử lý lặp, đặt hạn và quyết định có gửi MQTT |
| [Repository](../../apps/backend/src/main/java/com/nova/iot/DeviceCommandRepository.java) | Tìm và lưu [DeviceCommand](../../apps/backend/src/main/java/com/nova/iot/DeviceCommand.java) trong cơ sở dữ liệu |

*Idempotency* là khả năng gửi lại cùng yêu cầu mà tránh lặp tác động. Khi đã tìm thấy khóa trên cùng tenant và thiết bị, nhánh `shouldPublish=false` trả bản ghi cũ. Khóa thuộc thiết bị hoặc tenant khác dẫn tới xung đột `409` nếu đi đến bước so khóa. Nhánh này không so lại nội dung hành động. Nếu đổi từ bật sang tắt, hãy tạo khóa mới. Bấm nút lần nữa có thể sinh khóa mới, khác với thử lại một yêu cầu bị mất phản hồi.

### 3. Lưu trước, gửi sau

Tìm `transactionTemplate.execute`. *Transaction* (giao dịch) gom việc ghi lệnh và nhật ký thành một đơn vị. Trong luồng trực tiếp từ controller, Java đợi giao dịch hoàn tất (*commit*) rồi gọi `publishDeviceCommand`. Nếu gửi trước, một ACK nhanh có thể quay về khi kết nối cơ sở dữ liệu xử lý ACK chưa nhìn thấy lệnh.

Đổi lại, tiến trình có thể dừng giữa commit và gửi MQTT. Bản ghi `IOT_COMMAND_DISPATCHED` được ghi trong giao dịch nên chỉ riêng dòng này chưa chứng minh đèn nhận lệnh. Khi điều tra, đối chiếu thêm ACK. Một hướng mở rộng là *transactional outbox*, lưu cả việc cần gửi trong giao dịch rồi có tiến trình đọc và gửi lại. Cách đó tăng chi phí vận hành và vẫn cần xử lý tin trùng.

### 4. Ghép ACK và đọc kết quả

Trong cùng service, tìm `handleMqttAck`. So sánh `deviceId` trên topic và trong nội dung, sau đó tìm lệnh theo cả tenant, thiết bị và mã lệnh. Nhờ vậy một ACK của đèn B mang mã lệnh của đèn A không được áp vào A. Xem thêm [cấu hình nhận MQTT](../../apps/backend/src/main/java/com/nova/integration/mqtt/MqttIntegrationConfig.java).

| Trạng thái | Diễn giải | Nên làm gì? |
| --- | --- | --- |
| `PENDING_ACK` | Chưa có kết quả được ghi | Dùng `Check ACK` để hỏi lại |
| `ACKNOWLEDGED` | Thiết bị báo `SUCCESS` | Xem thêm trạng thái hoặc quan sát đèn nếu cần xác minh vật lý |
| `FAILED` | ACK được xử lý với kết quả khác `SUCCESS` | Kiểm tra hành động và khả năng thiết bị |
| `TIMEOUT` | Đã quá hạn khi kiểm tra lệnh đang chờ hoặc xử lý ACK muộn | Đối chiếu trạng thái thực tế trước khi gửi tiếp |

Xem `getCommandStatus` để thấy việc đọc có thể đánh dấu quá hạn. Mất ACK và mất lệnh đều có thể dẫn đến timeout. Trong trường hợp mất ACK, đèn có thể đã sáng.

## Tự kiểm chứng

Mở [robots-iot.test.tsx](../../apps/web/src/__tests__/robots-iot.test.tsx), tìm `dispatches IoT ON/OFF`. Dự đoán điều kiện nào sẽ hỏng nếu giao diện chuyển xanh ngay sau `202`. Đối chiếu hai lệnh `findByText` trước và sau thao tác `Check ACK`. Sau đó xem [IotCommandIntegrationTest](../../apps/backend/src/test/java/com/nova/iot/IotCommandIntegrationTest.java) để tìm tình huống trùng khóa và truy cập khác tenant. [Bài 09](09-thuc-hanh-local.md) chỉ cách chạy và nhận biết test bị bỏ qua.
