import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/notifications/local_notification_service.dart';
import '../../shared/widgets/nova_face_widget.dart';

class _LocalReminder {
  const _LocalReminder({
    required this.title,
    required this.scheduledAt,
    required this.completed,
  });

  final String title;
  final DateTime scheduledAt;
  final bool completed;

  _LocalReminder copyWith({bool? completed}) => _LocalReminder(
        title: title,
        scheduledAt: scheduledAt,
        completed: completed ?? this.completed,
      );
}

/// Learning & Pomodoro Companion screen.
/// Runs local Pomodoro timer & local reminders immediately via
/// [LocalNotificationService] and is contract-aligned with
/// `/api/v1/learning/pomodoros` & `/api/v1/learning/reminders` (Phase 7/8).
class LearningScreen extends ConsumerStatefulWidget {
  const LearningScreen({super.key});

  @override
  ConsumerState<LearningScreen> createState() => _LearningScreenState();
}

class _LearningScreenState extends ConsumerState<LearningScreen> {
  int _workMinutes = 25;
  int _breakMinutes = 5;
  late int _remainingSeconds;
  bool _running = false;
  Timer? _timer;

  final List<_LocalReminder> _reminders = <_LocalReminder>[
    _LocalReminder(
      title: 'Review ESP32-S3 audio pipeline notes',
      scheduledAt: DateTime.now().add(const Duration(hours: 2)),
      completed: false,
    ),
  ];

