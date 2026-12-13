# Quyết định phát hành NOVA v1.0

**HOLD — NOVA hiện phù hợp demo có kiểm soát.** Đếm 10 cổng bắt buộc trong phạm vi review, mỗi cổng bằng một phiếu. PASS trọn cổng mới tính. Các nhóm bị chặn theo Master Plan có thể tiến triển từng phần nhưng không được dùng phần đạt để ghi PASS toàn cổng.

| Gate | Tiêu chí đóng | Hiện trạng |
| --- | --- | --- |
| G1 | Kiến trúc và hợp đồng phù hợp PRD/ADR, validator và OpenAPI hợp lệ | PASS |
| G2 | Backend phụ thuộc Java/PostgreSQL, auth/tenant, regression tích hợp | PASS cục bộ |
| G3 | Web build/luồng chính, bằng chứng browser và hồi quy ổn định | Mở. Có browser smoke, một lượt Vitest timeout và advisory cần xử lý |
| G4 | Voice Phase A từ mic board, người nghe xác nhận và số đo | BLOCKED |
| G5 | Robot/ngoại vi, ACK thật, pairing/WSS/reconnect/soak | BLOCKED |
| G6 | Mobile đạt Android runtime ổn định và artifact ký release | BLOCKED |
| G7 | Smart Hub đạt simulator/thiết bị thật, sensor rule/ACK và audit | Mở |
| G8 | RAG/Learning/Vision đủ source/citation/isolation, dữ liệu thật và đánh giá | FAIL live Quiz. Text/citation, isolation, flashcard và analytics trong môi trường mock/in-memory đạt |
| G9 | Digital Twin đồng bộ robot thật và vỏ đo lắp; OTA verify/rollback/recovery | BLOCKED |
| G10 | Clean release commit, CI từ xa, signing, backup/restore, staging/observability và chấp nhận chủ dự án | BLOCKED |

Tỷ lệ release gate **2/10 (20%)** theo tiêu chí trên. Số này khác tỷ lệ chức năng chạy được trong [ma trận](02-product-capability-matrix.md). Git HEAD 63cec23; thay đổi hiện nằm trong working tree. Không commit, push, triển khai public hay phát hành trong nhiệm vụ audit.

Các điều kiện thực sự cần chủ dự án gồm board được phép nghiệm thu, quyền dùng tenant đã ghép robot, thiết bị Android thật và quyết định ký/phát hành. Trigger nền, độ ổn định UI, khắc phục advisory và kiểm thử tích hợp bổ sung vẫn là việc kỹ thuật. [Backlog](15-remaining-work.md)
