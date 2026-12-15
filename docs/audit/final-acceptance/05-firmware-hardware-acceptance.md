# Firmware và robot vật lý

| Hạng mục | Bằng chứng trực tiếp hoặc lịch sử | Cấp và giới hạn |
| --- | --- | --- |
| Boot, Flash 16 MB, PSRAM 8 MB, FreeRTOS | Báo cáo read-only, boot log thực tế trên `COM11` và bản build `nova_robot.bin` mới nhất (`2,862,064 bytes`, `2026-12-15`) | PHYSICAL_VERIFIED cho board `COM11`; bản build mới nhất (`2,862,064 bytes`) cần flash lại để nhận thêm `SHOW_POMODORO`/`NOTIFY` |
| NVS và Wi-Fi, diagnostics | UART thấy provisioned và Wi-Fi; thông tin nhận dạng nhạy cảm đã lọc | PHYSICAL_VERIFIED |
| INMP441 & MAX98357A (Audio PTT) | Thu 32.000 mẫu không clip (`chosen=L`), bấm nút BOOT (`GPIO0`) nói chuyện với AI Engine và nghe phản hồi loa thực tế (`2026-12-14`) | PHYSICAL_VERIFIED cho đàm thoại tiếng Việt Push-to-Talk; chưa đo chỉ số WER chính thức trên tập ghi âm mở rộng |
| GPIO, LCD SPI (`ST7789 240×240`) | `CONFIG_NOVA_LCD_ENABLE_ST7789=y`, `CONFIG_NOVA_LCD_INVERT_COLOR=n`, hiển thị 9 biểu cảm + overlay Pomodoro `MM:SS` & Notification Banner trong `nova_emotion.c` | PHYSICAL_VERIFIED cho biểu cảm ST7789; overlay Pomodoro/Notify đã compile trong `nova_robot.bin`, chờ flash nghiệm thu trực quan |
| OV3660, `esp-who`, nút vật lý PTT (`GPIO0`) | `CONFIG_NOVA_CAMERA_VERIFIED=y`, `CONFIG_NOVA_EDGE_VISION_ENABLE=y`; đã bấm BOOT PTT và chụp ảnh thật (`see describe`, `face_scan`) | PHYSICAL_VERIFIED trên `COM11` (2026-12-14..15) |
| Pairing, token thiết bị, revocation | Java + simulator, đối chiếu API | SIMULATOR/INTEGRATION; cần tenant đã ghép board để tái nghiệm thu |
| WS và heartbeat | Lịch sử LAN cho ws=1, audit UART mới trong evidence | PHYSICAL_VERIFIED cho kết nối LAN lịch sử; WSS trên board chưa đạt chứng cứ |
| Reconnect, online/offline, SET_VOLUME/SET_BRIGHTNESS ACK | Host/C, Testcontainers, Compose WSS qua simulator | SIMULATOR_VERIFIED; soak và tác động remote thật còn mở |
| Voice người thật, điều khiển IoT và đồng bộ Web | Robot PTT nói chuyện thực tế + IoT node `ESP32-WROOM-32` (`GPIO 27/26`) bật/tắt đèn & quạt qua `esp_http_bridge.py` (`ACKNOWLEDGED`) + Web Vision Gallery | PHYSICAL_VERIFIED trên LAN cục bộ; soak test 2h/8–24h và WSS từ xa còn mở |
| Xiaozhi backup | Đối chiếu tệp raw 16 MB theo [Phase 4](../../00-project-status/phase-4-completion-report.md) và evidence | Backup có tại máy; restore chưa chạy |
| OTA | Manifest Java; HTTPS UART, kích thước, SHA-256, app slot và policy pending 90 giây | Build/host test. Chưa truyền ảnh, xác nhận boot/rollback hoặc recovery trên board |

Không đo lại công suất USB power meter hoặc độ nóng trong đợt này. Các thông số chưa đo giữ `TBD / Verification Required`. Cập nhật ngày `2026-12-15` theo bằng chứng thực tế trên `COM11` và `ESP32-WROOM-32`. [Kit Datasheet](../../05-engineering/hardware-kit-datasheet.md) · [Pin map](../../../hardware/pin-mapping/esp32-s3-n16r8-cam-pinmap.md) · [Mã OTA](../../../firmware/robot/main/nova_ota.c) · [Biên nhận artifact và UART](evidence/results.md)
