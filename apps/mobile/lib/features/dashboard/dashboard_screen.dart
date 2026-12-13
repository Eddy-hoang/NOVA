import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';

import '../../core/api/nova_api_client.dart';
import '../../core/api/nova_models.dart';
import '../../core/auth/auth_provider.dart';
import '../../core/realtime/ws_client_provider.dart';
import '../../core/router/app_router.dart';
import '../../core/theme/nova_theme.dart';
import '../../shared/widgets/nova_face_widget.dart';

class DashboardSnapshot {
  const DashboardSnapshot({
    required this.robots,
    required this.devices,
    required this.conversations,
  });

  final List<RobotDto> robots;
  final List<IotDeviceDto> devices;
  final List<ConversationDto> conversations;
}

final dashboardDataProvider =
    FutureProvider.autoDispose<DashboardSnapshot>((ref) async {
  final api = ref.watch(novaApiClientProvider);
  final results = await Future.wait<dynamic>(<Future<dynamic>>[
    api.listRobots(),
    api.listDevices(page: 0, size: 10),
    api.listConversations(),
  ]);
  return DashboardSnapshot(
    robots: results[0] as List<RobotDto>,
    devices: (results[1] as IotDevicePageResponse).items,
    conversations: results[2] as List<ConversationDto>,
  );
});

class DashboardScreen extends ConsumerWidget {
  const DashboardScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final auth = ref.watch(authProvider).valueOrNull;
    final wsState = ref.watch(wsClientControllerProvider);
    final snapshotAsync = ref.watch(dashboardDataProvider);

    ref.listen<AsyncValue<TenantRealtimeEvent>>(
      realtimeEventsStreamProvider,
      (_, next) {
        if (next.hasValue) {
          ref.invalidate(dashboardDataProvider);
        }
      },
    );

    final theme = Theme.of(context);

