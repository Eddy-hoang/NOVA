# Công việc còn lại

| Ưu tiên | Mô tả, module và nguyên nhân | Ảnh hưởng / dependency | Hướng xử lý và tiêu chí đóng | Cần chủ dự án |
| --- | --- | --- | --- | --- |
| P0 | Robot thật chưa có Voice Phase A và ACK/soak end-to-end | Thiếu tenant dev đang ghép, listener LAN, test ngoại vi và phiên nghe thực | Dùng môi trường đã được cấp quyền, chạy từ PTT/mic tới loa, kiểm ACK và reconnect, soak tối thiểu theo ledger | Có, board/tenant/phản hồi nghe |
| P0 | OTA chạy trên host/build, chưa kiểm sandbox phần cứng, chữ ký ảnh cần ràng buộc | Có thể không recover trong lỗi nguồn/ảnh; phụ thuộc backup và board thử | Ký artifact, kiểm SHA/chữ ký, thử slot A/B fault và khôi phục có log | Có, quyết định riêng về flash/OTA |
| P0 | Remote CI, DB restore và Android signing release | Artifact chưa có quy trình phát hành tin cậy | CI xanh trên đúng commit, offline restore kiểm dữ liệu/roles, ký bản Android qua key management | Có ở signing và quyền release; không cần cho kiểm thử nội bộ |
| P1 | LCD, camera, nút, vỏ và nguồn chưa đo | Guard giữ tắt, STL chỉ concept | Đo pinout/cơ khí, kiểm luồng LCD/camera/PTT, xác nhận tản nhiệt và vỏ lắp thử | Có, cần thiết bị mẫu |
| P1 | RAG PDF và đánh giá semantic, Vision provider thật | Web có text/ảnh; pgvector full và corpus tiếng Việt còn mở | Bộ corpus có quyền sử dụng, Recall@k và citation correctness, thực hiện xóa chéo store; xác nhận OCR với ảnh nguồn | Có với quota/provider và nguồn tài liệu thật |
| P1 | Quiz live trả HTTP 400 do difficulty Java/Python khác casing. [Kết quả Learning](09-learning-acceptance.md) | Người dùng không sinh được quiz trong luồng đã thử. Số lượng câu và thẻ tối đa cũng lệch hợp đồng | Đồng bộ enum và giới hạn, hồi quy tạo → nộp → lưu điểm → analytics với Java và FastAPI thật ở mock mode | Không |
| P1 | npm advisory ở react-router/zod runtime, Vitest/tinypool trong môi trường dev. [Kết quả](evidence/results.md) | Cần đánh giá reachability và phiên bản sửa trong từng mặt triển khai | Nâng phiên bản tương thích sau khi triage, chạy lại Web/CI và audit phụ thuộc | Không |
| P1 | Sensor driver, background automation và scheduler | Ngưỡng có metadata, chưa đủ luồng sensor → rule → ACK/audit | Driver đọc đã hiệu chuẩn, xác định debounce/cooldown và test simulator, xác minh trên tải DC phù hợp | Có để kiểm phần cứng; backend/QA làm độc lập |
| P1 | Phạm vi mobile thiếu và nghiệm thu trên điện thoại | Nền tảng chưa ngang Web, audio/camera ổn định chưa biết | Validate mic/camera, QR, app restart, network reconnect, bổ sung scope theo roadmap | Có, thiết bị Android |
| P1 | Token WS lifecycle và đánh giá dependency | Rủi ro phiên kéo dài/log token và các advisory chưa triage | Khoanh origin, test expiry/reconnect, rà advisory dependency từng runtime | Phần kỹ thuật làm độc lập |
| P2 | Đồng bộ docs trạng thái, quan sát hệ thống, performance | README/CHANGELOG còn lịch sử; thiếu số đo tải | Cập nhật sau chứng cứ, đo tải/latency/fault, set SLO/alerts | Không |
| P2 | Voice Phase B | Phụ thuộc benchmark Phase A thật trong ledger | Có corpus voice/noise, chứng minh wake word/VAD, streaming, Opus, barge-in/AEC theo stage | Có ở chuẩn âm thanh và đo thật |
| P3 | So sánh GPU/FPS và thiết kế 3D tinh chỉnh | Không chặn demo WebGL bằng fixture | Đo FPS theo GPU/browser, kiểm WebGL fallback và model tối ưu | Không nếu chỉ browser |

P0 ở trang này là mức độ chặn phát hành. Mức bảo mật P0–P4 được đánh giá riêng trong [báo cáo bảo mật](11-security-acceptance.md).
