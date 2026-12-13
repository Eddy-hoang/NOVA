# NOVA Studio Web

| Route | Giao diện, API và dữ liệu | Thao tác/lưu/lỗi và test |
| --- | --- | --- |
| / | Landing tĩnh, theme và responsive CSS | Browser render; không ghi DB |
| /login, /register | Form nối Auth REST, Zod, bearer token | Vitest thành công/lỗi/redirect; session refresh |
| /app | Dashboard số robot/device/conversations, WS | Vitest thông qua fixture; tự nạp lại dữ liệu theo sự kiện |
| /app/robots | Robot list, pairing, volume/brightness, event | Vitest form + Testcontainers/simulator cho API và ACK |
| /app/chat | Conversation, history, nhấn để thu WAV và phát TTS | Vitest Chat/WAV/quyền thiết bị fixture; chưa lặp mic thật trên mọi browser |
| /app/iot | Register, điều khiển, ACK, telemetry history | Vitest mở lịch sử, đổi metric, trạng thái pending/ACK, lỗi; API có kiểm tenant |
| /app/smart-home và /app/automations | Rooms, scenes, rule actions, runs | CRUD/run qua Java, Vitest cooldown; trigger nền chưa nối |
| /app/reminders | Tạo, lọc, hoàn tất reminders | Vitest + Java; push nhắc nền chưa xác minh |
| /app/study | Start/pause/stop Pomodoro | Vitest + Java, lưu session backend |
| /app/knowledge | Tạo tài liệu text, query/citations, memory consent, upload ảnh | Vitest/fixture + API Java, kết quả mock có nhãn; PDF và camera thật còn mở |
| /app/learning | Tutor, Quiz, Flashcards, Analytics | Vitest và Testcontainers; nội dung AI theo provider môi trường |
| /app/digital-twin | GLB, orbit, biểu cảm, OTA registry | Edge WebGL + fixture, Java robot WSS simulator tách; không update thiết bị qua nút withdraw |
| /app/settings | Profile và các thiết lập hiển thị/riêng tư trong phạm vi giao diện | Có source; chưa xác minh mọi setting có ghi dài hạn |

Các route dưới /app cần AuthProvider/RequireAuth. Trình xử lý lỗi Problem Details được dùng ở client; bằng chứng từng luồng tập trung ở Vitest và Java. Thiết kế responsive và theme có mã, chưa có ma trận browser/thiết bị đầy đủ. Ảnh chạy thực nếu có nằm trong evidence và nhãn gắn với loại dữ liệu. [Router](../../../apps/web/src/App.tsx) · [Test Web](../../../apps/web/src/__tests__) · [Evidence](evidence/results.md)

Hai điểm dễ gây hiểu nhầm khi demo. Sidebar đang ghi cố định `v1.0 RC` dù quyết định release là HOLD. Màn Quiz có UI, nhưng tạo quiz qua Java → FastAPI trả 400 trong audit live. [Sidebar](../../../apps/web/src/components/AppLayout.tsx#L119) · [Quiz live](09-learning-acceptance.md)
