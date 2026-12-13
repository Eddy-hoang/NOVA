# NOVA AIoT — Tóm tắt nghiệm thu

**NOVA hiện là Alpha tích hợp có thể demo trong môi trường dev.** Web là nơi dễ demo nhất. Nó gom hội thoại, học tập và điều khiển thiết bị qua Java Backend. Mobile Companion đã chạy đăng nhập và Dashboard realtime trên Android emulator. Robot ESP32-S3 thực đã boot, dùng Wi-Fi và chạy thu/phát loopback, còn nghiệm thu tiếng Việt người thật, LCD/camera/PTT, ACK vật lý và soak chưa đủ.

Bạn có thể mở Web sau khi chạy stack local, đăng ký workspace test, thử chat/Pomodoro/scenes, xem mẫu telemetry, dựng Digital Twin 3D và dùng simulator để nhận ACK. Learning live đã qua text, citations, flashcards và analytics với AI mock. Tạo Quiz hiện lỗi HTTP 400 vì Java và Python khác quy ước difficulty. Ảnh Vision và AI mock chỉ demo tích hợp. Gemini, Whisper và Piper từng chạy ở Phase 3.1, chưa tái kiểm bằng cloud trong audit này.

| Chỉ số | Kết quả |
| --- | --- |
| Năng lực đã kê | 93 dòng |
| Có mã cho scope dòng | 74/93, 79,6% |
| Có test hành vi ở scope dòng | 62/93, 66,7% |
| Tích hợp, simulator, provider thật hoặc phần cứng ở scope được ghi | 53/93, 57,0% |
| Phần cứng có bằng chứng | 6/17, 35,3% |
| USER_ACCEPTED theo từng dòng | 0/93 |
| Cổng phát hành đạt đầy đủ | 2/10, 20% |

Kết quả Java 13/13, Python AI 28 pass và 3 skip, Flutter 23/23, host firmware/simulator 33/33. Web build đạt, Vitest đầu tiên 29/30 do timeout và chạy lại 30/30 dưới tải thấp hơn. Audit chụp Landing và Digital Twin từ Web đang chạy với dữ liệu kiểm thử. Advisory ở đường phát hành Web và rủi ro OTA/WS cần xử lý ở bản release.

**HOLD v1.0.** Các việc gấp nhất là nghiệm thu robot và cảm biến thật, ký/kiểm OTA, Remote CI trên commit phát hành, bản Android ký chính thức và triage dependency. Khi trình diễn, dùng [hướng dẫn](16-current-user-guide.md) và [kịch bản](17-demo-scenarios.md). Xem [phạm vi chỉ số](02-product-capability-matrix.md), [test evidence](evidence/results.md), [backlog](15-remaining-work.md) và [release decision](18-final-release-decision.md).
