# Giáo trình 05: ESP32-S3, FreeRTOS, I2S, SPI, DMA, GPIO & Giao thức MQTT / WebSocket / REST

> **Trạng thái áp dụng trong NOVA:** Giáo trình nền tảng cho `firmware/robot` (Phase 1 & 4) và `apps/backend` (Phase 2).

**Thực hành** · [Theo dõi lệnh MQTT và ACK](07-lenh-bat-den.md) · [Bản đồ dự án](../README.md)

---

## 1. Vi điều khiển ESP32-S3 & Hệ điều hành Thời gian thực FreeRTOS
- **ESP32-S3-WROOM-1-N16R8-CAM:** Chip lõi kép Xtensa LX7 (240 MHz), tích hợp Wi-Fi 4, Bluetooth 5 LE, **16MB Flash** và **8MB Octal PSRAM** (cần thiết để đệm khung ảnh camera, màn hình LVGL và buffer âm thanh).
- **FreeRTOS:** Hệ điều hành nhúng chia CPU thành nhiều **Task** chạy đồng thời theo độ ưu tiên (ví dụ `audio_capture_task` ưu tiên cao trên Core 1, `network_ws_task` và `lvgl_ui_task` trên Core 0) và trao đổi dữ liệu an toàn qua **Queue** hoặc **RingBuffer**.

---

## 2. Giao tiếp Phần cứng: GPIO, I2S, SPI & DMA
- **GPIO (General-Purpose Input/Output):** Chân vào/ra số. *Cảnh báo đặc biệt trên ESP32-S3 N16R8:* Tuyệt đối tránh `GPIO35–37` (chiếm bởi Octal PSRAM), thận trọng với `GPIO19/20` (USB D-/D+) và `GPIO45` (Strapping pin chọn điện áp Flash `VDD_SPI`).
- **I2S (Inter-IC Sound):** Chuẩn bus nối tiếp chuyên truyền âm thanh số giữa ESP32-S3 và Micro (`INMP441`) hoặc Ampli Loa (`MAX98357A`) bằng 3 đường tín hiệu: `BCLK` (Bit Clock), `WS/LRC` (Word Select - chọn kênh trái/phải) và `SD/DIN` (Dữ liệu).
- **SPI (Serial Peripheral Interface):** Bus tốc độ cao (20–80 MHz) dùng để đẩy pixel lên màn hình LCD (`MOSI`, `SCLK`, `CS`, `DC`).
- **DMA (Direct Memory Access):** Bộ chuyển dữ liệu trực tiếp từ ngoại vi (I2S/SPI/Camera) vào RAM/PSRAM mà **không bắt CPU phải chép từng byte**, giúp CPU rảnh tay xử lý Wi-Fi và LVGL mượt mà.

---

## 3. Ba Giao thức Mạng trong NOVA: REST API, WebSocket & MQTT

```mermaid
flowchart TB
    Dev["ESP32-S3 / Web / Mobile"]
    Dev -->|"1. REST API (HTTPS)<br/>Đăng nhập, lấy danh sách thiết bị"| Java["Spring Boot"]
    Dev <-->|"2. WebSocket (WSS)<br/>Kênh giữ kết nối liên tục 2 chiều<br/>Audio frames & Đồng bộ UI tức thì"| Java
    Dev <-->|"3. MQTT/TLS (Pub/Sub)<br/>Điều khiển đèn, ACK, Telemetry nhẹ"| Mosq["Mosquitto Broker"] <--> Java
```

| Giao thức | Bản chất | Khi nào NOVA sử dụng? |
| :--- | :--- | :--- |
| **REST API (HTTP)** | Request → Response ngắn hạn | Đăng nhập JWT, provision robot, CRUD thiết bị, tạo Pomodoro, tải lịch sử. |
| **WebSocket (WSS)** | Kết nối TCP bền vững 2 chiều (Full-duplex) | Đẩy đồng hồ Pomodoro & trạng thái thiết bị realtime lên Web/Mobile; truyền Audio frames từ Robot. |
| **MQTT** | Publish/Subscribe cực nhẹ qua Broker (Mosquitto), có **QoS 0/1/2**, **Retain** và **Last Will & Testament (LWT)** | Điều khiển IoT (`command`/`ack`), trạng thái thiết bị (`state`), telemetry cảm biến, phát hiện mất điện/rớt mạng (`lwt`). |

### Giải thích nhanh MQTT QoS, Retain & LWT
- **QoS 0 (At most once):** Bắn và quên — dùng cho `telemetry` nhiệt độ mỗi 10 giây (mất 1 gói không sao).
- **QoS 1 (At least once):** Đảm bảo gói tin tới ít nhất 1 lần (có `PUBACK`) — dùng cho `command` bật đèn và `ack` (kèm `commandId` để chống bật lặp).
- **Retain = true:** Broker giữ lại bản tin cuối cùng trên topic `state` để khi App/Backend mới kết nối lại nhận được ngay trạng thái mới nhất.
- **LWT (Last Will & Testament):** Di chúc gửi sẵn lên Broker; nếu thiết bị mất mạng đột ngột không kịp chào tạm biệt, Broker tự động đăng bản tin `OFFLINE` lên topic `.../lwt`.

---

## 4. Lỗi thường gặp & Nguồn tham khảo
- **Lỗi thường gặp:** Gọi hàm blocking (`vTaskDelay` dài hoặc network call) trong callback của LVGL hoặc ngắt (ISR) làm treo UI/Watchdog Reset.
- **Nguồn tham khảo:** [ESP-IDF Programming Guide (ESP32-S3)](https://docs.espressif.com/projects/esp-idf/en/latest/esp32s3/), [MQTT v5.0 Specification](https://docs.oasis-open.org/mqtt/mqtt/v5.0/mqtt-v5.0.html), [Spring Integration MQTT](https://docs.spring.io/spring-integration/reference/mqtt.html).
