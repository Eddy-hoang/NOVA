/// Strongly-typed DTOs matching `packages/api-contracts/public-api.v1.yaml`
/// and the live Java Spring Boot backend (`com.nova.*`).
library;

class FieldViolation {
  const FieldViolation({
    required this.field,
    required this.message,
  });

  final String field;
  final String message;

  factory FieldViolation.fromJson(Map<String, dynamic> json) {
    return FieldViolation(
      field: (json['field'] ?? '').toString(),
      message: (json['message'] ?? '').toString(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'field': field,
        'message': message,
      };
}

/// RFC 9457 Problem Details (`application/problem+json`) exception model.
class ProblemDetailsException implements Exception {
  const ProblemDetailsException({
    required this.type,
    required this.title,
    required this.status,
    this.detail,
    this.instance,
    this.requestId,
    this.timestamp,
    this.errorCode,
    this.errors = const <FieldViolation>[],
  });

  final String type;
  final String title;
  final int status;
  final String? detail;
  final String? instance;
  final String? requestId;
  final String? timestamp;
  final String? errorCode;
  final List<FieldViolation> errors;

  String get userMessage {
    if (errors.isNotEmpty) {
      return errors.map((e) => '${e.field}: ${e.message}').join('\n');
    }
    if (detail != null && detail!.trim().isNotEmpty) {
      return detail!;
    }
    return title;
  }

  factory ProblemDetailsException.fromJson(
    Map<String, dynamic> json, {
    int? fallbackStatus,
  }) {
    final rawErrors = json['errors'];
    final parsedErrors = <FieldViolation>[];
    if (rawErrors is List) {
      for (final item in rawErrors) {
        if (item is Map<String, dynamic>) {
          parsedErrors.add(FieldViolation.fromJson(item));
        } else if (item is Map) {
          parsedErrors.add(
            FieldViolation.fromJson(Map<String, dynamic>.from(item)),
          );
        }
      }
    }

    return ProblemDetailsException(
      type: (json['type'] ?? 'about:blank').toString(),
      title: (json['title'] ?? 'Request Failed').toString(),
      status: _asInt(json['status']) ?? fallbackStatus ?? 500,
      detail: json['detail']?.toString(),
      instance: json['instance']?.toString(),
      requestId: json['requestId']?.toString(),
      timestamp: json['timestamp']?.toString(),
      errorCode: json['errorCode']?.toString(),
      errors: parsedErrors,
    );
  }

  factory ProblemDetailsException.network({
    required String detail,
    String title = 'Network Error',
  }) {
    return ProblemDetailsException(
      type: 'https://nova.aiot.local/problems/network-error',
      title: title,
      status: 0,
      detail: detail,
      errorCode: 'NETWORK_UNAVAILABLE',
    );
  }

  @override
  String toString() =>
      'ProblemDetailsException(status: $status, errorCode: $errorCode, title: $title, detail: $detail)';
}

class AuthTokens {
  const AuthTokens({
    required this.accessToken,
    required this.refreshToken,
    required this.tokenType,
    required this.expiresInSeconds,
  });

  final String accessToken;
  final String refreshToken;
  final String tokenType;
  final int expiresInSeconds;

  factory AuthTokens.fromJson(Map<String, dynamic> json) {
    return AuthTokens(
      accessToken: (json['accessToken'] ?? '').toString(),
      refreshToken: (json['refreshToken'] ?? '').toString(),
      tokenType: (json['tokenType'] ?? 'Bearer').toString(),
      expiresInSeconds: _asInt(json['expiresInSeconds']) ?? 900,
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'accessToken': accessToken,
        'refreshToken': refreshToken,
        'tokenType': tokenType,
        'expiresInSeconds': expiresInSeconds,
      };
}

class UserProfile {
  const UserProfile({
    required this.id,
    required this.tenantId,
    required this.email,
    required this.displayName,
    required this.roles,
  });

  final String id;
  final String tenantId;
  final String email;
  final String displayName;
  final List<String> roles;

  factory UserProfile.fromJson(Map<String, dynamic> json) {
    final rawRoles = json['roles'];
    return UserProfile(
      id: (json['id'] ?? '').toString(),
      tenantId: (json['tenantId'] ?? '').toString(),
      email: (json['email'] ?? '').toString(),
      displayName: (json['displayName'] ?? '').toString(),
      roles: rawRoles is List
          ? rawRoles.map((e) => e.toString()).toList(growable: false)
          : const <String>[],
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'id': id,
        'tenantId': tenantId,
        'email': email,
        'displayName': displayName,
        'roles': roles,
      };
}

class RobotDto {
  const RobotDto({
    required this.id,
    required this.name,
    required this.hardwareUid,
    required this.status,
    required this.emotionState,
    this.firmwareVersion,
    this.volume = 60,
    this.brightness = 75,
    this.lastSeenAt,
  });

  final String id;
  final String name;
  final String hardwareUid;
  final String? firmwareVersion;
  final String status;
  final String emotionState;
  final int volume;
  final int brightness;
  final DateTime? lastSeenAt;

  bool get isOnline => status.toUpperCase() != 'OFFLINE';

  RobotDto copyWith({
    String? name,
    String? status,
    String? emotionState,
    int? volume,
    int? brightness,
    DateTime? lastSeenAt,
  }) {
    return RobotDto(
      id: id,
      name: name ?? this.name,
      hardwareUid: hardwareUid,
      firmwareVersion: firmwareVersion,
      status: status ?? this.status,
      emotionState: emotionState ?? this.emotionState,
      volume: volume ?? this.volume,
      brightness: brightness ?? this.brightness,
      lastSeenAt: lastSeenAt ?? this.lastSeenAt,
    );
  }

  factory RobotDto.fromJson(Map<String, dynamic> json) {
    return RobotDto(
      id: (json['id'] ?? '').toString(),
      name: (json['name'] ?? 'NOVA Robot').toString(),
      hardwareUid: (json['hardwareUid'] ?? '').toString(),
      firmwareVersion: json['firmwareVersion']?.toString(),
      status: (json['status'] ?? 'OFFLINE').toString(),
      emotionState: (json['emotionState'] ?? 'IDLE').toString(),
      volume: _asInt(json['volume']) ?? 60,
      brightness: _asInt(json['brightness']) ?? 75,
      lastSeenAt: _parseDate(json['lastSeenAt']),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'id': id,
        'name': name,
        'hardwareUid': hardwareUid,
        if (firmwareVersion != null) 'firmwareVersion': firmwareVersion,
        'status': status,
        'emotionState': emotionState,
        'volume': volume,
        'brightness': brightness,
        if (lastSeenAt != null) 'lastSeenAt': lastSeenAt!.toUtc().toIso8601String(),
      };
}

class PairingTokenResponse {
  const PairingTokenResponse({
    required this.pairingCode,
    required this.expiresAt,
  });

  final String pairingCode;
  final DateTime expiresAt;

  factory PairingTokenResponse.fromJson(Map<String, dynamic> json) {
    return PairingTokenResponse(
      pairingCode: (json['pairingCode'] ?? '').toString(),
      expiresAt: _parseDate(json['expiresAt']) ?? DateTime.now().toUtc(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'pairingCode': pairingCode,
        'expiresAt': expiresAt.toUtc().toIso8601String(),
      };
}

class RobotProvisionResponse {
  const RobotProvisionResponse({
    required this.robotId,
    required this.tenantId,
    required this.deviceToken,
    required this.mqttBrokerHost,
    required this.mqttTlsPort,
  });

  final String robotId;
  final String tenantId;
  final String deviceToken;
  final String mqttBrokerHost;
  final int mqttTlsPort;

  factory RobotProvisionResponse.fromJson(Map<String, dynamic> json) {
    return RobotProvisionResponse(
      robotId: (json['robotId'] ?? '').toString(),
      tenantId: (json['tenantId'] ?? '').toString(),
      deviceToken: (json['deviceToken'] ?? '').toString(),
      mqttBrokerHost: (json['mqttBrokerHost'] ?? '').toString(),
      mqttTlsPort: _asInt(json['mqttTlsPort']) ?? 8883,
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'robotId': robotId,
        'tenantId': tenantId,
        'deviceToken': deviceToken,
        'mqttBrokerHost': mqttBrokerHost,
        'mqttTlsPort': mqttTlsPort,
      };
}

class DeviceEventDto {
  const DeviceEventDto({
    required this.id,
    required this.eventType,
    required this.payload,
    required this.createdAt,
  });

  final String id;
  final String eventType;
  final String payload;
  final DateTime createdAt;

  factory DeviceEventDto.fromJson(Map<String, dynamic> json) {
    return DeviceEventDto(
      id: (json['id'] ?? '').toString(),
      eventType: (json['eventType'] ?? '').toString(),
      payload: (json['payload'] ?? '{}').toString(),
      createdAt: _parseDate(json['createdAt']) ?? DateTime.now().toUtc(),
    );
  }
}

class IotDeviceDto {
  const IotDeviceDto({
    required this.id,
    required this.deviceCode,
    required this.name,
    required this.deviceType,
    required this.connectivityStatus,
    required this.currentState,
  });

  final String id;
  final String deviceCode;
  final String name;
  final String deviceType;
  final String connectivityStatus;
  final Map<String, dynamic> currentState;

  bool get isOnline => connectivityStatus.toUpperCase() == 'ONLINE';

  bool get isPoweredOn {
    final power = currentState['power']?.toString().toUpperCase();
    if (power == 'ON' || power == 'TRUE') {
      return true;
    }
    return currentState['on'] == true;
  }

  factory IotDeviceDto.fromJson(Map<String, dynamic> json) {
    final rawState = json['currentState'];
    return IotDeviceDto(
      id: (json['id'] ?? '').toString(),
      deviceCode: (json['deviceCode'] ?? '').toString(),
      name: (json['name'] ?? '').toString(),
      deviceType: (json['deviceType'] ?? 'LIGHT').toString(),
      connectivityStatus: (json['connectivityStatus'] ?? 'OFFLINE').toString(),
      currentState: rawState is Map
          ? Map<String, dynamic>.from(rawState)
          : const <String, dynamic>{},
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'id': id,
        'deviceCode': deviceCode,
        'name': name,
        'deviceType': deviceType,
        'connectivityStatus': connectivityStatus,
        'currentState': currentState,
      };
}

class IotDevicePageResponse {
  const IotDevicePageResponse({
    required this.items,
    required this.page,
    required this.size,
    required this.totalElements,
    required this.totalPages,
  });

  final List<IotDeviceDto> items;
  final int page;
  final int size;
  final int totalElements;
  final int totalPages;

  factory IotDevicePageResponse.fromJson(Map<String, dynamic> json) {
    final rawItems = json['items'];
    final items = rawItems is List
        ? rawItems
            .whereType<Map<dynamic, dynamic>>()
            .map((e) => IotDeviceDto.fromJson(Map<String, dynamic>.from(e)))
            .toList(growable: false)
        : const <IotDeviceDto>[];
    return IotDevicePageResponse(
      items: items,
      page: _asInt(json['page']) ?? 0,
      size: _asInt(json['size']) ?? 20,
      totalElements: _asInt(json['totalElements']) ?? items.length,
      totalPages: _asInt(json['totalPages']) ?? 1,
    );
  }
}

class DeviceCommandResponse {
  const DeviceCommandResponse({
    required this.commandId,
    required this.deviceId,
    required this.status,
    required this.dispatchedAt,
  });

  final String commandId;
  final String deviceId;
  final String status;
  final DateTime dispatchedAt;

  factory DeviceCommandResponse.fromJson(Map<String, dynamic> json) {
    return DeviceCommandResponse(
      commandId: (json['commandId'] ?? '').toString(),
      deviceId: (json['deviceId'] ?? '').toString(),
      status: (json['status'] ?? 'PENDING_ACK').toString(),
      dispatchedAt: _parseDate(json['dispatchedAt']) ?? DateTime.now().toUtc(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'commandId': commandId,
        'deviceId': deviceId,
        'status': status,
        'dispatchedAt': dispatchedAt.toUtc().toIso8601String(),
      };
}

class ConversationDto {
  const ConversationDto({
    required this.id,
    required this.title,
    required this.createdAt,
    this.updatedAt,
  });

  final String id;
  final String title;
  final DateTime createdAt;
  final DateTime? updatedAt;

  factory ConversationDto.fromJson(Map<String, dynamic> json) {
    return ConversationDto(
      id: (json['id'] ?? '').toString(),
      title: (json['title'] ?? 'New Conversation').toString(),
      createdAt: _parseDate(json['createdAt']) ?? DateTime.now().toUtc(),
      updatedAt: _parseDate(json['updatedAt']),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'id': id,
        'title': title,
        'createdAt': createdAt.toUtc().toIso8601String(),
        if (updatedAt != null) 'updatedAt': updatedAt!.toUtc().toIso8601String(),
      };
}

class ExecutedToolOutcome {
  const ExecutedToolOutcome({
    required this.toolName,
    required this.outcome,
    this.detail,
  });

  final String toolName;
  final String outcome;
  final String? detail;

  factory ExecutedToolOutcome.fromJson(Map<String, dynamic> json) {
    return ExecutedToolOutcome(
      toolName: (json['toolName'] ?? '').toString(),
      outcome: (json['outcome'] ?? 'FAILED').toString(),
      detail: json['detail']?.toString(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'toolName': toolName,
        'outcome': outcome,
        if (detail != null) 'detail': detail,
      };
}

class ConversationMessageDto {
  const ConversationMessageDto({
    required this.id,
    required this.role,
    required this.content,
    required this.createdAt,
    this.executedTools = const <ExecutedToolOutcome>[],
    this.audioBase64,
    this.provider,
    this.simulated,
  });

  final String id;
  final String role;
  final String content;
  final DateTime createdAt;
  final List<ExecutedToolOutcome> executedTools;
  final String? audioBase64;
  final String? provider;
  final bool? simulated;

  bool get isUser => role.toLowerCase() == 'user';

  factory ConversationMessageDto.fromJson(Map<String, dynamic> json) {
    return ConversationMessageDto(
      id: (json['id'] ?? '').toString(),
      role: (json['role'] ?? 'assistant').toString(),
      content: (json['content'] ?? '').toString(),
      createdAt: _parseDate(json['createdAt']) ?? DateTime.now().toUtc(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'id': id,
        'role': role,
        'content': content,
        'createdAt': createdAt.toUtc().toIso8601String(),
      };
}

class MessageTurnResponse {
  const MessageTurnResponse({
    required this.messageId,
    required this.conversationId,
    required this.assistantReply,
    required this.executedTools,
    required this.createdAt,
    this.provider,
    this.simulated = false,
  });

  final String messageId;
  final String conversationId;
  final String assistantReply;
  final List<ExecutedToolOutcome> executedTools;
  final String? provider;
  final bool simulated;
  final DateTime createdAt;

  factory MessageTurnResponse.fromJson(Map<String, dynamic> json) {
    final rawTools = json['executedTools'];
    return MessageTurnResponse(
      messageId: (json['messageId'] ?? '').toString(),
      conversationId: (json['conversationId'] ?? '').toString(),
      assistantReply: (json['assistantReply'] ?? '').toString(),
      executedTools: rawTools is List
          ? rawTools
              .whereType<Map<dynamic, dynamic>>()
              .map(
                (e) => ExecutedToolOutcome.fromJson(
                  Map<String, dynamic>.from(e),
                ),
              )
              .toList(growable: false)
          : const <ExecutedToolOutcome>[],
      provider: json['provider']?.toString(),
      simulated: json['simulated'] == true,
      createdAt: _parseDate(json['createdAt']) ?? DateTime.now().toUtc(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'messageId': messageId,
        'conversationId': conversationId,
        'assistantReply': assistantReply,
        'executedTools': executedTools.map((e) => e.toJson()).toList(),
        if (provider != null) 'provider': provider,
        'simulated': simulated,
        'createdAt': createdAt.toUtc().toIso8601String(),
      };
}

class VoiceTurnResponse {
  const VoiceTurnResponse({
    required this.messageId,
    required this.conversationId,
    required this.transcript,
    required this.assistantReply,
    required this.executedTools,
    required this.audioBase64,
    required this.audioFormat,
    required this.sampleRateHz,
    required this.channels,
    required this.durationMs,
    required this.createdAt,
    this.provider,
    this.simulated = false,
  });

  final String messageId;
  final String conversationId;
  final String transcript;
  final String assistantReply;
  final List<ExecutedToolOutcome> executedTools;
  final String audioBase64;
  final String audioFormat;
  final int sampleRateHz;
  final int channels;
  final int durationMs;
  final String? provider;
  final bool simulated;
  final DateTime createdAt;

  factory VoiceTurnResponse.fromJson(Map<String, dynamic> json) {
    final rawTools = json['executedTools'];
    return VoiceTurnResponse(
      messageId: (json['messageId'] ?? '').toString(),
      conversationId: (json['conversationId'] ?? '').toString(),
      transcript: (json['transcript'] ?? '').toString(),
      assistantReply: (json['assistantReply'] ?? '').toString(),
      executedTools: rawTools is List
          ? rawTools
              .whereType<Map<dynamic, dynamic>>()
              .map(
                (e) => ExecutedToolOutcome.fromJson(
                  Map<String, dynamic>.from(e),
                ),
              )
              .toList(growable: false)
          : const <ExecutedToolOutcome>[],
      audioBase64: (json['audioBase64'] ?? '').toString(),
      audioFormat: (json['audioFormat'] ?? 'WAV').toString(),
      sampleRateHz: _asInt(json['sampleRateHz']) ?? 16000,
      channels: _asInt(json['channels']) ?? 1,
      durationMs: _asInt(json['durationMs']) ?? 0,
      provider: json['provider']?.toString(),
      simulated: json['simulated'] == true,
      createdAt: _parseDate(json['createdAt']) ?? DateTime.now().toUtc(),
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'messageId': messageId,
        'conversationId': conversationId,
        'transcript': transcript,
        'assistantReply': assistantReply,
        'executedTools': executedTools.map((e) => e.toJson()).toList(),
        'audioBase64': audioBase64,
        'audioFormat': audioFormat,
        'sampleRateHz': sampleRateHz,
        'channels': channels,
        'durationMs': durationMs,
        if (provider != null) 'provider': provider,
        'simulated': simulated,
        'createdAt': createdAt.toUtc().toIso8601String(),
      };
}

/// Envelope emitted by `ClientWebSocketHandler.java` on `/ws/client`.
class TenantRealtimeEvent {
  const TenantRealtimeEvent({
    required this.version,
    required this.eventId,
    required this.eventType,
    required this.tenantId,
    required this.occurredAt,
    required this.payload,
  });

  final String version;
  final String eventId;
  final String eventType;
  final String tenantId;
  final DateTime occurredAt;
  final Map<String, dynamic> payload;

  factory TenantRealtimeEvent.fromJson(Map<String, dynamic> json) {
    final rawPayload = json['payload'];
    return TenantRealtimeEvent(
      version: (json['version'] ?? '1.0').toString(),
      eventId: (json['eventId'] ?? '').toString(),
      eventType: (json['eventType'] ?? '').toString(),
      tenantId: (json['tenantId'] ?? '').toString(),
      occurredAt: _parseDate(json['occurredAt']) ?? DateTime.now().toUtc(),
      payload: rawPayload is Map
          ? Map<String, dynamic>.from(rawPayload)
          : const <String, dynamic>{},
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
        'version': version,
        'eventId': eventId,
        'eventType': eventType,
        'tenantId': tenantId,
        'occurredAt': occurredAt.toUtc().toIso8601String(),
        'payload': payload,
      };
}

int? _asInt(dynamic value) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value);
  return null;
}

DateTime? _parseDate(dynamic value) {
  if (value == null) return null;
  if (value is DateTime) return value;
  return DateTime.tryParse(value.toString());
}
