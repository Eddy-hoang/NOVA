# ADR-015: Chiến lược Tái sử dụng Mã nguồn mở & Quản lý Giấy phép

## Status
Accepted (2026-12-01)

## Context
Dự án tích hợp nhiều công nghệ (Java, Python, React, Flutter, ESP-IDF, LVGL, Three.js, Whisper). Việc không kiểm soát giấy phép mã nguồn mở hoặc tự viết lại những thứ đã có chuẩn công nghiệp sẽ gây rủi ro pháp lý hoặc lãng phí thời gian.

## Decision
- Tận dụng các thư viện chuẩn có license thân thiện (**MIT, Apache 2.0, BSD**).
- Tham khảo tư duy giao thức/nhúng từ dự án mã nguồn mở **Xiaozhi AI** nhưng thiết kế lại toàn bộ lớp Enterprise Backend (Java Spring Boot), bảo mật đa tenant, DB schema và IoT governance cho phù hợp NOVA.
- Kiểm tra license tự động trong CI (`pip-licenses`, Maven license plugin, npm license check) và duy trì ghi nhận nguồn gốc (attribution) đầy đủ.

## Alternatives
1. **Sao chép nguyên khối firmware/server từ một repo mã nguồn mở rồi sửa tên:** Không đáp ứng kiến trúc Java + Python Enterprise và dễ vướng license copyleft nếu không kiểm tra kỹ.

## Rationale
Vừa kế thừa thành tựu cộng đồng có chọn lọc, vừa đảm bảo tính nguyên bản học thuật và an toàn bản quyền.

## Consequences
- **Tích cực:** Rõ ràng đóng góp khoa học của NOVA so với các dự án tham khảo; sạch về mặt giấy phép.
- **Tiêu cực:** Cần dành thời gian kiểm tra license mỗi khi thêm dependency mới.

## References
- [Academic Research Guide](../07-research/academic-research-guide.md)
