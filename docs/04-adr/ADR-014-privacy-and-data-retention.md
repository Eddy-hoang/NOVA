# ADR-014: Chính sách Quyền riêng tư & Thời hạn Lưu trữ Dữ liệu (Privacy-by-Design)

## Status
Accepted (2026-12-01)

## Context
NOVA sử dụng micro, camera và lưu tài liệu học tập cá nhân — đây là các dữ liệu nhạy cảm cao về quyền riêng tư.

## Decision
- Audio thô không lưu vĩnh viễn mặc định (xử lý in-memory rồi hủy sau STT).
- Micro mặc định tắt ở Phase A (chỉ thu khi nhấn Push-to-Talk); Camera mặc định tắt (chỉ chụp khi người dùng yêu cầu OCR/Vision).
- Hội thoại text lưu tối đa 90 ngày; Audit Logs lưu 180 ngày; hỗ trợ người dùng xóa dữ liệu có lan truyền từ schema `core` sang schema `ai`.

## Alternatives
1. **Lưu toàn bộ file ghi âm và ảnh mãi mãi trên server:** Rủi ro rò rỉ dữ liệu cá nhân lớn và tốn dung lượng lưu trữ.

## Rationale
Bảo vệ người dùng, giảm chi phí lưu trữ và đáp ứng tiêu chuẩn đạo đức nghiên cứu AIoT.

## Consequences
- **Tích cực:** Tăng độ tin cậy của sản phẩm; giảm bề mặt rủi ro khi lộ backup.
- **Tiêu cực:** Muốn thu thập dataset giọng nói để evaluate phải bật chế độ opt-in rõ ràng.

## References
- [Security & Privacy Design](../02-architecture/security-and-privacy-design.md)
