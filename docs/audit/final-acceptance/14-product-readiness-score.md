# Mức độ hoàn thiện sản phẩm

Điểm là rubric nghiệm thu, không phải phần trăm code hoàn thành. Mỗi cột cho 0–4 điểm. 0 là vắng, 1 là khung hoặc mẫu rất hẹp, 2 là một phần chạy được, 3 là scope chính có bằng chứng nhưng còn hở, 4 là scope tiêu chí của nhóm đã đáp ứng đầy đủ ở chiều đó. Trọng số là phạm vi triển khai 35%, kiểm chứng 30%, sẵn sàng vận hành 20%, trải nghiệm và tài liệu 15%. Công thức điểm nhóm = làm tròn (35×P/4 + 30×K/4 + 20×V/4 + 15×T/4). Trung bình đều của 18 nhóm là **64.0/100**, không thay thế cổng phát hành.

| Nhóm | P | K | V | T | Điểm | Căn cứ |
| --- | --- | --- | --- | --- | --- | --- |
| Architecture | 4 | 3 | 3 | 3 | 84 | Ranh giới Java/Python và role schema có kiểm tra tích hợp; tài liệu có phần lỗi thời. |
| Backend | 4 | 4 | 3 | 3 | 91 | Testcontainers, app API; scheduler, độ ổn định và mọi endpoint còn thiếu coverage. |
| AI Engine | 3 | 3 | 2 | 2 | 66 | Hybrid có chứng cứ lịch sử, mock chạy lại; thiếu corpus thực và WER đủ lớn. |
| Firmware | 3 | 3 | 2 | 2 | 66 | ESP-IDF, host C và guard; ngoại vi và OTA runtime còn mở. |
| Physical Hardware | 2 | 2 | 1 | 1 | 41 | Board boot, UART, Wi-Fi và loopback; thiếu ngoại vi/soak. |
| Web | 4 | 3 | 2 | 3 | 79 | Đa route, Vite/Vitest/Edge, có timeout ở một lượt audit và thiếu E2E browser toàn route. |
| Mobile | 3 | 3 | 1 | 2 | 61 | APK debug và AVD; Android thật/release/feature parity còn mở. |
| IoT | 3 | 3 | 2 | 2 | 66 | MQTT, simulator, telemetry; sensor thật và trigger nền thiếu. |
| Advanced AI | 3 | 2 | 1 | 2 | 54 | Adapter/fixtures cho RAG/Vision/memory; chưa chứng minh chất lượng production. |
| Learning | 3 | 2 | 2 | 2 | 59 | RAG text và flashcard live qua mock, Quiz live trả 400, pgvector và Mobile chưa đạt. |
| Digital Twin | 3 | 3 | 2 | 2 | 66 | WebGL thực + fixture và WS sim; vỏ/board chưa đo. |
| Security | 3 | 3 | 2 | 2 | 66 | Tenant/ACL/TLS có evidence, còn chữ ký OTA, WS session và advisory. |
| Performance | 2 | 2 | 1 | 2 | 45 | Có latency/RAM nhỏ mẫu; thiếu stress và FPS mục tiêu. |
| Stability | 2 | 2 | 1 | 2 | 45 | Có reconnect và timeout regression; soak và lỗi Android còn mở. |
| Testing | 3 | 3 | 2 | 3 | 70 | Nhiều suite chạy cục bộ; một test có timeout, thiếu E2E release và remote CI. |
| Documentation | 4 | 3 | 2 | 3 | 79 | PRD/SRS/ADR và validator; README/changelog chưa cập nhật đủ. |
| Deployment | 3 | 3 | 1 | 2 | 61 | Docker/Nginx local; còn restore, signing, remote CI. |
| User Experience | 3 | 2 | 1 | 2 | 54 | Web và AVD cho demo; chưa có biên bản người dùng và test accessibility đầy đủ. |

**Mức hiện tại: Alpha tích hợp.** Có demo MVP trong môi trường được chuẩn bị, các module đã đi qua nhiều lớp và một phần robot vật lý. Thiếu lượt physical acceptance hoàn chỉnh, remote CI, bản di động release, kiểm soát OTA và nghiệm thu người dùng nên chưa đạt Beta/Release Candidate. [Ma trận năng lực](02-product-capability-matrix.md) · [Cổng phát hành](18-final-release-decision.md)
