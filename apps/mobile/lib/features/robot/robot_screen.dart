import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:flutter_blue_plus/flutter_blue_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/api/nova_api_client.dart';
import '../../core/api/nova_models.dart';
import '../../core/realtime/ws_client_provider.dart';
import '../../core/theme/nova_theme.dart';
import '../../shared/widgets/nova_face_widget.dart';
import '../../shared/widgets/qr_scanner_sheet.dart';

final robotsListProvider = FutureProvider.autoDispose<List<RobotDto>>((ref) {
  return ref.watch(novaApiClientProvider).listRobots();
});

class RobotScreen extends ConsumerStatefulWidget {
  const RobotScreen({super.key});

  @override
  ConsumerState<RobotScreen> createState() => _RobotScreenState();
}

class _RobotScreenState extends ConsumerState<RobotScreen> {
  PairingTokenResponse? _pairingToken;
  bool _generatingCode = false;
  String? _bleStatusNote;

  Future<void> _generatePairingCode() async {
    setState(() => _generatingCode = true);
    try {
      final token =
          await ref.read(novaApiClientProvider).createPairingToken();
      if (mounted) {
        setState(() => _pairingToken = token);
      }
    } on ProblemDetailsException catch (err) {
      _showSnack(err.userMessage, isError: true);
    } finally {
      if (mounted) {
        setState(() => _generatingCode = false);
      }
    }
  }

