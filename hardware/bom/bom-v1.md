# Bill of Materials (BOM v1 — Draft Phase 1)

| STT | Thành phần | Mã / Thông số | Số lượng | Trạng thái | Ghi chú |
| :---: | :--- | :--- | :---: | :--- | :--- |
| 1 | Vi điều khiển chính | `ESP32-S3-WROOM-1-N16R8-CAM` (OV3660) | 1 | Đã có (đang cắm COM11) | Cần xác minh pinout camera & Flash/PSRAM |
| 2 | Micro số I2S | `INMP441` (3.3V) | 1 | Reported | WS=1, SCK=2, SD=42 |
| 3 | Mạch khuếch đại I2S | `MAX98357A` | 1 | Reported | DIN=39, BCLK=40, LRC=41 (ưu tiên nguồn 5V) |
| 4 | Loa ngoài | `TBD` (khuyến nghị 4Ω 3W hoặc 8Ω) | 1 | `Verification Required` | Kiểm tra trở kháng & công suất thực tế |
| 5 | Màn hình LCD SPI | `TBD` controller & độ phân giải | 1 | `Verification Required` | SCL=19, SDA=20, RST=21, DC=47, CS=45, BLK=38 |
| 6 | Nút nhấn Push-to-Talk | Tactile switch (Phase A) | 1 | Khuyến nghị | Chọn GPIO an toàn sau khi xác minh camera |
| 7 | Nguồn & Cáp | USB-C data cable + Nguồn 5V >= 2A | 1 | Cần kiểm tra | Tránh dùng cổng USB dòng yếu gây brownout |
| 8 | Thiết bị đo kiểm | USB Power Meter / Đồng hồ vạn năng | 1 | Khuyến nghị | Đo sụt áp & kiểm tra GPIO45 trước khi cấp nguồn |
