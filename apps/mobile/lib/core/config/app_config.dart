import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Runtime configuration injected via `--dart-define` without hardcoding secrets.
class AppConfig {
  const AppConfig({
    required this.apiBaseUrl,
    this.connectTimeout = const Duration(seconds: 15),
    this.receiveTimeout = const Duration(seconds: 30),
  });

  /// Defaults to Android Emulator host loopback (`10.0.2.2:8080/api/v1`).
  /// Override with:
  /// `flutter run --dart-define=API_BASE_URL=http://192.168.1.102:8080/api/v1`
  static const String _envApiBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'http://10.0.2.2:8080/api/v1',
  );

  final String apiBaseUrl;
  final Duration connectTimeout;
  final Duration receiveTimeout;

  factory AppConfig.fromEnvironment() {
    final normalized = _envApiBaseUrl.trim().replaceAll(RegExp(r'/+$'), '');
    return AppConfig(apiBaseUrl: normalized);
  }

  /// Derives the tenant-isolated `/ws/client` URI from [apiBaseUrl].
  /// Example: `https://api.nova.local/api/v1` -> `wss://api.nova.local/ws/client`.
  Uri wsClientUri({String? token}) {
    final apiUri = Uri.parse(apiBaseUrl);
    final wsScheme = apiUri.scheme == 'https' ? 'wss' : 'ws';
    return Uri(
      scheme: wsScheme,
      host: apiUri.host,
      port: apiUri.hasPort ? apiUri.port : null,
      path: '/ws/client',
      queryParameters: token != null && token.isNotEmpty
          ? <String, String>{'token': token}
          : null,
    );
  }

  bool get isCleartext => Uri.parse(apiBaseUrl).scheme == 'http';
}

final appConfigProvider = Provider<AppConfig>((ref) {
  return AppConfig.fromEnvironment();
});