  Future<void> _openProvisionDialog({String? scannedHardwareUid}) async {
    final uidCtrl = TextEditingController(text: scannedHardwareUid ?? '');
    final codeCtrl =
        TextEditingController(text: _pairingToken?.pairingCode ?? '');
    final fwCtrl = TextEditingController(text: '0.4.0-esp32s3');
    final nameCtrl = TextEditingController(text: 'NOVA Desk Robot');

    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) {
        return AlertDialog(
          title: const Text('Pair NOVA Robot'),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: <Widget>[
                TextField(
                  controller: uidCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Hardware UID (e.g. nova-esp32s3-xxxx)',
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: codeCtrl,
                  decoration: const InputDecoration(
                    labelText: 'One-Time Pairing Code',
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: nameCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Robot Display Name',
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: fwCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Firmware Version',
                  ),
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
              child: const Text('Provision'),
            ),
          ],
        );
      },
    );

    if (confirmed != true) return;

    try {
      final result = await ref.read(novaApiClientProvider).provisionRobot(
            hardwareUid: uidCtrl.text,
            pairingCode: codeCtrl.text,
            firmwareVersion: fwCtrl.text,
            name: nameCtrl.text,
          );
      ref.invalidate(robotsListProvider);
      _showSnack(
        'Provisioned robot ${result.robotId} (MQTT ${result.mqttBrokerHost}:${result.mqttTlsPort}).',
      );
    } on ProblemDetailsException catch (err) {
      _showSnack(err.userMessage, isError: true);
    }
  }

  Future<void> _scanQrAndProvision() async {
    final scanned = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      builder: (_) => const QrScannerSheet(),
    );
    if (scanned != null && mounted) {
      await _openProvisionDialog(scannedHardwareUid: scanned);
    }
  }

  Future<void> _checkBleReadiness() async {
    try {
      final supported = await FlutterBluePlus.isSupported;
      if (!supported) {
        setState(() {
          _bleStatusNote =
              'BLE hardware not available on this device/emulator. Use Serial/Wi-Fi pairing code flow.';
        });
        return;
      }
      final adapterState = await FlutterBluePlus.adapterState.first;
      setState(() {
        _bleStatusNote =
            'BLE adapter state: ${adapterState.name.toUpperCase()}. Mobile BLE GATT provisioning client is wired and awaiting ESP32-S3 BLE GATT firmware service (Phase 7).';
      });
    } catch (err) {
      setState(() {
        _bleStatusNote =
            'BLE check unavailable in this runtime (${err.runtimeType}). Manual & QR pairing remain fully active.';
      });
    }
  }

  Future<void> _showDiagnosticsSheet(RobotDto robot) async {
    final api = ref.read(novaApiClientProvider);
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (context) {
        return SafeArea(
          child: SizedBox(
            height: 440,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: <Widget>[
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
                  child: Text(
                    'Diagnostics · ${robot.name}',
                    style: Theme.of(context).textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Text(
                    'Hardware UID: ${robot.hardwareUid}\nFirmware: ${robot.firmwareVersion ?? 'unknown'} · Status: ${robot.status}',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ),
                const Divider(height: 20),
                Expanded(
                  child: FutureBuilder<List<DeviceEventDto>>(
                    future: api.listRobotEvents(robot.id),
                    builder: (context, snapshot) {
                      if (snapshot.connectionState == ConnectionState.waiting) {
                        return const Center(child: CircularProgressIndicator());
                      }
                      if (snapshot.hasError) {
                        return Center(
                          child: Padding(
                            padding: const EdgeInsets.all(16),
                            child: Text(snapshot.error.toString()),
                          ),
                        );
                      }
                      final events = snapshot.data ?? const <DeviceEventDto>[];
                      if (events.isEmpty) {
                        return const Center(
                          child: Text('No robot telemetry/events recorded yet.'),
                        );
                      }
                      return ListView.separated(
                        padding: const EdgeInsets.all(16),
                        itemCount: events.length,
                        separatorBuilder: (_, __) => const Divider(height: 12),
                        itemBuilder: (context, index) {
                          final evt = events[index];
                          return ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            leading: const Icon(Icons.bolt, size: 18),
                            title: Text(evt.eventType),
                            subtitle: Text(
                              '${DateFormat.Hm().add_s().format(evt.createdAt.toLocal())} · ${evt.payload}',
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                            ),
                          );
                        },
                      );
                    },
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }

  Future<void> _confirmUnpair(RobotDto robot) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Unpair Robot?'),
        content: Text(
          'Unpairing "${robot.name}" (${robot.hardwareUid}) revokes its X-Device-Token and detaches it from your workspace.\n\n'
          'Note: Remote unpair endpoint (`DELETE /api/v1/robots/{id}`) is scheduled in Phase 7 backend expansion; for physical ESP32-S3 devices you can also reset credentials via serial CLI.',
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: NovaColors.danger,
            ),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Confirm Unpair Request'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      _showSnack(
        'Unpair request noted for ${robot.name}. Awaiting Phase 7 DELETE /api/v1/robots/{id} backend route.',
      );
    }
  }

  void _showSnack(String message, {bool isError = false}) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        backgroundColor: isError ? NovaColors.danger : null,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final robotsAsync = ref.watch(robotsListProvider);

    ref.listen<AsyncValue<TenantRealtimeEvent>>(
      realtimeEventsStreamProvider,
      (_, next) {
        final evt = next.valueOrNull;
        if (evt != null &&
            (evt.eventType == 'ROBOT_EMOTION_CHANGED' ||
                evt.eventType == 'ROBOT_SETTINGS_UPDATED')) {
          ref.invalidate(robotsListProvider);
        }
      },
    );

    return Scaffold(
      appBar: AppBar(
        title: const Text('NOVA Robots'),
        actions: <Widget>[
          IconButton(
            tooltip: 'Scan QR to pair',
            icon: const Icon(Icons.qr_code_scanner),
            onPressed: _scanQrAndProvision,
          ),
          IconButton(
            tooltip: 'Refresh robots',
            icon: const Icon(Icons.refresh),
            onPressed: () => ref.invalidate(robotsListProvider),
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(robotsListProvider);
          await ref.read(robotsListProvider.future);
        },
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: <Widget>[
            _PairingCard(
              pairingToken: _pairingToken,
              generating: _generatingCode,
              onGenerateCode: _generatePairingCode,
              onManualProvision: _openProvisionDialog,
              onScanQr: _scanQrAndProvision,
            ),
            const SizedBox(height: 16),
            robotsAsync.when(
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
                      const SizedBox(height: 12),
                      OutlinedButton(
                        onPressed: () => ref.invalidate(robotsListProvider),
                        child: const Text('Retry'),
                      ),
                    ],
                  ),
                ),
              ),
              data: (robots) {
                if (robots.isEmpty) {
                  return const Card(
                    child: Padding(
                      padding: EdgeInsets.all(20),
                      child: Column(
                        children: <Widget>[
                          NovaFaceWidget(
                            emotion: NovaEmotion.sleeping,
                            size: 96,
                          ),
                          SizedBox(height: 12),
                          Text(
                            'No NOVA robots paired yet. Generate a one-time pairing code above and enter it on your ESP32-S3 robot or simulator.',
                            textAlign: TextAlign.center,
                          ),
                        ],
                      ),
                    ),
                  );
                }
                return Column(
                  children: robots
                      .map(
                        (robot) => Padding(
                          padding: const EdgeInsets.only(bottom: 12),
                          child: _RobotControlCard(
                            robot: robot,
                            onSettingsSaved: () =>
                                ref.invalidate(robotsListProvider),
                            onDiagnostics: () => _showDiagnosticsSheet(robot),
                            onUnpair: () => _confirmUnpair(robot),
                            onError: (msg) => _showSnack(msg, isError: true),
                          ),
                        ),
                      )
                      .toList(growable: false),
                );
              },
            ),
            const SizedBox(height: 12),
            _WifiAndBleGuideCard(
              bleStatusNote: _bleStatusNote,
              onCheckBle: _checkBleReadiness,
            ),
          ],
        ),
      ),
    );
  }
}

