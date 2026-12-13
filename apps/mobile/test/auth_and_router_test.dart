import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nova_mobile/core/api/nova_models.dart';
import 'package:nova_mobile/core/auth/auth_provider.dart';
import 'package:nova_mobile/core/auth/token_storage.dart';
import 'package:nova_mobile/core/router/app_router.dart';
import 'package:nova_mobile/features/auth/login_screen.dart';

void main() {
  group('GoRouter Auth Redirect Guard', () {
    const sampleUser = UserProfile(
      id: '11111111-1111-4111-8111-111111111111',
      tenantId: '22222222-2222-4222-8222-222222222222',
      email: 'student@nova.local',
      displayName: 'NOVA Student',
      roles: <String>['USER'],
    );

    test('keeps user on splash while auth state is loading', () {
      const loading = AsyncLoading<AuthState>();
      expect(
        evaluateAuthRedirect(authAsync: loading, location: AppRoutes.dashboard),
        AppRoutes.splash,
      );
      expect(
        evaluateAuthRedirect(authAsync: loading, location: AppRoutes.splash),
        isNull,
      );
    });

    test('redirects unauthenticated users from protected tabs to login', () {
      const unauth = AsyncData<AuthState>(
        AuthState.unauthenticated(onboardingCompleted: true),
      );

      for (final protectedPath in <String>[
        AppRoutes.dashboard,
        AppRoutes.robot,
        AppRoutes.chat,
        AppRoutes.iot,
        AppRoutes.learning,
        AppRoutes.profile,
      ]) {
        expect(
          evaluateAuthRedirect(authAsync: unauth, location: protectedPath),
          AppRoutes.login,
          reason: '$protectedPath must require authentication',
        );
      }

      expect(
        evaluateAuthRedirect(authAsync: unauth, location: AppRoutes.login),
        isNull,
      );
      expect(
        evaluateAuthRedirect(authAsync: unauth, location: AppRoutes.register),
        isNull,
      );
    });

    test('routes first-time unauthenticated users to onboarding', () {
      const firstRun = AsyncData<AuthState>(
        AuthState.unauthenticated(onboardingCompleted: false),
      );
      expect(
        evaluateAuthRedirect(authAsync: firstRun, location: AppRoutes.login),
        AppRoutes.onboarding,
      );
      expect(
        evaluateAuthRedirect(
          authAsync: firstRun,
          location: AppRoutes.onboarding,
        ),
        isNull,
      );
    });

    test('redirects authenticated users away from auth & splash screens', () {
      const authed = AsyncData<AuthState>(
        AuthState.authenticated(
          user: sampleUser,
          accessToken: 'jwt-token',
        ),
      );

      expect(
        evaluateAuthRedirect(authAsync: authed, location: AppRoutes.login),
        AppRoutes.dashboard,
      );
      expect(
        evaluateAuthRedirect(authAsync: authed, location: AppRoutes.splash),
        AppRoutes.dashboard,
      );
      expect(
        evaluateAuthRedirect(authAsync: authed, location: AppRoutes.chat),
        isNull,
      );
    });
  });

  group('LoginScreen form validation', () {
    testWidgets('shows validation errors on empty or malformed credentials',
        (WidgetTester tester) async {
      await tester.pumpWidget(
        ProviderScope(
          overrides: <Override>[
            tokenStorageProvider.overrideWithValue(MemoryTokenStorage()),
          ],
          child: const MaterialApp(home: LoginScreen()),
        ),
      );

      // Empty submit
      await tester.tap(
        find.byKey(const ValueKey<String>('login-submit-button')),
      );
      await tester.pump();

      expect(find.text('Email is required.'), findsOneWidget);
      expect(find.text('Password is required.'), findsOneWidget);

      // Malformed email & short password
      await tester.enterText(
        find.byKey(const ValueKey<String>('login-email-field')),
        'not-an-email',
      );
      await tester.enterText(
        find.byKey(const ValueKey<String>('login-password-field')),
        '123',
      );
      await tester.tap(
        find.byKey(const ValueKey<String>('login-submit-button')),
      );
      await tester.pump();

      expect(find.text('Enter a valid email address.'), findsOneWidget);
      expect(
        find.text('Password must be at least 6 characters.'),
        findsOneWidget,
      );
    });
  });
}
