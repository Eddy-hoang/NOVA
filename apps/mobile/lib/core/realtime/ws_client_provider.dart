import 'dart:async';
import 'dart:convert';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:web_socket_channel/io.dart';
import 'package:web_socket_channel/web_socket_channel.dart';

import '../api/nova_models.dart';
import '../auth/auth_provider.dart';
import '../config/app_config.dart';
import '../notifications/local_notification_service.dart';

enum WsConnectionStatus {
  disconnected,
  connecting,
  connected,
  reconnecting,
}

class WsClientState {
  const WsClientState({
    required this.status,
    this.reconnectAttempt = 0,
    this.lastEvent,
    this.lastError,
  });

  final WsConnectionStatus status;
  final int reconnectAttempt;
  final TenantRealtimeEvent? lastEvent;
  final String? lastError;

  WsClientState copyWith({
    WsConnectionStatus? status,
    int? reconnectAttempt,
    TenantRealtimeEvent? lastEvent,
    String? lastError,
  }) {
    return WsClientState(
      status: status ?? this.status,
      reconnectAttempt: reconnectAttempt ?? this.reconnectAttempt,
      lastEvent: lastEvent ?? this.lastEvent,
      lastError: lastError,
    );
  }
}

typedef WebSocketChannelFactory = WebSocketChannel Function(
  Uri uri, {
  Map<String, dynamic>? headers,
});

WebSocketChannel _defaultChannelFactory(
  Uri uri, {
  Map<String, dynamic>? headers,
}) {
  if (kIsWeb) {
    return WebSocketChannel.connect(uri);
  }
  return IOWebSocketChannel.connect(uri, headers: headers);
}

/// Manages a tenant-isolated `/ws/client` subscription with exponential backoff
/// (`1s -> 2s -> 4s -> 8s -> 16s -> 30s`) while the user is authenticated.
class WsClientController extends Notifier<WsClientState> {
  WsClientController({WebSocketChannelFactory? channelFactory})
      : _channelFactory = channelFactory ?? _defaultChannelFactory;

  final WebSocketChannelFactory _channelFactory;
  final StreamController<TenantRealtimeEvent> _eventsController =
      StreamController<TenantRealtimeEvent>.broadcast();

  WebSocketChannel? _channel;
  StreamSubscription<dynamic>? _subscription;
  Timer? _reconnectTimer;
  String? _activeToken;
  bool _disposed = false;

  Stream<TenantRealtimeEvent> get events => _eventsController.stream;

  @override
  WsClientState build() {
    ref.onDispose(() {
      _disposed = true;
      _disconnectInternal();
      unawaited(_eventsController.close());
    });

    ref.listen<AsyncValue<AuthState>>(authProvider, (_, next) {
      final auth = next.valueOrNull;
      if (auth != null && auth.isAuthenticated && auth.accessToken != null) {
        if (_activeToken != auth.accessToken) {
          _connect(auth.accessToken!);
        }
      } else {
        _disconnect();
      }
    });

    final initialAuth = ref.read(authProvider).valueOrNull;
    if (initialAuth != null &&
        initialAuth.isAuthenticated &&
        initialAuth.accessToken != null) {
      Future<void>.microtask(() => _connect(initialAuth.accessToken!));
    }

    return const WsClientState(status: WsConnectionStatus.disconnected);
  }

  void _connect(String token, {int attempt = 0}) {
    if (_disposed) return;
    _disconnectInternal();
    _activeToken = token;

    final config = ref.read(appConfigProvider);
    // Prefer Authorization Bearer header on native Android so JWT is kept out of access logs;
    // pass query param fallback on web where custom WS headers are unsupported.
    final uri = config.wsClientUri(token: kIsWeb ? token : null);
    final headers = kIsWeb
        ? null
        : <String, dynamic>{'Authorization': 'Bearer $token'};

    state = state.copyWith(
      status: attempt == 0
          ? WsConnectionStatus.connecting
          : WsConnectionStatus.reconnecting,
      reconnectAttempt: attempt,
    );

    try {
      final channel = _channelFactory(uri, headers: headers);
      _channel = channel;

      state = state.copyWith(
        status: WsConnectionStatus.connected,
        reconnectAttempt: 0,
      );

      _subscription = channel.stream.listen(
        _handleMessage,
        onError: (Object error) {
          _scheduleReconnect(error.toString());
        },
        onDone: () {
          if (_activeToken != null && !_disposed) {
            _scheduleReconnect('WebSocket closed by server');
          }
        },
      );
    } catch (err) {
      _scheduleReconnect(err.toString());
    }
  }

