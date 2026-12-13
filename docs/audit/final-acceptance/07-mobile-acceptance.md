# NOVA Mobile

| Màn/nhóm | Source và nơi lưu | Mức kiểm chứng |
| --- | --- | --- |
| Splash, onboarding, login, dashboard | Flutter, bearer REST, secure storage, WSS | AVD Android 35 lịch sử đã thấy Dashboard và Realtime Connected, widget test |
| Register, Profile, session/network | Dio và Riverpod, token secure storage, refresh/reconnect | Unit/widget test; reconnect dài hạn và trải nghiệm trên điện thoại chưa đo |
| Robot, QR, settings và pairing | Cùng REST robot, camera QR qua plugin | Có source và APK build. QR với robot vật lý và BLE end-to-end chưa nghiệm thu |
| Chat, audio record/playback | WAV 16kHz qua record/just_audio, API conversation/voice | Build và contract, chưa có lượt mic–speaker trên điện thoại |
| IoT và realtime | REST command/ACK, tenant WS | AVD thấy WS; điều khiển node thật trên điện thoại chưa nghiệm thu |
| Learning, reminders/Pomodoro, notifications | Tính năng cục bộ trên màn Learning | Có mã, build. Không đồng nhất với mô-đun Knowledge/Quiz/Flashcards/analytics trên Web |
| Automations, Scenes, Knowledge, Quiz, Flashcards | Không có route tương ứng trong router | NOT_IMPLEMENTED |
| Privacy | Secure session và quyền hệ điều hành; không thấy màn điều khiển toàn bộ privacy như Web | Kiểm thử từng quyền còn mở |

APK debug cục bộ đã được cài vào AVD và ký v2 theo checkpoint Phase 9. Lần chạy AVD từng bị ANR và hộp thoại Android Messages; lần đạt dùng render phần mềm. Độ ổn định, layout, mic, camera, QR, thông báo và background trên điện thoại thật chưa có biên bản. Gradle có buildType release nhưng khóa ký production và AAB/APK release ký đủ chưa có bằng chứng. [Router](../../../apps/mobile/lib/core/router/app_router.dart) · [Gradle](../../../apps/mobile/android/app/build.gradle.kts) · [Checkpoint AVD](../../00-project-status/phase-9-progress-report.md) · [Evidence](evidence/results.md)