    return Scaffold(
      appBar: AppBar(
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Hello, ${auth?.user?.displayName ?? 'Explorer'}',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            Text(
              _wsLabel(wsState.status),
              style: theme.textTheme.labelSmall?.copyWith(
                color: wsState.status == WsConnectionStatus.connected
                    ? NovaColors.success
                    : NovaColors.warning,
              ),
            ),
          ],
        ),
        actions: <Widget>[
          IconButton(
            tooltip: 'Refresh dashboard',
            icon: const Icon(Icons.refresh),
            onPressed: () => ref.invalidate(dashboardDataProvider),
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(dashboardDataProvider);
          await ref.read(dashboardDataProvider.future);
        },
        child: snapshotAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => _DashboardErrorView(
            message: error is ProblemDetailsException
                ? error.userMessage
                : error.toString(),
            onRetry: () => ref.invalidate(dashboardDataProvider),
          ),
          data: (data) {
            final primaryRobot =
                data.robots.isNotEmpty ? data.robots.first : null;
            final onlineRobots = data.robots.where((r) => r.isOnline).length;
            final onlineDevices = data.devices.where((d) => d.isOnline).length;

            return ListView(
              padding: const EdgeInsets.all(16),
              children: <Widget>[
                // Hero robot card
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Row(
                      children: <Widget>[
                        NovaFaceWidget(
                          emotion: NovaEmotion.fromBackendString(
                            primaryRobot?.emotionState,
                          ),
                          size: 88,
                          micActive:
                              primaryRobot?.emotionState.toUpperCase() ==
                                  'LISTENING',
                        ),
                        const SizedBox(width: 16),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: <Widget>[
                              Text(
                                primaryRobot?.name ?? 'No Robot Paired Yet',
                                style: theme.textTheme.titleMedium?.copyWith(
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                              const SizedBox(height: 4),
                              Text(
                                primaryRobot != null
                                    ? 'Status: ${primaryRobot.status} · Emotion: ${primaryRobot.emotionState}'
                                    : 'Pair an ESP32-S3 NOVA robot or simulator to start.',
                                style: theme.textTheme.bodySmall,
                              ),
                              const SizedBox(height: 10),
                              Wrap(
                                spacing: 8,
                                children: <Widget>[
                                  ActionChip(
                                    avatar: const Icon(
                                      Icons.smart_toy_outlined,
                                      size: 16,
                                    ),
                                    label: Text(
                                      primaryRobot != null
                                          ? 'Manage Robot'
                                          : 'Pair Robot',
                                    ),
                                    onPressed: () =>
                                        context.go(AppRoutes.robot),
                                  ),
                                  ActionChip(
                                    avatar: const Icon(
                                      Icons.mic_none,
                                      size: 16,
                                    ),
                                    label: const Text('Voice Chat'),
                                    onPressed: () => context.go(AppRoutes.chat),
                                  ),
                                ],
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                // Summary KPI row
                Row(
                  children: <Widget>[
                    Expanded(
                      child: _MetricTile(
                        title: 'Robots',
                        value: '$onlineRobots / ${data.robots.length}',
                        subtitle: 'Online',
                        icon: Icons.smart_toy,
                        accent: NovaColors.cyanDark,
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: _MetricTile(
                        title: 'IoT Devices',
                        value: '$onlineDevices / ${data.devices.length}',
                        subtitle: 'Connected',
                        icon: Icons.lightbulb_outline,
                        accent: NovaColors.success,
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: _MetricTile(
                        title: 'Chats',
                        value: '${data.conversations.length}',
                        subtitle: 'Sessions',
                        icon: Icons.forum_outlined,
                        accent: NovaColors.indigoDark,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 20),
                _SectionHeader(
                  title: 'IoT Devices',
                  actionLabel: 'View all',
                  onAction: () => context.go(AppRoutes.iot),
                ),
                const SizedBox(height: 8),
                if (data.devices.isEmpty)
                  const _EmptyHintCard(
                    icon: Icons.devices_other,
                    text: 'No IoT devices registered in this workspace yet.',
                  )
                else
                  ...data.devices.take(3).map(
                        (device) => Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: Card(
                            child: ListTile(
                              leading: Icon(
                                _deviceIcon(device.deviceType),
                                color: device.isOnline
                                    ? NovaColors.success
                                    : theme.colorScheme.outline,
                              ),
                              title: Text(device.name),
                              subtitle: Text(
                                '${device.deviceCode} · ${device.deviceType} · ${device.connectivityStatus}',
                              ),
                              trailing: Chip(
                                label: Text(
                                  device.isPoweredOn ? 'ON' : 'OFF',
                                  style: const TextStyle(fontSize: 11),
                                ),
                              ),
                              onTap: () => context.go(AppRoutes.iot),
                            ),
                          ),
                        ),
                      ),
                const SizedBox(height: 16),
                _SectionHeader(
                  title: 'Recent Conversations',
                  actionLabel: 'Open chat',
                  onAction: () => context.go(AppRoutes.chat),
                ),
                const SizedBox(height: 8),
                if (data.conversations.isEmpty)
                  const _EmptyHintCard(
                    icon: Icons.chat_bubble_outline,
                    text: 'Start a text or voice conversation with NOVA.',
                  )
                else
                  ...data.conversations.take(4).map(
                        (conv) => Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: Card(
                            child: ListTile(
                              leading: const Icon(Icons.chat_outlined),
                              title: Text(
                                conv.title,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                              ),
                              subtitle: Text(
                                DateFormat.yMMMd()
                                    .add_Hm()
                                    .format(conv.createdAt.toLocal()),
                              ),
                              trailing: const Icon(Icons.chevron_right),
                              onTap: () => context.go(AppRoutes.chat),
                            ),
                          ),
                        ),
                      ),
              ],
            );
          },
        ),
      ),
    );
  }

  String _wsLabel(WsConnectionStatus status) {
    return switch (status) {
      WsConnectionStatus.connected => 'Realtime: Connected (/ws/client)',
      WsConnectionStatus.connecting => 'Realtime: Connecting...',
      WsConnectionStatus.reconnecting => 'Realtime: Reconnecting...',
      WsConnectionStatus.disconnected => 'Realtime: Offline',
    };
  }

  IconData _deviceIcon(String deviceType) {
    return switch (deviceType.toUpperCase()) {
      'LIGHT' => Icons.lightbulb_outline,
      'FAN' => Icons.air,
      'PLUG' => Icons.power,
      'SENSOR' => Icons.sensors,
      _ => Icons.devices_other,
    };
  }
}

class _MetricTile extends StatelessWidget {
  const _MetricTile({
    required this.title,
    required this.value,
    required this.subtitle,
    required this.icon,
    required this.accent,
  });

  final String title;
  final String value;
  final String subtitle;
  final IconData icon;
  final Color accent;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Icon(icon, size: 18, color: accent),
            const SizedBox(height: 8),
            Text(
              value,
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w800,
              ),
            ),
            Text(
              '$title · $subtitle',
              style: theme.textTheme.labelSmall?.copyWith(
                color: theme.colorScheme.onSurface.withAlpha(155),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SectionHeader extends StatelessWidget {
  const _SectionHeader({
    required this.title,
    required this.actionLabel,
    required this.onAction,
  });

  final String title;
  final String actionLabel;
  final VoidCallback onAction;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: <Widget>[
        Text(
          title,
          style: Theme.of(context).textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w700,
              ),
        ),
        const Spacer(),
        TextButton(onPressed: onAction, child: Text(actionLabel)),
      ],
    );
  }
}

class _EmptyHintCard extends StatelessWidget {
  const _EmptyHintCard({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Row(
          children: <Widget>[
            Icon(icon, size: 22),
            const SizedBox(width: 12),
            Expanded(child: Text(text)),
          ],
        ),
      ),
    );
  }
}

class _DashboardErrorView extends StatelessWidget {
  const _DashboardErrorView({
    required this.message,
    required this.onRetry,
  });

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.all(24),
      children: <Widget>[
        const SizedBox(height: 48),
        const Center(
          child: NovaFaceWidget(emotion: NovaEmotion.error, size: 108),
        ),
        const SizedBox(height: 16),
        Text(
          'Unable to load workspace data',
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.titleMedium,
        ),
        const SizedBox(height: 8),
        Text(message, textAlign: TextAlign.center),
        const SizedBox(height: 16),
        FilledButton.icon(
          onPressed: onRetry,
          icon: const Icon(Icons.refresh),
          label: const Text('Retry'),
        ),
      ],
    );
  }
}
