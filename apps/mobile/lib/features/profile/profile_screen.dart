import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/auth/auth_provider.dart';
import '../../core/config/app_config.dart';
import '../../core/realtime/ws_client_provider.dart';
import '../../core/router/app_router.dart';
import '../../core/theme/nova_theme.dart';

class ProfileScreen extends ConsumerStatefulWidget {
  const ProfileScreen({super.key});

  @override
  ConsumerState<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends ConsumerState<ProfileScreen> {
  bool _showPrivacyBadges = true;
  bool _localAlertsEnabled = true;
  bool _requireConfirmDangerousTools = true;

  Future<void> _signOut() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Sign Out'),
        content: const Text(
          'Revoke your current refresh token and clear secure local credentials?',
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: NovaColors.danger),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Sign Out'),
          ),
        ],
      ),
    );

    if (confirmed != true) return;
    await ref.read(authProvider.notifier).logout();
    if (mounted) {
      context.go(AppRoutes.login);
    }
  }

  @override
  Widget build(BuildContext context) {
    final auth = ref.watch(authProvider).valueOrNull;
    final user = auth?.user;
    final themeMode = ref.watch(themeModeProvider);
    final config = ref.watch(appConfigProvider);
    final wsState = ref.watch(wsClientControllerProvider);
    final theme = Theme.of(context);

    return Scaffold(
      appBar: AppBar(title: const Text('Profile & Privacy')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: <Widget>[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: <Widget>[
                  CircleAvatar(
                    radius: 28,
                    backgroundColor: theme.colorScheme.primary.withAlpha(32),
                    child: Text(
                      (user?.displayName.isNotEmpty ?? false)
                          ? user!.displayName[0].toUpperCase()
                          : 'N',
                      style: theme.textTheme.titleLarge?.copyWith(
                        fontWeight: FontWeight.w800,
                        color: theme.colorScheme.primary,
                      ),
                    ),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          user?.displayName ?? 'Authenticated User',
                          style: theme.textTheme.titleMedium?.copyWith(
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        Text(
                          user?.email ?? '-',
                          style: theme.textTheme.bodySmall,
                        ),
                        const SizedBox(height: 4),
                        Text(
                          'Tenant: ${user?.tenantId ?? '-'}',
                          style: theme.textTheme.labelSmall,
                          overflow: TextOverflow.ellipsis,
                        ),
                        if (user != null && user.roles.isNotEmpty)
                          Text(
                            'Roles: ${user.roles.join(', ')}',
                            style: theme.textTheme.labelSmall,
                          ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Column(
              children: <Widget>[
                ListTile(
                  leading: const Icon(Icons.palette_outlined),
                  title: const Text('Theme'),
                  subtitle: Text(
                    themeMode == ThemeMode.dark ? 'Dark Mode' : 'Light Mode',
                  ),
                  trailing: Switch(
                    value: themeMode == ThemeMode.dark,
                    onChanged: (_) =>
                        ref.read(themeModeProvider.notifier).toggle(),
                  ),
                ),
                const Divider(height: 1),
                SwitchListTile(
                  secondary: const Icon(Icons.privacy_tip_outlined),
                  title: const Text('Show Mic/Cam Privacy Badges'),
                  subtitle: const Text(
                    'Highlight active microphone or camera state on NOVA face.',
                  ),
                  value: _showPrivacyBadges,
                  onChanged: (v) => setState(() => _showPrivacyBadges = v),
                ),
                const Divider(height: 1),
                SwitchListTile(
                  secondary: const Icon(Icons.notifications_outlined),
                  title: const Text('Local Event Notifications'),
                  subtitle: const Text(
                    'Notify on Pomodoro completion, reminders, and robot/IoT changes.',
                  ),
                  value: _localAlertsEnabled,
                  onChanged: (v) => setState(() => _localAlertsEnabled = v),
                ),
                const Divider(height: 1),
                SwitchListTile(
                  secondary: const Icon(Icons.verified_user_outlined),
                  title: const Text('Confirm High-Risk Actions'),
                  subtitle: const Text(
                    'Require explicit confirmation before unpairing or sensitive commands.',
                  ),
                  value: _requireConfirmDangerousTools,
                  onChanged: (v) =>
                      setState(() => _requireConfirmDangerousTools = v),
                ),
              ],
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Column(
              children: <Widget>[
                ListTile(
                  leading: const Icon(Icons.dns_outlined),
                  title: const Text('Backend Endpoint'),
                  subtitle: Text(config.apiBaseUrl),
                ),
                const Divider(height: 1),
                ListTile(
                  leading: const Icon(Icons.wifi_tethering),
                  title: const Text('Realtime WebSocket (/ws/client)'),
                  subtitle: Text(
                    '${wsState.status.name.toUpperCase()}${wsState.lastError != null ? ' · ${wsState.lastError}' : ''}',
                  ),
                  trailing: TextButton(
                    onPressed: () => ref
                        .read(wsClientControllerProvider.notifier)
                        .reconnectNow(),
                    child: const Text('Reconnect'),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 20),
          FilledButton.icon(
            style: FilledButton.styleFrom(backgroundColor: NovaColors.danger),
            onPressed: _signOut,
            icon: const Icon(Icons.logout),
            label: const Text('Sign Out'),
          ),
        ],
      ),
    );
  }
}
