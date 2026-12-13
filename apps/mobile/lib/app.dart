import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/notifications/local_notification_service.dart';
import 'core/realtime/ws_client_provider.dart';
import 'core/router/app_router.dart';
import 'core/theme/nova_theme.dart';

class NovaMobileApp extends ConsumerStatefulWidget {
  const NovaMobileApp({super.key});

  @override
  ConsumerState<NovaMobileApp> createState() => _NovaMobileAppState();
}

class _NovaMobileAppState extends ConsumerState<NovaMobileApp> {
  @override
  void initState() {
    super.initState();
    Future<void>.microtask(() async {
      await ref.read(localNotificationServiceProvider).initialize();
    });
  }

  @override
  Widget build(BuildContext context) {
    final router = ref.watch(appRouterProvider);
    final themeMode = ref.watch(themeModeProvider);
    // Keep the tenant WebSocket lifecycle synced with authentication state.
    ref.watch(wsClientControllerProvider);

    return MaterialApp.router(
      title: 'NOVA AIoT',
      debugShowCheckedModeBanner: false,
      theme: NovaTheme.lightTheme,
      darkTheme: NovaTheme.darkTheme,
      themeMode: themeMode,
      routerConfig: router,
    );
  }
}