class _PairingCard extends StatelessWidget {
  const _PairingCard({
    required this.pairingToken,
    required this.generating,
    required this.onGenerateCode,
    required this.onManualProvision,
    required this.onScanQr,
  });

  final PairingTokenResponse? pairingToken;
  final bool generating;
  final VoidCallback onGenerateCode;
  final VoidCallback onManualProvision;
  final VoidCallback onScanQr;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Pair New Robot',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 6),
            Text(
              'Create a short-lived one-time pairing code (`POST /api/v1/robots/pairing-tokens`) or scan the robot QR label.',
              style: theme.textTheme.bodySmall,
            ),
            if (pairingToken != null) ...<Widget>[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: theme.colorScheme.primary.withAlpha(24),
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: theme.colorScheme.primary),
                ),
                child: Row(
                  children: <Widget>[
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: <Widget>[
                          Text(
                            pairingToken!.pairingCode,
                            style: theme.textTheme.titleLarge?.copyWith(
                              fontWeight: FontWeight.w800,
                              letterSpacing: 2.0,
                            ),
                          ),
                          Text(
                            'Expires at ${DateFormat.Hm().format(pairingToken!.expiresAt.toLocal())}',
                            style: theme.textTheme.labelSmall,
                          ),
                        ],
                      ),
                    ),
                    IconButton(
                      tooltip: 'Copy pairing code',
                      icon: const Icon(Icons.copy),
                      onPressed: () {
                        Clipboard.setData(
                          ClipboardData(text: pairingToken!.pairingCode),
                        );
                        ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(
                            content: Text('Pairing code copied to clipboard.'),
                          ),
                        );
                      },
                    ),
                  ],
                ),
              ),
            ],
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: <Widget>[
                FilledButton.tonalIcon(
                  onPressed: generating ? null : onGenerateCode,
                  icon: const Icon(Icons.vpn_key_outlined, size: 18),
                  label: Text(generating ? 'Generating...' : 'Generate Code'),
                ),
                OutlinedButton.icon(
                  onPressed: onScanQr,
                  icon: const Icon(Icons.qr_code_scanner, size: 18),
                  label: const Text('Scan QR'),
                ),
                OutlinedButton.icon(
                  onPressed: onManualProvision,
                  icon: const Icon(Icons.edit_outlined, size: 18),
                  label: const Text('Manual Provision'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _RobotControlCard extends ConsumerStatefulWidget {
  const _RobotControlCard({
    required this.robot,
    required this.onSettingsSaved,
    required this.onDiagnostics,
    required this.onUnpair,
    required this.onError,
  });

  final RobotDto robot;
  final VoidCallback onSettingsSaved;
  final VoidCallback onDiagnostics;
  final VoidCallback onUnpair;
  final ValueChanged<String> onError;

  @override
  ConsumerState<_RobotControlCard> createState() => _RobotControlCardState();
}

class _RobotControlCardState extends ConsumerState<_RobotControlCard> {
  late double _volume;
  late double _brightness;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _volume = widget.robot.volume.toDouble();
    _brightness = widget.robot.brightness.toDouble();
  }

  @override
  void didUpdateWidget(covariant _RobotControlCard oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.robot.volume != widget.robot.volume) {
      _volume = widget.robot.volume.toDouble();
    }
    if (oldWidget.robot.brightness != widget.robot.brightness) {
      _brightness = widget.robot.brightness.toDouble();
    }
  }

  Future<void> _saveSettings() async {
    setState(() => _saving = true);
    try {
      await ref.read(novaApiClientProvider).updateRobotSettings(
            widget.robot.id,
            volume: _volume.round(),
            brightness: _brightness.round(),
          );
      widget.onSettingsSaved();
    } on ProblemDetailsException catch (err) {
      widget.onError(err.userMessage);
    } finally {
      if (mounted) {
        setState(() => _saving = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final robot = widget.robot;
    final emotion = NovaEmotion.fromBackendString(robot.emotionState);

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                NovaFaceWidget(
                  emotion: emotion,
                  size: 72,
                  micActive: emotion == NovaEmotion.listening,
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      Text(
                        robot.name,
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                      Text(
                        '${robot.hardwareUid} · ${robot.firmwareVersion ?? 'fw-unknown'}',
                        style: theme.textTheme.bodySmall,
                      ),
                      const SizedBox(height: 6),
                      Wrap(
                        spacing: 6,
                        children: <Widget>[
                          Chip(
                            visualDensity: VisualDensity.compact,
                            label: Text(robot.status),
                            avatar: Icon(
                              Icons.circle,
                              size: 10,
                              color: robot.isOnline
                                  ? NovaColors.success
                                  : NovaColors.danger,
                            ),
                          ),
                          Chip(
                            visualDensity: VisualDensity.compact,
                            label: Text(emotion.code),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: 14),
            Row(
              children: <Widget>[
                const Icon(Icons.volume_up_outlined, size: 18),
                const SizedBox(width: 8),
                Text('Volume (${_volume.round()}%)'),
                Expanded(
                  child: Slider(
                    value: _volume,
                    min: 0,
                    max: 100,
                    divisions: 20,
                    onChanged: (v) => setState(() => _volume = v),
                    onChangeEnd: (_) => _saveSettings(),
                  ),
                ),
              ],
            ),
            Row(
              children: <Widget>[
                const Icon(Icons.brightness_6_outlined, size: 18),
                const SizedBox(width: 8),
                Text('Brightness (${_brightness.round()}%)'),
                Expanded(
                  child: Slider(
                    value: _brightness,
                    min: 0,
                    max: 100,
                    divisions: 20,
                    onChanged: (v) => setState(() => _brightness = v),
                    onChangeEnd: (_) => _saveSettings(),
                  ),
                ),
              ],
            ),
            if (_saving)
              const Padding(
                padding: EdgeInsets.only(bottom: 8),
                child: LinearProgressIndicator(minHeight: 2),
              ),
            const Divider(height: 20),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: <Widget>[
                OutlinedButton.icon(
                  onPressed: widget.onDiagnostics,
                  icon: const Icon(Icons.monitor_heart_outlined, size: 18),
                  label: const Text('Diagnostics & Events'),
                ),
                TextButton.icon(
                  onPressed: widget.onUnpair,
                  style: TextButton.styleFrom(
                    foregroundColor: NovaColors.danger,
                  ),
                  icon: const Icon(Icons.link_off, size: 18),
                  label: const Text('Unpair'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _WifiAndBleGuideCard extends StatelessWidget {
  const _WifiAndBleGuideCard({
    required this.bleStatusNote,
    required this.onCheckBle,
  });

  final String? bleStatusNote;
  final VoidCallback onCheckBle;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Wi-Fi Setup & BLE Provisioning Readiness',
              style: theme.textTheme.titleSmall?.copyWith(
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 8),
            const Text(
              '1. Ensure your phone and ESP32-S3 robot share the same 2.4 GHz LAN Wi-Fi.\n'
              '2. Generate a pairing code above and run `pair <code>` on the ESP32-S3 console or robot simulator.\n'
              '3. BLE GATT Wi-Fi provisioning (`flutter_blue_plus`) permissions are declared for Android 12+ (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`) and ready for Phase 7 BLE firmware support.',
            ),
            if (bleStatusNote != null) ...<Widget>[
              const SizedBox(height: 10),
              Text(
                bleStatusNote!,
                style: theme.textTheme.bodySmall?.copyWith(
                  color: theme.colorScheme.primary,
                ),
              ),
            ],
            const SizedBox(height: 10),
            OutlinedButton.icon(
              onPressed: onCheckBle,
              icon: const Icon(Icons.bluetooth_searching, size: 18),
              label: const Text('Check BLE Adapter Readiness'),
            ),
          ],
        ),
      ),
    );
  }
}
