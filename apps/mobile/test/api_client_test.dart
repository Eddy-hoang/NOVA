import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nova_mobile/core/api/nova_api_client.dart';
import 'package:nova_mobile/core/api/nova_models.dart';
import 'package:nova_mobile/core/auth/token_storage.dart';
import 'package:nova_mobile/core/config/app_config.dart';

typedef _MockResponder = Future<ResponseBody> Function(RequestOptions options);

class _FakeHttpClientAdapter implements HttpClientAdapter {
  _FakeHttpClientAdapter(this._responder);

  final _MockResponder _responder;
  final List<RequestOptions> capturedRequests = <RequestOptions>[];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) {
    capturedRequests.add(options);
    return _responder(options);
  }

  @override
  void close({bool force = false}) {}
}

ResponseBody _jsonResponse(
  Map<String, dynamic> body, {
  int statusCode = 200,
  String contentType = 'application/json',
}) {
  return ResponseBody.fromString(
    jsonEncode(body),
    statusCode,
    headers: <String, List<String>>{
      Headers.contentTypeHeader: <String>[contentType],
    },
  );
}

void main() {
  const testConfig = AppConfig(apiBaseUrl: 'http://localhost:8080/api/v1');

  group('RFC 9457 ProblemDetails parsing', () {
    test('parses application/problem+json with validation field errors', () {
      final err = DioException(
        requestOptions: RequestOptions(path: '/auth/register'),
        response: Response<dynamic>(
          requestOptions: RequestOptions(path: '/auth/register'),
          statusCode: 400,
          data: <String, dynamic>{
            'type': 'https://nova.aiot.local/problems/validation-failed',
            'title': 'Validation Failed',
            'status': 400,
            'detail': 'Request payload validation failed.',
            'instance': '/api/v1/auth/register',
            'requestId': 'req-12345',
            'errorCode': 'VALIDATION_FAILED',
            'errors': <Map<String, dynamic>>[
              <String, dynamic>{
                'field': 'password',
                'message': 'size must be between 10 and 128',
              },
            ],
          },
        ),
        type: DioExceptionType.badResponse,
      );

      final parsed = NovaApiClient.parseDioError(err);
      expect(parsed.status, 400);
      expect(parsed.title, 'Validation Failed');
      expect(parsed.errorCode, 'VALIDATION_FAILED');
      expect(parsed.requestId, 'req-12345');
      expect(parsed.errors, hasLength(1));
      expect(parsed.errors.first.field, 'password');
      expect(parsed.userMessage, contains('password: size must be between 10'));
    });

    test('maps offline connection errors into structured network problem', () {
      final err = DioException(
        requestOptions: RequestOptions(path: '/robots'),
        type: DioExceptionType.connectionError,
      );

      final parsed = NovaApiClient.parseDioError(err);
      expect(parsed.status, 0);
      expect(parsed.errorCode, 'NETWORK_UNAVAILABLE');
      expect(parsed.userMessage, contains('Cannot reach the NOVA backend'));
    });
  });

  group('NovaApiClient auth header, 401 refresh, and idempotency', () {
    test('attaches Bearer token on protected endpoints and omits on login',
        () async {
      final storage = MemoryTokenStorage(
        accessToken: 'jwt-access-1',
        refreshToken: 'jwt-refresh-1',
      );
      final client = NovaApiClient(config: testConfig, tokenStorage: storage);
      final adapter = _FakeHttpClientAdapter((options) async {
        if (options.path == '/users/me') {
          return _jsonResponse(<String, dynamic>{
            'id': '11111111-1111-4111-8111-111111111111',
            'tenantId': '22222222-2222-4222-8222-222222222222',
            'email': 'nova@example.com',
            'displayName': 'Nova User',
            'roles': <String>['USER'],
          });
        }
        return _jsonResponse(<String, dynamic>{
          'accessToken': 'jwt-new',
          'refreshToken': 'refresh-new',
          'tokenType': 'Bearer',
          'expiresInSeconds': 900,
        });
      });
      client.rawDio.httpClientAdapter = adapter;

      final profile = await client.getCurrentUser();
      expect(profile.email, 'nova@example.com');
      expect(
        adapter.capturedRequests.first.headers['Authorization'],
        'Bearer jwt-access-1',
      );

      await client.login(email: 'nova@example.com', password: 'Password1234!');
      expect(
        adapter.capturedRequests.last.headers.containsKey('Authorization'),
        isFalse,
      );
    });

    test('automatically refreshes token on 401 and retries request once',
        () async {
      final storage = MemoryTokenStorage(
        accessToken: 'expired-jwt',
        refreshToken: 'valid-refresh',
      );
      final client = NovaApiClient(config: testConfig, tokenStorage: storage);

      var attempts = 0;
      client.rawDio.httpClientAdapter = _FakeHttpClientAdapter((options) async {
        attempts += 1;
        if (attempts == 1) {
          return _jsonResponse(
            <String, dynamic>{
              'type': 'https://nova.aiot.local/problems/unauthorized',
              'title': 'Unauthorized',
              'status': 401,
              'errorCode': 'AUTH_UNAUTHORIZED',
            },
            statusCode: 401,
            contentType: 'application/problem+json',
          );
        }
        expect(options.headers['Authorization'], 'Bearer fresh-jwt');
        return _jsonResponse(<String, dynamic>{'items': <dynamic>[]});
      });

      client.rawRefreshDio.httpClientAdapter =
          _FakeHttpClientAdapter((options) async {
        expect(options.path, '/auth/refresh');
        return _jsonResponse(<String, dynamic>{
          'accessToken': 'fresh-jwt',
          'refreshToken': 'fresh-refresh',
          'tokenType': 'Bearer',
          'expiresInSeconds': 900,
        });
      });

      final robots = await client.listRobots();
      expect(robots, isEmpty);
      expect(attempts, 2);
      expect(await storage.readAccessToken(), 'fresh-jwt');
      expect(await storage.readRefreshToken(), 'fresh-refresh');
    });

    test('sends X-Idempotency-Key on IoT device commands and chat turns',
        () async {
      final storage = MemoryTokenStorage(
        accessToken: 'jwt-ok',
        refreshToken: 'ref-ok',
      );
      final client = NovaApiClient(config: testConfig, tokenStorage: storage);
      final adapter = _FakeHttpClientAdapter((options) async {
        if (options.path.endsWith('/commands')) {
          return _jsonResponse(
            <String, dynamic>{
              'commandId': '33333333-3333-4333-8333-333333333333',
              'deviceId': '44444444-4444-4444-8444-444444444444',
              'status': 'PENDING_ACK',
              'dispatchedAt': '2026-12-10T18:00:00Z',
            },
            statusCode: 202,
          );
        }
        return _jsonResponse(<String, dynamic>{
          'messageId': '55555555-5555-4555-8555-555555555555',
          'conversationId': '66666666-6666-4666-8666-666666666666',
          'assistantReply': 'Turned on desk lamp.',
          'executedTools': <Map<String, dynamic>>[
            <String, dynamic>{
              'toolName': 'iot.control_device',
              'outcome': 'SUCCESS',
              'detail': 'Dispatched TURN_ON',
            },
          ],
          'provider': 'mock',
          'simulated': true,
          'createdAt': '2026-12-10T18:00:01Z',
        });
      });
      client.rawDio.httpClientAdapter = adapter;

      final cmd = await client.sendDeviceCommand(
        '44444444-4444-4444-8444-444444444444',
        action: 'TURN_ON',
      );
      expect(cmd.status, 'PENDING_ACK');
      expect(
        adapter.capturedRequests.first.headers['X-Idempotency-Key'],
        isNotEmpty,
      );

      final turn = await client.sendMessage(
        '66666666-6666-4666-8666-666666666666',
        content: 'Turn on the lamp',
      );
      expect(turn.executedTools, hasLength(1));
      expect(turn.executedTools.first.outcome, 'SUCCESS');
      expect(
        adapter.capturedRequests.last.headers['X-Idempotency-Key'],
        isNotEmpty,
      );
    });
  });

  group('DTO JSON roundtrip', () {
    test('roundtrips RobotDto, IotDeviceDto, VoiceTurnResponse, RealtimeEvent',
        () {
      final robotJson = <String, dynamic>{
        'id': '11111111-1111-4111-8111-111111111111',
        'name': 'NOVA Desk',
        'hardwareUid': 'nova-esp32s3-30eda0294c5c',
        'firmwareVersion': '0.4.0',
        'status': 'ONLINE',
        'emotionState': 'HAPPY',
        'volume': 70,
        'brightness': 85,
        'lastSeenAt': '2026-12-10T18:00:00.000Z',
      };
      final robot = RobotDto.fromJson(robotJson);
      expect(RobotDto.fromJson(robot.toJson()).volume, 70);
      expect(robot.isOnline, isTrue);

      final deviceJson = <String, dynamic>{
        'id': '22222222-2222-4222-8222-222222222222',
        'deviceCode': 'desk-lamp-01',
        'name': 'Desk Lamp',
        'deviceType': 'LIGHT',
        'connectivityStatus': 'ONLINE',
        'currentState': <String, dynamic>{'power': 'ON', 'brightness': 80},
      };
      final device = IotDeviceDto.fromJson(deviceJson);
      expect(device.isPoweredOn, isTrue);
      expect(IotDeviceDto.fromJson(device.toJson()).deviceCode, 'desk-lamp-01');

      final voiceJson = <String, dynamic>{
        'messageId': '33333333-3333-4333-8333-333333333333',
        'conversationId': '44444444-4444-4444-8444-444444444444',
        'transcript': 'Bật đèn bàn',
        'assistantReply': 'Đã bật đèn bàn.',
        'executedTools': <dynamic>[],
        'audioBase64': 'UklGRg==',
        'audioFormat': 'WAV',
        'sampleRateHz': 16000,
        'channels': 1,
        'durationMs': 420,
        'provider': 'mock',
        'simulated': true,
        'createdAt': '2026-12-10T18:01:00.000Z',
      };
      final voice = VoiceTurnResponse.fromJson(voiceJson);
      expect(VoiceTurnResponse.fromJson(voice.toJson()).transcript, 'Bật đèn bàn');

      final eventJson = <String, dynamic>{
        'version': '1.0',
        'eventId': '55555555-5555-4555-8555-555555555555',
        'eventType': 'ROBOT_EMOTION_CHANGED',
        'tenantId': '66666666-6666-4666-8666-666666666666',
        'occurredAt': '2026-12-10T18:02:00.000Z',
        'payload': <String, dynamic>{'robotId': 'r1', 'status': 'ONLINE'},
      };
      final evt = TenantRealtimeEvent.fromJson(eventJson);
      expect(
        TenantRealtimeEvent.fromJson(evt.toJson()).eventType,
        'ROBOT_EMOTION_CHANGED',
      );
    });
  });
}