  void _handleMessage(dynamic raw) {
    if (raw is! String) return;
    try {
      final decoded = jsonDecode(raw);
      if (decoded is! Map<String, dynamic>) return;
      final event = TenantRealtimeEvent.fromJson(decoded);
      state = state.copyWith(
        status: WsConnectionStatus.connected,
        lastEvent: event,
      );
      if (!_eventsController.isClosed) {
        _eventsController.add(event);
      }
      _dispatchLocalAlertIfImportant(event);
    } catch (_) {
      // Ignore malformed frames without tearing down the socket.
    }
  }

  void _dispatchLocalAlertIfImportant(TenantRealtimeEvent event) {
    final notifier = ref.read(localNotificationServiceProvider);
    switch (event.eventType) {
      case 'ROBOT_EMOTION_CHANGED':
        final status = event.payload['status']?.toString();
        if (status == 'OFFLINE' || status == 'ONLINE') {
          unawaited(
            notifier.showEventNotification(
              title: 'NOVA Robot $status',
              body:
                  'Robot ${event.payload['robotId'] ?? ''} is now $status.',
            ),
          );
        }
      case 'DEVICE_STATE_UPDATED':
        final deviceCode = event.payload['deviceCode'] ??
            event.payload['deviceId'] ??
            'IoT Device';
        final status =
            event.payload['connectivityStatus'] ?? event.payload['status'];
        if (status != null) {
          unawaited(
            notifier.showEventNotification(
              title: 'IoT Update: $deviceCode',
              body: 'Device state updated ($status).',
            ),
          );
        }
      case 'REMINDER_TRIGGERED':
        unawaited(
          notifier.showReminderNotification(
            title: event.payload['title']?.toString() ?? 'NOVA Reminder',
            body: event.payload['message']?.toString() ??
                'Scheduled reminder triggered.',
          ),
        );
      default:
        break;
    }
  }

  void _scheduleReconnect(String reason) {
    if (_disposed || _activeToken == null) return;
    final nextAttempt = state.reconnectAttempt + 1;
    final delaySeconds = math.min(30, math.pow(2, nextAttempt - 1).toInt());

    state = state.copyWith(
      status: WsConnectionStatus.reconnecting,
      reconnectAttempt: nextAttempt,
      lastError: reason,
    );

    _reconnectTimer?.cancel();
    _reconnectTimer = Timer(Duration(seconds: delaySeconds), () {
      final token = _activeToken;
      if (!_disposed && token != null) {
        _connect(token, attempt: nextAttempt);
      }
    });
  }

  void reconnectNow() {
    final token = _activeToken ?? ref.read(authProvider).valueOrNull?.accessToken;
    if (token != null && token.isNotEmpty) {
      _connect(token);
    }
  }

  void _disconnect() {
    _activeToken = null;
    _disconnectInternal();
    state = const WsClientState(status: WsConnectionStatus.disconnected);
  }

  void _disconnectInternal() {
    _reconnectTimer?.cancel();
    _reconnectTimer = null;
    unawaited(_subscription?.cancel());
    _subscription = null;
    unawaited(_channel?.sink.close());
    _channel = null;
  }
}

final wsClientControllerProvider =
    NotifierProvider<WsClientController, WsClientState>(
  WsClientController.new,
);

final realtimeEventsStreamProvider = StreamProvider<TenantRealtimeEvent>((ref) {
  final controller = ref.watch(wsClientControllerProvider.notifier);
  return controller.events;
});
