import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Abstraction over encrypted token persistence so unit/widget tests can swap
/// an in-memory implementation without platform channels.
abstract class TokenStorage {
  Future<String?> readAccessToken();
  Future<String?> readRefreshToken();
  Future<void> saveTokens({
    required String accessToken,
    required String refreshToken,
  });
  Future<void> clearTokens();
  Future<bool> hasCompletedOnboarding();
  Future<void> markOnboardingCompleted();
}

class SecureTokenStorage implements TokenStorage {
  SecureTokenStorage([FlutterSecureStorage? storage])
      : _storage = storage ??
            const FlutterSecureStorage(
              aOptions: AndroidOptions(encryptedSharedPreferences: true),
            );

  static const String _kAccessToken = 'nova_access_token';
  static const String _kRefreshToken = 'nova_refresh_token';
  static const String _kOnboardingDone = 'nova_onboarding_done';

  final FlutterSecureStorage _storage;

  @override
  Future<String?> readAccessToken() => _storage.read(key: _kAccessToken);

  @override
  Future<String?> readRefreshToken() => _storage.read(key: _kRefreshToken);

  @override
  Future<void> saveTokens({
    required String accessToken,
    required String refreshToken,
  }) async {
    await Future.wait<void>(<Future<void>>[
      _storage.write(key: _kAccessToken, value: accessToken),
      _storage.write(key: _kRefreshToken, value: refreshToken),
    ]);
  }

  @override
  Future<void> clearTokens() async {
    await Future.wait<void>(<Future<void>>[
      _storage.delete(key: _kAccessToken),
      _storage.delete(key: _kRefreshToken),
    ]);
  }

  @override
  Future<bool> hasCompletedOnboarding() async {
    final flag = await _storage.read(key: _kOnboardingDone);
    return flag == 'true';
  }

  @override
  Future<void> markOnboardingCompleted() async {
    await _storage.write(key: _kOnboardingDone, value: 'true');
  }
}

/// In-memory [TokenStorage] intended for automated unit & widget tests.
class MemoryTokenStorage implements TokenStorage {
  MemoryTokenStorage({
    String? accessToken,
    String? refreshToken,
    bool onboardingDone = true,
  })  : _accessToken = accessToken,
        _refreshToken = refreshToken,
        _onboardingDone = onboardingDone;

  String? _accessToken;
  String? _refreshToken;
  bool _onboardingDone;

  @override
  Future<String?> readAccessToken() async => _accessToken;

  @override
  Future<String?> readRefreshToken() async => _refreshToken;

  @override
  Future<void> saveTokens({
    required String accessToken,
    required String refreshToken,
  }) async {
    _accessToken = accessToken;
    _refreshToken = refreshToken;
  }

  @override
  Future<void> clearTokens() async {
    _accessToken = null;
    _refreshToken = null;
  }

  @override
  Future<bool> hasCompletedOnboarding() async => _onboardingDone;

  @override
  Future<void> markOnboardingCompleted() async {
    _onboardingDone = true;
  }
}

final tokenStorageProvider = Provider<TokenStorage>((ref) {
  return SecureTokenStorage();
});
