import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:uuid/uuid.dart';

import '../auth/token_storage.dart';
import '../config/app_config.dart';
import 'nova_models.dart';

/// Typed REST client for NOVA AIoT Java Spring Boot Business Backend (`/api/v1/*`).
///
/// Features:
/// - Automatically attaches `Authorization: Bearer <accessToken>` on protected endpoints.
/// - Serializes concurrent `401` responses into a single `/auth/refresh` rotation and retries once.
/// - Converts RFC 9457 (`application/problem+json`) and network failures into [ProblemDetailsException].
/// - Always supplies `X-Idempotency-Key` (UUID v4) on IoT commands, text turns, and voice turns.
class NovaApiClient {
  NovaApiClient({
    required AppConfig config,
    required TokenStorage tokenStorage,
    Dio? dio,
    Dio? refreshDio,
    VoidCallback? onSessionExpired,
    Uuid? uuid,
  })  : _tokenStorage = tokenStorage,
        _onSessionExpired = onSessionExpired,
        _uuid = uuid ?? const Uuid(),
        _dio = dio ??
            Dio(
              BaseOptions(
                baseUrl: config.apiBaseUrl,
                connectTimeout: config.connectTimeout,
                receiveTimeout: config.receiveTimeout,
                headers: const <String, String>{
                  'Accept': 'application/json',
                  'Content-Type': 'application/json',
                },
              ),
            ),
        _refreshDio = refreshDio ??
            Dio(
              BaseOptions(
                baseUrl: config.apiBaseUrl,
                connectTimeout: config.connectTimeout,
                receiveTimeout: config.receiveTimeout,
                headers: const <String, String>{
                  'Accept': 'application/json',
                  'Content-Type': 'application/json',
                },
              ),
            ) {
    _dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: _onRequest,
        onError: _onError,
      ),
    );
  }

  final Dio _dio;
  final Dio _refreshDio;
  final TokenStorage _tokenStorage;
  final VoidCallback? _onSessionExpired;
  final Uuid _uuid;

  Completer<String?>? _refreshCompleter;

  @visibleForTesting
  Dio get rawDio => _dio;

  @visibleForTesting
  Dio get rawRefreshDio => _refreshDio;

  static const Set<String> _publicPaths = <String>{
    '/health',
    '/auth/login',
    '/auth/register',
    '/auth/refresh',
    '/robots/provision',
  };

  bool _isPublicPath(String path) {
    final normalized = path.startsWith('/') ? path : '/$path';
    return _publicPaths.contains(normalized);
  }

  Future<void> _onRequest(
    RequestOptions options,
    RequestInterceptorHandler handler,
  ) async {
    if (!_isPublicPath(options.path) &&
        !options.headers.containsKey('Authorization')) {
      final token = await _tokenStorage.readAccessToken();
      if (token != null && token.isNotEmpty) {
        options.headers['Authorization'] = 'Bearer $token';
      }
    }
    handler.next(options);
  }

  Future<void> _onError(
    DioException err,
    ErrorInterceptorHandler handler,
  ) async {
    final statusCode = err.response?.statusCode;
    final reqOptions = err.requestOptions;
    final alreadyRetried = reqOptions.extra['_nova_retried'] == true;

    if (statusCode == 401 &&
        !alreadyRetried &&
        !_isPublicPath(reqOptions.path)) {
      final newAccessToken = await _refreshAccessToken();
      if (newAccessToken != null && newAccessToken.isNotEmpty) {
        reqOptions.extra['_nova_retried'] = true;
        reqOptions.headers['Authorization'] = 'Bearer $newAccessToken';
        try {
          final retriedResponse = await _dio.fetch<dynamic>(reqOptions);
          handler.resolve(retriedResponse);
          return;
        } on DioException catch (retryErr) {
          handler.next(retryErr);
          return;
        }
      }
    }

    handler.next(err);
  }

  Future<String?> _refreshAccessToken() async {
    if (_refreshCompleter != null) {
      return _refreshCompleter!.future;
    }

    final completer = Completer<String?>();
    _refreshCompleter = completer;

    try {
      final storedRefresh = await _tokenStorage.readRefreshToken();
      if (storedRefresh == null || storedRefresh.isEmpty) {
        await _tokenStorage.clearTokens();
        _onSessionExpired?.call();
        completer.complete(null);
        return null;
      }

      final response = await _refreshDio.post<dynamic>(
        '/auth/refresh',
        data: <String, dynamic>{'refreshToken': storedRefresh},
      );
      final tokens = AuthTokens.fromJson(_requireMap(response.data));
      await _tokenStorage.saveTokens(
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
      );
      completer.complete(tokens.accessToken);
      return tokens.accessToken;
    } catch (_) {
      await _tokenStorage.clearTokens();
      _onSessionExpired?.call();
      completer.complete(null);
      return null;
    } finally {
      _refreshCompleter = null;
    }
  }

  // ---------------------------------------------------------------------------
  // Health & Authentication
  // ---------------------------------------------------------------------------

  Future<Map<String, dynamic>> getHealth() => _guard(() async {
        final response = await _dio.get<dynamic>('/health');
        return _requireMap(response.data);
      });

  Future<AuthTokens> register({
    required String email,
    required String password,
    required String displayName,
  }) =>
      _guard(() async {
        final response = await _dio.post<dynamic>(
          '/auth/register',
          data: <String, dynamic>{
            'email': email.trim(),
            'password': password,
            'displayName': displayName.trim(),
          },
        );
        return AuthTokens.fromJson(_requireMap(response.data));
      });

  Future<AuthTokens> login({
    required String email,
    required String password,
  }) =>
      _guard(() async {
        final response = await _dio.post<dynamic>(
          '/auth/login',
          data: <String, dynamic>{
            'email': email.trim(),
            'password': password,
          },
        );
        return AuthTokens.fromJson(_requireMap(response.data));
      });

  Future<AuthTokens> refreshToken(String refreshToken) => _guard(() async {
        final response = await _refreshDio.post<dynamic>(
          '/auth/refresh',
          data: <String, dynamic>{'refreshToken': refreshToken},
        );
        return AuthTokens.fromJson(_requireMap(response.data));
      });

  Future<void> logout(String refreshToken) => _guard(() async {
        await _dio.post<dynamic>(
          '/auth/logout',
          data: <String, dynamic>{'refreshToken': refreshToken},
        );
      });

  Future<UserProfile> getCurrentUser() => _guard(() async {
        final response = await _dio.get<dynamic>('/users/me');
        return UserProfile.fromJson(_requireMap(response.data));
      });

  // ---------------------------------------------------------------------------
  // Robots
  // ---------------------------------------------------------------------------

  Future<List<RobotDto>> listRobots() => _guard(() async {
        final response = await _dio.get<dynamic>('/robots');
        final map = _requireMap(response.data);
        final rawItems = map['items'];
        if (rawItems is! List) return const <RobotDto>[];
        return rawItems
            .whereType<Map<dynamic, dynamic>>()
            .map((e) => RobotDto.fromJson(Map<String, dynamic>.from(e)))
            .toList(growable: false);
      });

  Future<RobotDto> getRobot(String robotId) => _guard(() async {
        final response = await _dio.get<dynamic>('/robots/$robotId');
        return RobotDto.fromJson(_requireMap(response.data));
      });

  Future<PairingTokenResponse> createPairingToken() => _guard(() async {
        final response = await _dio.post<dynamic>('/robots/pairing-tokens');
        return PairingTokenResponse.fromJson(_requireMap(response.data));
      });

  Future<RobotProvisionResponse> provisionRobot({
    required String hardwareUid,
    required String pairingCode,
    required String firmwareVersion,
    String? name,
  }) =>
      _guard(() async {
        final response = await _dio.post<dynamic>(
          '/robots/provision',
          data: <String, dynamic>{
            'hardwareUid': hardwareUid.trim(),
            'pairingCode': pairingCode.trim(),
            'firmwareVersion': firmwareVersion.trim(),
            if (name != null && name.trim().isNotEmpty) 'name': name.trim(),
          },
        );
        return RobotProvisionResponse.fromJson(_requireMap(response.data));
      });

  Future<RobotDto> updateRobotSettings(
    String robotId, {
    int? volume,
    int? brightness,
  }) =>
      _guard(() async {
        final response = await _dio.patch<dynamic>(
          '/robots/$robotId/settings',
          data: <String, dynamic>{
            if (volume != null) 'volume': volume.clamp(0, 100),
            if (brightness != null) 'brightness': brightness.clamp(0, 100),
          },
        );
        return RobotDto.fromJson(_requireMap(response.data));
      });

  Future<List<DeviceEventDto>> listRobotEvents(String robotId) =>
      _guard(() async {
        final response = await _dio.get<dynamic>('/robots/$robotId/events');
        final map = _requireMap(response.data);
        final rawItems = map['items'];
        if (rawItems is! List) return const <DeviceEventDto>[];
        return rawItems
            .whereType<Map<dynamic, dynamic>>()
            .map((e) => DeviceEventDto.fromJson(Map<String, dynamic>.from(e)))
            .toList(growable: false);
      });

  // ---------------------------------------------------------------------------
  // IoT Devices
  // ---------------------------------------------------------------------------

  Future<IotDevicePageResponse> listDevices({
    int page = 0,
    int size = 20,
  }) =>
      _guard(() async {
        final response = await _dio.get<dynamic>(
          '/devices',
          queryParameters: <String, dynamic>{'page': page, 'size': size},
        );
        return IotDevicePageResponse.fromJson(_requireMap(response.data));
      });

  Future<IotDeviceDto> registerDevice({
    required String deviceCode,
    required String name,
    required String deviceType,
    String? roomName,
  }) =>
      _guard(() async {
        final response = await _dio.post<dynamic>(
          '/devices',
          data: <String, dynamic>{
            'deviceCode': deviceCode.trim(),
            'name': name.trim(),
            'deviceType': deviceType,
            if (roomName != null && roomName.trim().isNotEmpty)
              'roomName': roomName.trim(),
          },
        );
        return IotDeviceDto.fromJson(_requireMap(response.data));
      });

  Future<IotDeviceDto> getDevice(String deviceId) => _guard(() async {
        final response = await _dio.get<dynamic>('/devices/$deviceId');
        return IotDeviceDto.fromJson(_requireMap(response.data));
      });

  Future<DeviceCommandResponse> sendDeviceCommand(
    String deviceId, {
    required String action,
    Map<String, dynamic>? parameters,
    String? idempotencyKey,
  }) =>
      _guard(() async {
        final key = idempotencyKey ?? _uuid.v4();
        final response = await _dio.post<dynamic>(
          '/devices/$deviceId/commands',
          options: Options(
            headers: <String, String>{'X-Idempotency-Key': key},
          ),
          data: <String, dynamic>{
            'action': action,
            if (parameters != null) 'parameters': parameters,
          },
        );
        return DeviceCommandResponse.fromJson(_requireMap(response.data));
      });

  Future<DeviceCommandResponse> getDeviceCommandStatus(
    String deviceId,
    String commandId,
  ) =>
      _guard(() async {
        final response = await _dio.get<dynamic>(
          '/devices/$deviceId/commands/$commandId',
        );
        return DeviceCommandResponse.fromJson(_requireMap(response.data));
      });

  // ---------------------------------------------------------------------------
  // Conversations (Text & Phase A Push-to-Talk Voice)
  // ---------------------------------------------------------------------------

  Future<List<ConversationDto>> listConversations() => _guard(() async {
        final response = await _dio.get<dynamic>('/conversations');
        final map = _requireMap(response.data);
        final rawItems = map['items'];
        if (rawItems is! List) return const <ConversationDto>[];
        return rawItems
            .whereType<Map<dynamic, dynamic>>()
            .map((e) => ConversationDto.fromJson(Map<String, dynamic>.from(e)))
            .toList(growable: false);
      });

  Future<ConversationDto> createConversation({String? title}) =>
      _guard(() async {
        final response = await _dio.post<dynamic>(
          '/conversations',
          data: <String, dynamic>{
            if (title != null && title.trim().isNotEmpty) 'title': title.trim(),
          },
        );
        return ConversationDto.fromJson(_requireMap(response.data));
      });

  Future<List<ConversationMessageDto>> listMessages(String conversationId) =>
      _guard(() async {
        final response = await _dio.get<dynamic>(
          '/conversations/$conversationId/messages',
        );
        final map = _requireMap(response.data);
        final rawItems = map['items'];
        if (rawItems is! List) return const <ConversationMessageDto>[];
        return rawItems
            .whereType<Map<dynamic, dynamic>>()
            .map(
              (e) =>
                  ConversationMessageDto.fromJson(Map<String, dynamic>.from(e)),
            )
            .toList(growable: false);
      });

  Future<MessageTurnResponse> sendMessage(
    String conversationId, {
    required String content,
    String? idempotencyKey,
  }) =>
      _guard(() async {
        final key = idempotencyKey ?? _uuid.v4();
        final response = await _dio.post<dynamic>(
          '/conversations/$conversationId/messages',
          options: Options(
            headers: <String, String>{'X-Idempotency-Key': key},
          ),
          data: <String, dynamic>{'content': content.trim()},
        );
        return MessageTurnResponse.fromJson(_requireMap(response.data));
      });

  Future<VoiceTurnResponse> sendVoiceTurn(
    String conversationId, {
    required String audioBase64,
    String format = 'WAV',
    int sampleRateHz = 16000,
    int channels = 1,
    String languageHint = 'vi',
    String? mockTranscriptHint,
    String? idempotencyKey,
  }) =>
      _guard(() async {
        final key = idempotencyKey ?? _uuid.v4();
        final response = await _dio.post<dynamic>(
          '/conversations/$conversationId/voice-turn',
          options: Options(
            headers: <String, String>{'X-Idempotency-Key': key},
          ),
          data: <String, dynamic>{
            'audioBase64': audioBase64,
            'format': format,
            'sampleRateHz': sampleRateHz,
            'channels': channels,
            'languageHint': languageHint,
            if (mockTranscriptHint != null && mockTranscriptHint.isNotEmpty)
              'mockTranscriptHint': mockTranscriptHint,
          },
        );
        return VoiceTurnResponse.fromJson(_requireMap(response.data));
      });

  // ---------------------------------------------------------------------------
  // RFC 9457 Error Parsing
  // ---------------------------------------------------------------------------

  Future<T> _guard<T>(Future<T> Function() action) async {
    try {
      return await action();
    } on ProblemDetailsException {
      rethrow;
    } on DioException catch (err) {
      throw parseDioError(err);
    } catch (err) {
      throw ProblemDetailsException(
        type: 'https://nova.aiot.local/problems/client-error',
        title: 'Unexpected Client Error',
        status: 0,
        detail: err.toString(),
        errorCode: 'CLIENT_ERROR',
      );
    }
  }

  static ProblemDetailsException parseDioError(DioException err) {
    final response = err.response;
    if (response != null) {
      final data = response.data;
      if (data is Map<String, dynamic>) {
        return ProblemDetailsException.fromJson(
          data,
          fallbackStatus: response.statusCode,
        );
      }
      if (data is Map) {
        return ProblemDetailsException.fromJson(
          Map<String, dynamic>.from(data),
          fallbackStatus: response.statusCode,
        );
      }
      if (data is String && data.trim().startsWith('{')) {
        try {
          final decoded = jsonDecode(data);
          if (decoded is Map<String, dynamic>) {
            return ProblemDetailsException.fromJson(
              decoded,
              fallbackStatus: response.statusCode,
            );
          }
        } catch (_) {
          // Fall through to generic HTTP error.
        }
      }
      return ProblemDetailsException(
        type: 'about:blank',
        title: response.statusMessage ?? 'HTTP Error',
        status: response.statusCode ?? 500,
        detail: data?.toString() ?? err.message ?? 'Request failed.',
        errorCode: 'HTTP_${response.statusCode ?? 500}',
      );
    }

    final detail = switch (err.type) {
      DioExceptionType.connectionTimeout ||
      DioExceptionType.sendTimeout ||
      DioExceptionType.receiveTimeout =>
        'Connection timed out while contacting the NOVA backend.',
      DioExceptionType.connectionError =>
        'Cannot reach the NOVA backend. Check LAN Wi-Fi and API_BASE_URL.',
      DioExceptionType.cancel => 'Request was cancelled.',
      _ => err.message ?? 'Network communication error.',
    };
    return ProblemDetailsException.network(detail: detail);
  }

  Map<String, dynamic> _requireMap(dynamic raw) {
    if (raw is Map<String, dynamic>) return raw;
    if (raw is Map) return Map<String, dynamic>.from(raw);
    if (raw is String && raw.trim().isNotEmpty) {
      final decoded = jsonDecode(raw);
      if (decoded is Map<String, dynamic>) return decoded;
    }
    throw const ProblemDetailsException(
      type: 'https://nova.aiot.local/problems/invalid-response',
      title: 'Invalid Response Payload',
      status: 502,
      detail: 'Backend returned an unexpected non-JSON object response.',
      errorCode: 'INVALID_RESPONSE',
    );
  }
}

/// Emits a signal when token refresh fails so [AuthNotifier] clears session state.
final sessionExpiredSignalProvider =
    NotifierProvider<SessionExpiredSignal, int>(SessionExpiredSignal.new);

class SessionExpiredSignal extends Notifier<int> {
  @override
  int build() => 0;

  void notifyExpired() {
    state = state + 1;
  }
}

final novaApiClientProvider = Provider<NovaApiClient>((ref) {
  final config = ref.watch(appConfigProvider);
  final storage = ref.watch(tokenStorageProvider);
  return NovaApiClient(
    config: config,
    tokenStorage: storage,
    onSessionExpired: () {
      ref.read(sessionExpiredSignalProvider.notifier).notifyExpired();
    },
  );
});