  @override
  void initState() {
    super.initState();
    _remainingSeconds = _workMinutes * 60;
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  void _toggleTimer() {
    if (_running) {
      _timer?.cancel();
      setState(() => _running = false);
      return;
    }

    setState(() => _running = true);
    _timer = Timer.periodic(const Duration(seconds: 1), (timer) {
      if (_remainingSeconds <= 1) {
        timer.cancel();
        setState(() {
          _running = false;
          _remainingSeconds = _workMinutes * 60;
        });
        unawaited(
          ref.read(localNotificationServiceProvider).showPomodoroNotification(
                title: 'Pomodoro Session Completed',
                body:
                    'Great focus! Take a $_breakMinutes-minute break with NOVA.',
              ),
        );
      } else {
        setState(() => _remainingSeconds -= 1);
      }
    });
  }

  void _resetTimer() {
    _timer?.cancel();
    setState(() {
      _running = false;
      _remainingSeconds = _workMinutes * 60;
    });
  }

  Future<void> _addReminderDialog() async {
    final titleCtrl = TextEditingController();
    var delayMinutes = 30;

    final added = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialogState) => AlertDialog(
          title: const Text('New Study Reminder'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              TextField(
                controller: titleCtrl,
                decoration: const InputDecoration(
                  labelText: 'Reminder title',
                ),
              ),
              const SizedBox(height: 12),
              DropdownButtonFormField<int>(
                initialValue: delayMinutes,
                decoration: const InputDecoration(labelText: 'Remind in'),
                items: const <DropdownMenuItem<int>>[
                  DropdownMenuItem(value: 15, child: Text('15 minutes')),
                  DropdownMenuItem(value: 30, child: Text('30 minutes')),
                  DropdownMenuItem(value: 60, child: Text('1 hour')),
                  DropdownMenuItem(value: 180, child: Text('3 hours')),
                ],
                onChanged: (v) {
                  if (v != null) setDialogState(() => delayMinutes = v);
                },
              ),
            ],
          ),
          actions: <Widget>[
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: const Text('Save'),
            ),
          ],
        ),
      ),
    );

    if (added == true && titleCtrl.text.trim().isNotEmpty) {
      final scheduled = DateTime.now().add(Duration(minutes: delayMinutes));
      setState(() {
        _reminders.insert(
          0,
          _LocalReminder(
            title: titleCtrl.text.trim(),
            scheduledAt: scheduled,
            completed: false,
          ),
        );
      });
      unawaited(
        ref.read(localNotificationServiceProvider).showReminderNotification(
              title: 'Reminder Saved',
              body:
                  '${titleCtrl.text.trim()} · ${DateFormat.Hm().format(scheduled)}',
            ),
      );
    }
  }

  String _formatClock(int totalSeconds) {
    final minutes = (totalSeconds ~/ 60).toString().padLeft(2, '0');
    final seconds = (totalSeconds % 60).toString().padLeft(2, '0');
    return '$minutes:$seconds';
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Focus & Learning'),
        actions: <Widget>[
          IconButton(
            tooltip: 'Add reminder',
            icon: const Icon(Icons.add_alarm),
            onPressed: _addReminderDialog,
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: <Widget>[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                children: <Widget>[
                  NovaFaceWidget(
                    emotion:
                        _running ? NovaEmotion.happy : NovaEmotion.thinking,
                    size: 92,
                  ),
                  const SizedBox(height: 16),
                  Text(
                    _formatClock(_remainingSeconds),
                    style: theme.textTheme.displayMedium?.copyWith(
                      fontWeight: FontWeight.w800,
                      letterSpacing: 2,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    'Focus $_workMinutes min · Break $_breakMinutes min',
                    style: theme.textTheme.bodySmall,
                  ),
                  const SizedBox(height: 14),
                  Wrap(
                    spacing: 8,
                    children: <Widget>[
                      ChoiceChip(
                        label: const Text('25 / 5'),
                        selected: _workMinutes == 25,
                        onSelected: _running
                            ? null
                            : (_) => setState(() {
                                  _workMinutes = 25;
                                  _breakMinutes = 5;
                                  _remainingSeconds = 25 * 60;
                                }),
                      ),
                      ChoiceChip(
                        label: const Text('50 / 10'),
                        selected: _workMinutes == 50,
                        onSelected: _running
                            ? null
                            : (_) => setState(() {
                                  _workMinutes = 50;
                                  _breakMinutes = 10;
                                  _remainingSeconds = 50 * 60;
                                }),
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),
                  Row(
                    children: <Widget>[
                      Expanded(
                        child: FilledButton.icon(
                          onPressed: _toggleTimer,
                          icon: Icon(
                            _running ? Icons.pause : Icons.play_arrow,
                          ),
                          label: Text(_running ? 'Pause' : 'Start Focus'),
                        ),
                      ),
                      const SizedBox(width: 10),
                      OutlinedButton.icon(
                        onPressed: _resetTimer,
                        icon: const Icon(Icons.replay),
                        label: const Text('Reset'),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: <Widget>[
              Text(
                'Reminders',
                style: theme.textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              const Spacer(),
              TextButton.icon(
                onPressed: _addReminderDialog,
                icon: const Icon(Icons.add, size: 18),
                label: const Text('Add'),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Card(
            child: ListView.separated(
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              itemCount: _reminders.length,
              separatorBuilder: (_, __) => const Divider(height: 1),
              itemBuilder: (context, index) {
                final item = _reminders[index];
                return CheckboxListTile(
                  value: item.completed,
                  onChanged: (checked) {
                    setState(() {
                      _reminders[index] =
                          item.copyWith(completed: checked ?? false);
                    });
                  },
                  title: Text(
                    item.title,
                    style: item.completed
                        ? const TextStyle(
                            decoration: TextDecoration.lineThrough,
                          )
                        : null,
                  ),
                  subtitle: Text(
                    DateFormat.yMMMd().add_Hm().format(item.scheduledAt),
                  ),
                );
              },
            ),
          ),
          const SizedBox(height: 16),
          const Card(
            child: Padding(
              padding: EdgeInsets.all(14),
              child: Text(
                'Phase 7/8 Sync Readiness: Local Pomodoro timers and reminders use zero-cost local notifications today and match the planned `/api/v1/learning/pomodoros` & `/api/v1/learning/reminders` OpenAPI schemas.',
              ),
            ),
          ),
        ],
      ),
    );
  }
}
