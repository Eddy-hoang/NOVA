import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Local-only notification service (zero paid cloud push dependency).
/// Used for Pomodoro completion, learning reminders, and realtime robot/IoT alerts.
class LocalNotificationService {
  LocalNotificationService([FlutterLocalNotificationsPlugin? plugin])
      : _plugin = plugin ?? FlutterLocalNotificationsPlugin();

  static const String _channelId = 'nova_aiot_events';
  static const String _channelName = 'NOVA AIoT Events & Reminders';
  static const String _channelDescription =
      'Local alerts for Pomodoro timers, reminders, and realtime robot/IoT status.';

  final FlutterLocalNotificationsPlugin _plugin;
  bool _initialized = false;
  int _nextNotificationId = 1000;

  Future<void> initialize() async {
    if (_initialized || kIsWeb) return;

    const androidInit = AndroidInitializationSettings('@mipmap/ic_launcher');
    const settings = InitializationSettings(android: androidInit);
    try {
      await _plugin.initialize(settings);
      final androidPlugin = _plugin.resolvePlatformSpecificImplementation<
          AndroidFlutterLocalNotificationsPlugin>();
      await androidPlugin?.requestNotificationsPermission();
      _initialized = true;
    } catch (_) {
      // Safe fallback on headless unit/widget test environments without platform plugins.
    }
  }

  Future<void> showEventNotification({
    required String title,
    required String body,
    String? payload,
  }) async {
    if (!_initialized) {
      await initialize();
    }
    if (!_initialized) return;

    const androidDetails = AndroidNotificationDetails(
      _channelId,
      _channelName,
      channelDescription: _channelDescription,
      importance: Importance.high,
      priority: Priority.high,
    );
    const details = NotificationDetails(android: androidDetails);
    try {
      await _plugin.show(
        _nextNotificationId++,
        title,
        body,
        details,
        payload: payload,
      );
    } catch (_) {
      // Ignore platform channel errors in test runners.
    }
  }

  Future<void> showPomodoroNotification({
    required String title,
    required String body,
  }) =>
      showEventNotification(title: title, body: body, payload: 'pomodoro');

  Future<void> showReminderNotification({
    required String title,
    required String body,
  }) =>
      showEventNotification(title: title, body: body, payload: 'reminder');
}

final localNotificationServiceProvider = Provider<LocalNotificationService>(
  (ref) => LocalNotificationService(),
);
