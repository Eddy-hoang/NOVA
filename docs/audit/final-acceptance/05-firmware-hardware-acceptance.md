# Firmware và robot vật lý

| Hạng mục | Bằng chứng trực tiếp hoặc lịch sử | Cấp và giới hạn |
| --- | --- | --- |
| Boot, Flash 16 MB, PSRAM 8 MB, FreeRTOS | Báo cáo read-only, banner boot và artifact local | PHYSICAL_VERIFIED lịch sử; binary đang build có thể khác bản nạp |
| NVS và Wi-Fi, diagnostics | UART thấy provisioned và Wi-Fi; thông tin nhận dạng nhạy cảm đã lọc | PHYSICAL_VERIFIED |
| INMP441 | Checkpoint loopback thu 32.000 mẫu, 31.956 mẫu khác 0, clipped=0 | PHYSICAL_VERIFIED cho thu sample; chưa đo ASR tiếng Việt từ board |
| MAX98357A | Playback ESP_OK sau loopback; nhận biết âm thanh bằng tai chưa xác nhận trong checkpoint | PHYSICAL_VERIFIED cho đường code gọi playback; USER_ACCEPTED chưa có |
| GPIO, LCD SPI, cơ chế vẽ và tích hợp LVGL | Kconfig guard và tài liệu pin; chú ý GPIO19/20/45 | HOST/IMPLEMENTED; chân cụ thể, loại panel, độ phân giải và LVGL runtime cần xác minh |
| OV3660, nút vật lý, PTT | Guard/default tắt và phần tích hợp | BLOCKED; chưa chụp ảnh/nhấn PTT thật |
| Pairing, token thiết bị, revocation | Java + simulator, đối chiếu API | SIMULATOR/INTEGRATION; cần tenant đã ghép board để tái nghiệm thu |
| WS và heartbeat | Lịch sử LAN cho ws=1, audit UART mới trong evidence | PHYSICAL_VERIFIED cho kết nối LAN lịch sử; WSS trên board chưa đạt chứng cứ |
| Reconnect, online/offline, SET_VOLUME/SET_BRIGHTNESS ACK | Host/C, Testcontainers, Compose WSS qua simulator | SIMULATOR_VERIFIED; soak và tác động remote thật còn mở |
| Voice người thật, điều khiển IoT và đồng bộ Web/Mobile | Các đoạn riêng lẻ đã qua AI hybrid, simulator và AVD | Chưa có lượt người thật trên board chứng minh toàn bộ chuỗi |
| Xiaozhi backup | Đối chiếu tệp raw 16 MB theo [Phase 4](../../00-project-status/phase-4-completion-report.md) và evidence | Backup có tại máy; restore chưa chạy |
| OTA | Manifest Java; HTTPS UART, kích thước, SHA-256, app slot và policy pending 90 giây | Build/host test. Chưa truyền ảnh, xác nhận boot/rollback hoặc recovery trên board |

Không đo lại GPIO, công suất hoặc độ nóng trong đợt này. Các thông số chưa đo giữ TBD/Verification Required. Không có thao tác flash, OTA, erase hay eFuse. [Pin map](../../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md) · [Mã OTA](../../../firmware/robot/main/nova_ota.c) · [Biên nhận artifact và UART](evidence/results.md)
