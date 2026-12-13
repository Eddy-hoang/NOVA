# Phạm vi, địa chỉ và dữ liệu audit

- HEAD local xác định qua Git, remote tham chiếu đang trùng HEAD ở lần kiểm tra status. Audit bao phủ cả working tree, gồm telemetry, OTA, Digital Twin, Mobile toolchain và CI chưa commit.
- Không có cloud AI, lệnh MQTT điều khiển thiết bị thật, flash, OTA, erase, eFuse, xóa DB/volume, commit, push hay public deployment. `docker run --rm` cho các container Java/Python audit không gắn volume mới. Testcontainers sử dụng tài nguyên thử do framework quản lý.
- Learning live dùng image backend/AI local từ checkpoint chạy trên mạng dev. Client loopback và AI mock/hash, vector store in-memory. Hai workspace ngẫu nhiên mỗi lần chạy sinh fixture tổng hợp trên DB dev. Dữ liệu của các workspace audit được giữ nguyên để đáp ứng giới hạn không xóa dữ liệu. Không đổi dữ liệu workspace thật.
- Ảnh browser được dựng bởi bundle hiện có bằng Edge headless; fixture tự sinh. Mốc Android AVD lấy từ checkpoint trước. Không dùng ảnh mô phỏng thiết kế để suy ra runtime.
- Các nguồn roadmap và checkpoint có thể lệch với runtime. Số package/REST/table dựa trên inventory tái tạo được; phạm vi app động như Actuator/WSS được mô tả riêng. Dependency advisory là snapshot npm, không thay thế đánh giá reachability/SBOM.
