# ADR-013: Chiến lược Phát triển Simulator-First Trước Khi Tích hợp Phần cứng Thật

## Status
Accepted (2026-12-01)

## Context
Việc chờ đợi phần cứng ESP32-S3 hoàn thiện mạch và driver màn hình/camera/loa mới phát triển Backend, AI và Web/Mobile sẽ làm nghẽn tiến độ và khó tái hiện lỗi tự động trong CI.

## Decision
Áp dụng chiến lược **Simulator-First**: xây dựng `tools/robot-simulator` và `tools/iot-simulator` nói đúng giao thức WSS, Audio Frame và MQTT/TLS như phần cứng thật ngay từ Phase 2, trước khi nạp firmware lên ESP32-S3 ở Phase 4.

## Alternatives
1. **Phát triển trực tiếp trên mạch thật ngay từ ngày đầu:** Chậm vòng lặp build-flash-monitor, không chạy được trong GitHub Actions CI.

## Rationale
Tách được rủi ro phần mềm khỏi rủi ro phần cứng; đảm bảo Backend và AI có thể test tự động E2E liên tục.

## Consequences
- **Tích cực:** Tăng tốc độ phát triển Web/Mobile/Backend/AI, dễ tạo test tải và benchmark.
- **Tiêu cực:** Cần giữ simulator đồng bộ tuyệt đối với protocol specs khi chỉnh sửa firmware.

## References
- [Simulation & Digital Twin](../05-engineering/simulation-and-digital-twin.md)
