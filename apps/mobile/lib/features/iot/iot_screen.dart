import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/api/nova_api_client.dart';
import '../../core/api/nova_models.dart';
import '../../core/realtime/ws_client_provider.dart';
import '../../core/theme/nova_theme.dart';

final iotDevicesProvider =
    FutureProvider.autoDispose<IotDevicePageResponse>((ref) {
  return ref.watch(novaApiClientProvider).listDevices(page: 0, size: 50);
});

class _CommandHistoryEntry {
  const _CommandHistoryEntry({
    required this.deviceName,
    required this.action,
    required this.response,
  });

  final String deviceName;
  final String action;
  final DeviceCommandResponse response;
}

class IotScreen extends ConsumerStatefulWidget {
  const IotScreen({super.key});

  @override
  ConsumerState<IotScreen> createState() => _IotScreenState();
}

class _IotScreenState extends ConsumerState<IotScreen> {
  final List<_CommandHistoryEntry> _history = <_CommandHistoryEntry>[];
  final Set<String> _busyDeviceIds = <String>{};

  Future<void> _sendCommand(
    IotDeviceDto device,
    String action, {
    Map<String, dynamic>? parameters,
  }) async {
    setState(() => _busyDeviceIds.add(device.id));
    try {
      final api = ref.read(novaApiClientProvider);
      final result = await api.sendDeviceCommand(
        device.id,
        action: action,
        parameters: parameters,
      );
      if (!mounted) return;
      setState(() {
        _history.insert(
          0,
          _CommandHistoryEntry(
            deviceName: device.name,
            action: action,
            response: result,
          ),
        );
      });
      ref.invalidate(iotDevicesProvider);
    } on ProblemDetailsException catch (err) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(err.userMessage),
          backgroundColor: NovaColors.danger,
        ),
      );
    } finally {
      if (mounted) {
        setState(() => _busyDeviceIds.remove(device.id));
      }
    }
  }

  Future<void> _refreshCommandStatus(int index) async {
    final entry = _history[index];
    try {
      final updated =
          await ref.read(novaApiClientProvider).getDeviceCommandStatus(
                entry.response.deviceId,
                entry.response.commandId,
              );
      if (!mounted) return;
      setState(() {
        _history[index] = _CommandHistoryEntry(
          deviceName: entry.deviceName,
          action: entry.action,
          response: updated,
        );
      });
    } on ProblemDetailsException catch (err) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(err.userMessage)),
      );
    }
  }

  Future<void> _openRegisterDeviceDialog() async {
    final codeCtrl = TextEditingController();
    final nameCtrl = TextEditingController();
    final roomCtrl = TextEditingController(text: 'Study Desk');
    var selectedType = 'LIGHT';

    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialogState) => AlertDialog(
          title: const Text('Register IoT Device'),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: <Widget>[
                TextField(
                  controller: codeCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Device Code (e.g. desk-lamp-01)',
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: nameCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Display Name',
                  ),
                ),
                const SizedBox(height: 10),
                DropdownButtonFormField<String>(
                  initialValue: selectedType,
                  decoration: const InputDecoration(labelText: 'Device Type'),
                  items: const <DropdownMenuItem<String>>[
                    DropdownMenuItem(value: 'LIGHT', child: Text('LIGHT')),
                    DropdownMenuItem(value: 'FAN', child: Text('FAN')),
                    DropdownMenuItem(value: 'PLUG', child: Text('PLUG')),
                    DropdownMenuItem(value: 'SENSOR', child: Text('SENSOR')),
                  ],
                  onChanged: (v) {
                    if (v != null) setDialogState(() => selectedType = v);
                  },
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: roomCtrl,
                  decoration: const InputDecoration(labelText: 'Room Name'),
                ),
              ],
            ),
          ),
          actions: <Widget>[
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: const Text('Register'),
            ),
          ],
        ),
      ),
    );

    if (confirmed != true) return;
    try {
      await ref.read(novaApiClientProvider).registerDevice(
            deviceCode: codeCtrl.text,
            name: nameCtrl.text,
            deviceType: selectedType,
            roomName: roomCtrl.text,
          );
      ref.invalidate(iotDevicesProvider);
    } on ProblemDetailsException catch (err) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(err.userMessage),
          backgroundColor: NovaColors.danger,
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final devicesAsync = ref.watch(iotDevicesProvider);

    ref.listen<AsyncValue<TenantRealtimeEvent>>(
      realtimeEventsStreamProvider,
      (_, next) {
        if (next.valueOrNull?.eventType == 'DEVICE_STATE_UPDATED') {
          ref.invalidate(iotDevicesProvider);
        }
      },
    );

    return Scaffold(
      appBar: AppBar(
        title: const Text('IoT Devices'),
        actions: <Widget>[
          IconButton(
            tooltip: 'Register IoT device',
            icon: const Icon(Icons.add),
            onPressed: _openRegisterDeviceDialog,
          ),
          IconButton(
            tooltip: 'Refresh devices',
            icon: const Icon(Icons.refresh),
            onPressed: () => ref.invalidate(iotDevicesProvider),
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(iotDevicesProvider);
          await ref.read(iotDevicesProvider.future);
        },
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: <Widget>[
            devicesAsync.when(
              loading: () => const Padding(
                padding: EdgeInsets.all(32),
                child: Center(child: CircularProgressIndicator()),
              ),
              error: (err, _) => Card(
                child: Padding(
                  padding: const EdgeInsets.all(16),
                  child: Column(
                    children: <Widget>[
                      Text(
                        err is ProblemDetailsException
                            ? err.userMessage
                            : err.toString(),
                      ),
                      const SizedBox(height: 10),
                      OutlinedButton(
                        onPressed: () => ref.invalidate(iotDevicesProvider),
                        child: const Text('Retry'),
                      ),
                    ],
                  ),
                ),
              ),
              data: (page) {
                if (page.items.isEmpty) {
                  return Card(
                    child: Padding(
                      padding: const EdgeInsets.all(20),
                      child: Column(
                        children: <Widget>[
                          const Icon(Icons.devices_other, size: 40),
                          const SizedBox(height: 10),
                          const Text(
                            'No IoT devices registered yet. Add your smart light, fan, plug, or sensor.',
                            textAlign: TextAlign.center,
                          ),
                          const SizedBox(height: 12),
                          FilledButton.tonalIcon(
                            onPressed: _openRegisterDeviceDialog,
                            icon: const Icon(Icons.add),
                            label: const Text('Register Device'),
                          ),
                        ],
                      ),
                    ),
                  );
                }
                return Column(
                  children: page.items.map((device) {
                    final busy = _busyDeviceIds.contains(device.id);
                    return Padding(
                      padding: const EdgeInsets.only(bottom: 12),
                      child: _IotDeviceCard(
                        device: device,
                        busy: busy,
                        onTogglePower: (turnOn) => _sendCommand(
                          device,
                          turnOn ? 'TURN_ON' : 'TURN_OFF',
                        ),
                        onSyncState: () => _sendCommand(device, 'SYNC_STATE'),
                      ),
                    );
                  }).toList(growable: false),
                );
              },
            ),
            const SizedBox(height: 12),
            Text(
              'Recent Command History (Idempotent MQTT)',
              style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
            ),
            const SizedBox(height: 8),
            if (_history.isEmpty)
              const Card(
                child: Padding(
                  padding: EdgeInsets.all(14),
                  child: Text(
                    'Dispatched commands and MQTT ACK states will appear here.',
                  ),
                ),
              )
            else
              Card(
                child: ListView.separated(
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  itemCount: _history.length.clamp(0, 8),
                  separatorBuilder: (_, __) => const Divider(height: 1),
                  itemBuilder: (context, index) {
                    final entry = _history[index];
                    return ListTile(
                      dense: true,
                      title: Text('${entry.deviceName} · ${entry.action}'),
                      subtitle: Text(
                        '${entry.response.status} · ${DateFormat.Hms().format(entry.response.dispatchedAt.toLocal())}',
                      ),
                      trailing: IconButton(
                        tooltip: 'Poll ACK status',
                        icon: const Icon(Icons.sync, size: 18),
                        onPressed: () => _refreshCommandStatus(index),
                      ),
                    );
                  },
                ),
              ),
            const SizedBox(height: 16),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Row(
                      children: <Widget>[
                        const Icon(Icons.auto_awesome_outlined, size: 18),
                        const SizedBox(width: 8),
                        Text(
                          'Scenes & Automation (Phase 7 Ready)',
                          style:
                              Theme.of(context).textTheme.titleSmall?.copyWith(
                                    fontWeight: FontWeight.w700,
                                  ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 6),
                    const Text(
                      'Study Mode, Night Mode, and sensor-triggered automation rules will connect automatically when Phase 7 automation endpoints land in the Java backend.',
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _IotDeviceCard extends StatelessWidget {
  const _IotDeviceCard({
    required this.device,
    required this.busy,
    required this.onTogglePower,
    required this.onSyncState,
  });

  final IotDeviceDto device;
  final bool busy;
  final ValueChanged<bool> onTogglePower;
  final VoidCallback onSyncState;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final isSensor = device.deviceType.toUpperCase() == 'SENSOR';

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                Icon(
                  isSensor ? Icons.sensors : Icons.lightbulb_outline,
                  color: device.isOnline
                      ? NovaColors.success
                      : theme.colorScheme.outline,
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      Text(
                        device.name,
                        style: theme.textTheme.titleSmall?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                      Text(
                        '${device.deviceCode} · ${device.deviceType} · ${device.connectivityStatus}',
                        style: theme.textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                if (!isSensor)
                  Switch(
                    value: device.isPoweredOn,
                    onChanged: busy ? null : onTogglePower,
                  ),
              ],
            ),
            if (device.currentState.isNotEmpty) ...<Widget>[
              const SizedBox(height: 10),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: device.currentState.entries
                    .map(
                      (e) => Chip(
                        visualDensity: VisualDensity.compact,
                        label: Text('${e.key}: ${e.value}'),
                      ),
                    )
                    .toList(growable: false),
              ),
            ],
            const SizedBox(height: 6),
            Row(
              children: <Widget>[
                if (!isSensor) ...<Widget>[
                  TextButton(
                    onPressed: busy ? null : () => onTogglePower(true),
                    child: const Text('Turn ON'),
                  ),
                  TextButton(
                    onPressed: busy ? null : () => onTogglePower(false),
                    child: const Text('Turn OFF'),
                  ),
                ],
                const Spacer(),
                TextButton.icon(
                  onPressed: busy ? null : onSyncState,
                  icon: const Icon(Icons.sync, size: 16),
                  label: const Text('Sync'),
                ),
              ],
            ),
            if (busy) const LinearProgressIndicator(minHeight: 2),
          ],
        ),
      ),
    );
  }
}
