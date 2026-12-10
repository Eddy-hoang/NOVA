import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../api/nova_api_client.dart';
import '../api/nova_models.dart';
import 'token_storage.dart';

enum AuthStatus {
  unauthenticated,
  authenticated,
}

class AuthState {
  const AuthState({
    required this.status,
    required this.onboardingCompleted,
    this.user,
    this.accessToken,
  });

  const AuthState.unauthenticated({required bool onboardingCompleted})
      : this(
          status: AuthStatus.unauthenticated,
          onboardingCompleted: onboardingCompleted,
        );

  const AuthState.authenticated({
    required UserProfile user,
    required String accessToken,
    bool onboardingCompleted = true,
  }) : this(
          status: AuthStatus.authenticated,
          onboardingCompleted: onboardingCompleted,
          user: user,
          accessToken: accessToken,
        );

  final AuthStatus status;
  final bool onboardingCompleted;
  final UserProfile? user;
  final String? accessToken;

  bool get isAuthenticated =>
      status == AuthStatus.authenticated && user != null;
}

class AuthNotifier extends AsyncNotifier<AuthState> {
  @override
  Future<AuthState> build() async {
    ref.listen<int>(sessionExpiredSignalProvider, (prev, next) {
      if (prev != null && next != prev) {
        final onboardingDone = state.valueOrNull?.onboardingCompleted ?? true;
        state = AsyncData<AuthState>(
          AuthState.unauthenticated(onboardingCompleted: onboardingDone),
        );
      }
    });

    final storage = ref.read(tokenStorageProvider);
    final api = ref.read(novaApiClientProvider);

    final onboardingCompleted = await storage.hasCompletedOnboarding();
    final accessToken = await storage.readAccessToken();
    final refreshToken = await storage.readRefreshToken();

    if (accessToken == null || accessToken.isEmpty) {
      return AuthState.unauthenticated(
        onboardingCompleted: onboardingCompleted,
      );
    }

    try {
      final profile = await api.getCurrentUser();
      final latestToken = await storage.readAccessToken() ?? accessToken;
      return AuthState.authenticated(
        user: profile,
        accessToken: latestToken,
        onboardingCompleted: onboardingCompleted,
      );
    } catch (_) {
      if (refreshToken != null && refreshToken.isNotEmpty) {
        try {
          final refreshed = await api.refreshToken(refreshToken);
          await storage.saveTokens(
            accessToken: refreshed.accessToken,
            refreshToken: refreshed.refreshToken,
          );
          final profile = await api.getCurrentUser();
          return AuthState.authenticated(
            user: profile,
            accessToken: refreshed.accessToken,
            onboardingCompleted: onboardingCompleted,
          );
        } catch (_) {
          await storage.clearTokens();
        }
      } else {
        await storage.clearTokens();
      }
      return AuthState.unauthenticated(
        onboardingCompleted: onboardingCompleted,
      );
    }
  }

  Future<void> completeOnboarding() async {
    final storage = ref.read(tokenStorageProvider);
    await storage.markOnboardingCompleted();
    final current = state.valueOrNull;
    if (current != null) {
      state = AsyncData<AuthState>(
        AuthState(
          status: current.status,
          onboardingCompleted: true,
          user: current.user,
          accessToken: current.accessToken,
        ),
      );
    } else {
      state = const AsyncData<AuthState>(
        AuthState.unauthenticated(onboardingCompleted: true),
      );
    }
  }

  Future<void> login({
    required String email,
    required String password,
  }) async {
    final api = ref.read(novaApiClientProvider);
    final storage = ref.read(tokenStorageProvider);

    final tokens = await api.login(email: email, password: password);
    await storage.saveTokens(
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
    );
    await storage.markOnboardingCompleted();

    final profile = await api.getCurrentUser();
    state = AsyncData<AuthState>(
      AuthState.authenticated(
        user: profile,
        accessToken: tokens.accessToken,
        onboardingCompleted: true,
      ),
    );
  }

  Future<void> register({
    required String email,
    required String password,
    required String displayName,
  }) async {
    final api = ref.read(novaApiClientProvider);
    final storage = ref.read(tokenStorageProvider);

    final tokens = await api.register(
      email: email,
      password: password,
      displayName: displayName,
    );
    await storage.saveTokens(
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
    );
    await storage.markOnboardingCompleted();

    final profile = await api.getCurrentUser();
    state = AsyncData<AuthState>(
      AuthState.authenticated(
        user: profile,
        accessToken: tokens.accessToken,
        onboardingCompleted: true,
      ),
    );
  }

  Future<void> refreshSession() async {
    final api = ref.read(novaApiClientProvider);
    final storage = ref.read(tokenStorageProvider);
    final currentRefresh = await storage.readRefreshToken();
    if (currentRefresh == null || currentRefresh.isEmpty) {
      await logout();
      return;
    }

    final tokens = await api.refreshToken(currentRefresh);
    await storage.saveTokens(
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
    );
    final profile = await api.getCurrentUser();
    state = AsyncData<AuthState>(
      AuthState.authenticated(
        user: profile,
        accessToken: tokens.accessToken,
        onboardingCompleted: true,
      ),
    );
  }

  Future<void> logout() async {
    final api = ref.read(novaApiClientProvider);
    final storage = ref.read(tokenStorageProvider);

    try {
      final refresh = await storage.readRefreshToken();
      if (refresh != null && refresh.isNotEmpty) {
        await api.logout(refresh);
      }
    } catch (_) {
      // Always clear local credentials even when offline.
    } finally {
      await storage.clearTokens();
      state = const AsyncData<AuthState>(
        AuthState.unauthenticated(onboardingCompleted: true),
      );
    }
  }
}

final authProvider = AsyncNotifierProvider<AuthNotifier, AuthState>(
  AuthNotifier.new,
);
