import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:just_audio/just_audio.dart';
import 'package:path_provider/path_provider.dart';
import 'package:record/record.dart';

import '../../core/api/nova_api_client.dart';
import '../../core/api/nova_models.dart';
import '../../core/theme/nova_theme.dart';
import '../../shared/widgets/nova_face_widget.dart';

class ChatScreen extends ConsumerStatefulWidget {
  const ChatScreen({super.key});

  @override
  ConsumerState<ChatScreen> createState() => _ChatScreenState();
}

class _ChatScreenState extends ConsumerState<ChatScreen> {
  final TextEditingController _inputController = TextEditingController();
  final ScrollController _scrollController = ScrollController();
  final AudioRecorder _audioRecorder = AudioRecorder();
  final AudioPlayer _audioPlayer = AudioPlayer();

  List<ConversationDto> _conversations = const <ConversationDto>[];
  String? _activeConversationId;
  List<ConversationMessageDto> _messages = const <ConversationMessageDto>[];

  bool _loadingList = true;
  bool _sending = false;
  bool _recording = false;
  bool _playingAudio = false;
  String? _errorBanner;
  String? _activeRecordingPath;

  @override
  void initState() {
    super.initState();
    unawaited(_bootstrap());
  }

  @override
  void dispose() {
    _inputController.dispose();
    _scrollController.dispose();
    unawaited(_audioRecorder.dispose());
    unawaited(_audioPlayer.dispose());
    super.dispose();
  }

  Future<void> _bootstrap() async {
    setState(() {
      _loadingList = true;
      _errorBanner = null;
    });
    try {
      final api = ref.read(novaApiClientProvider);
      var conversations = await api.listConversations();
      if (conversations.isEmpty) {
        final created = await api.createConversation(title: 'NOVA Mobile Chat');
        conversations = <ConversationDto>[created];
      }
      final selectedId = _activeConversationId ?? conversations.first.id;
      final messages = await api.listMessages(selectedId);
      if (!mounted) return;
      setState(() {
        _conversations = conversations;
        _activeConversationId = selectedId;
        _messages = messages;
      });
      _scrollToBottom();
    } on ProblemDetailsException catch (err) {
      if (mounted) setState(() => _errorBanner = err.userMessage);
    } finally {
      if (mounted) setState(() => _loadingList = false);
    }
  }

  Future<void> _selectConversation(String conversationId) async {
    setState(() {
      _activeConversationId = conversationId;
      _errorBanner = null;
    });
    try {
      final messages =
          await ref.read(novaApiClientProvider).listMessages(conversationId);
      if (mounted) {
        setState(() => _messages = messages);
        _scrollToBottom();
      }
    } on ProblemDetailsException catch (err) {
      if (mounted) setState(() => _errorBanner = err.userMessage);
    }
  }

  Future<void> _createNewConversation() async {
    try {
      final created = await ref
          .read(novaApiClientProvider)
          .createConversation(title: 'Session ${_conversations.length + 1}');
      if (!mounted) return;
      setState(() {
        _conversations = <ConversationDto>[created, ..._conversations];
        _activeConversationId = created.id;
        _messages = const <ConversationMessageDto>[];
        _errorBanner = null;
      });
    } on ProblemDetailsException catch (err) {
      if (mounted) setState(() => _errorBanner = err.userMessage);
    }
  }

  Future<void> _sendTextTurn() async {
    final text = _inputController.text.trim();
    final convId = _activeConversationId;
    if (text.isEmpty || convId == null || _sending) return;

    _inputController.clear();
    final optimisticUser = ConversationMessageDto(
      id: 'local-${DateTime.now().microsecondsSinceEpoch}',
      role: 'user',
      content: text,
      createdAt: DateTime.now().toUtc(),
    );
    setState(() {
      _sending = true;
      _errorBanner = null;
      _messages = <ConversationMessageDto>[..._messages, optimisticUser];
    });
    _scrollToBottom();

    try {
      final turn = await ref
          .read(novaApiClientProvider)
          .sendMessage(convId, content: text);
      if (!mounted) return;
      setState(() {
        _messages = <ConversationMessageDto>[
          ..._messages,
          ConversationMessageDto(
            id: turn.messageId,
            role: 'assistant',
            content: turn.assistantReply,
            createdAt: turn.createdAt,
            executedTools: turn.executedTools,
            provider: turn.provider,
            simulated: turn.simulated,
          ),
        ];
      });
      _scrollToBottom();
    } on ProblemDetailsException catch (err) {
      if (mounted) setState(() => _errorBanner = err.userMessage);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _togglePushToTalk() async {
    if (_recording) {
      await _stopAndSendVoiceTurn();
    } else {
      await _startRecording();
    }
  }

  Future<void> _startRecording() async {
    if (_sending || _activeConversationId == null) return;
    try {
      final hasPermission = await _audioRecorder.hasPermission();
      if (!hasPermission) {
        setState(() {
          _errorBanner =
              'Microphone permission denied. Grant RECORD_AUDIO to use Phase A Push-to-Talk.';
        });
        return;
      }

      final tempDir = await getTemporaryDirectory();
      final wavPath =
          '${tempDir.path}${Platform.pathSeparator}nova_ptt_${DateTime.now().millisecondsSinceEpoch}.wav';
      await _audioRecorder.start(
        const RecordConfig(
          encoder: AudioEncoder.wav,
          sampleRate: 16000,
          numChannels: 1,
        ),
        path: wavPath,
      );
      setState(() {
        _recording = true;
        _activeRecordingPath = wavPath;
        _errorBanner = null;
      });
    } catch (err) {
      setState(() {
        _errorBanner = 'Unable to start WAV recorder: $err';
        _recording = false;
      });
    }
  }

  Future<void> _stopAndSendVoiceTurn() async {
    final convId = _activeConversationId;
    setState(() => _recording = false);
    if (convId == null) return;

    try {
      final path = await _audioRecorder.stop() ?? _activeRecordingPath;
      if (path == null) return;
      final file = File(path);
      if (!await file.exists()) {
        setState(() => _errorBanner = 'Recorded audio file was empty.');
        return;
      }

      final bytes = await file.readAsBytes();
      final base64Audio = base64Encode(bytes);

      setState(() {
        _sending = true;
        _errorBanner = null;
      });

      final voiceReply = await ref.read(novaApiClientProvider).sendVoiceTurn(
            convId,
            audioBase64: base64Audio,
            format: 'WAV',
            sampleRateHz: 16000,
            channels: 1,
            languageHint: 'vi',
          );

      if (!mounted) return;
      setState(() {
        _messages = <ConversationMessageDto>[
          ..._messages,
          ConversationMessageDto(
            id: 'voice-user-${voiceReply.messageId}',
            role: 'user',
            content: '🎙️ ${voiceReply.transcript}',
            createdAt: voiceReply.createdAt,
          ),
          ConversationMessageDto(
            id: voiceReply.messageId,
            role: 'assistant',
            content: voiceReply.assistantReply,
            createdAt: voiceReply.createdAt,
            executedTools: voiceReply.executedTools,
            audioBase64: voiceReply.audioBase64,
            provider: voiceReply.provider,
            simulated: voiceReply.simulated,
          ),
        ];
      });
      _scrollToBottom();

      if (voiceReply.audioBase64.isNotEmpty) {
        await _playAudioBase64(voiceReply.audioBase64);
      }
    } on ProblemDetailsException catch (err) {
      if (mounted) setState(() => _errorBanner = err.userMessage);
    } catch (err) {
      if (mounted) setState(() => _errorBanner = 'Voice turn failed: $err');
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _playAudioBase64(String audioBase64) async {
    try {
      final bytes = base64Decode(audioBase64);
      final tempDir = await getTemporaryDirectory();
      final outPath =
          '${tempDir.path}${Platform.pathSeparator}nova_tts_${DateTime.now().millisecondsSinceEpoch}.wav';
      await File(outPath).writeAsBytes(bytes, flush: true);

      setState(() => _playingAudio = true);
      await _audioPlayer.setFilePath(outPath);
      await _audioPlayer.play();
    } catch (err) {
      if (mounted) {
        setState(() => _errorBanner = 'Audio playback failed: $err');
      }
    } finally {
      if (mounted) setState(() => _playingAudio = false);
    }
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) {
        unawaited(
          _scrollController.animateTo(
            _scrollController.position.maxScrollExtent,
            duration: const Duration(milliseconds: 220),
            curve: Curves.easeOut,
          ),
        );
      }
    });
  }

  NovaEmotion get _faceEmotion {
    if (_errorBanner != null) return NovaEmotion.error;
    if (_recording) return NovaEmotion.listening;
    if (_sending) return NovaEmotion.thinking;
    if (_playingAudio) return NovaEmotion.speaking;
    return NovaEmotion.idle;
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);

    return Scaffold(
      appBar: AppBar(
        title: const Text('NOVA AI Chat'),
        actions: <Widget>[
          if (_conversations.isNotEmpty)
            PopupMenuButton<String>(
              tooltip: 'Switch conversation',
              icon: const Icon(Icons.history),
              onSelected: _selectConversation,
              itemBuilder: (context) => _conversations
                  .map(
                    (c) => PopupMenuItem<String>(
                      value: c.id,
                      child: Text(
                        c.title,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  )
                  .toList(growable: false),
            ),
          IconButton(
            tooltip: 'New conversation',
            icon: const Icon(Icons.add_comment_outlined),
            onPressed: _createNewConversation,
          ),
        ],
      ),
      body: Column(
        children: <Widget>[
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
            child: Card(
              child: Padding(
                padding: const EdgeInsets.all(12),
                child: Row(
                  children: <Widget>[
                    NovaFaceWidget(
                      emotion: _faceEmotion,
                      size: 56,
                      micActive: _recording,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: <Widget>[
                          Text(
                            _recording
                                ? 'Listening (WAV 16kHz Mono PTT)...'
                                : _sending
                                    ? 'NOVA is thinking & verifying tools...'
                                    : _playingAudio
                                        ? 'Speaking TTS reply...'
                                        : 'Phase A Text & Push-to-Talk Voice',
                            style: theme.textTheme.titleSmall?.copyWith(
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                          Text(
                            'Every tool call is validated & audited by Java Spring Boot.',
                            style: theme.textTheme.labelSmall,
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
          if (_errorBanner != null)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
              child: MaterialBanner(
                content: Text(_errorBanner!),
                leading: const Icon(Icons.wifi_off, color: NovaColors.danger),
                actions: <Widget>[
                  TextButton(
                    onPressed: _bootstrap,
                    child: const Text('Retry'),
                  ),
                  TextButton(
                    onPressed: () => setState(() => _errorBanner = null),
                    child: const Text('Dismiss'),
                  ),
                ],
              ),
            ),
          Expanded(
            child: _loadingList
                ? const Center(child: CircularProgressIndicator())
                : _messages.isEmpty
                    ? Center(
                        child: Padding(
                          padding: const EdgeInsets.all(24),
                          child: Text(
                            'Ask NOVA to turn on your desk lamp, start a study session, or tap the mic button for Push-to-Talk voice.',
                            textAlign: TextAlign.center,
                            style: theme.textTheme.bodyMedium,
                          ),
                        ),
                      )
                    : ListView.builder(
                        controller: _scrollController,
                        padding: const EdgeInsets.all(16),
                        itemCount: _messages.length,
                        itemBuilder: (context, index) {
                          final msg = _messages[index];
                          return _MessageBubble(
                            message: msg,
                            onReplayAudio: msg.audioBase64 != null &&
                                    msg.audioBase64!.isNotEmpty
                                ? () => _playAudioBase64(msg.audioBase64!)
                                : null,
                          );
                        },
                      ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
              child: Row(
                children: <Widget>[
                  IconButton.filledTonal(
                    tooltip: _recording
                        ? 'Stop & Send Voice Turn'
                        : 'Start Push-to-Talk Recording',
                    style: IconButton.styleFrom(
                      backgroundColor: _recording ? NovaColors.danger : null,
                      foregroundColor: _recording ? Colors.white : null,
                    ),
                    icon: Icon(_recording ? Icons.stop : Icons.mic),
                    onPressed: _sending ? null : _togglePushToTalk,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: TextField(
                      controller: _inputController,
                      minLines: 1,
                      maxLines: 3,
                      textInputAction: TextInputAction.send,
                      onSubmitted: (_) => _sendTextTurn(),
                      decoration: const InputDecoration(
                        hintText: 'Message NOVA...',
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  IconButton.filled(
                    tooltip: 'Send message',
                    icon: _sending
                        ? const SizedBox(
                            width: 18,
                            height: 18,
                            child: CircularProgressIndicator(
                              strokeWidth: 2,
                              color: Colors.white,
                            ),
                          )
                        : const Icon(Icons.send),
                    onPressed: _sending ? null : _sendTextTurn,
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _MessageBubble extends StatelessWidget {
  const _MessageBubble({
    required this.message,
    this.onReplayAudio,
  });

  final ConversationMessageDto message;
  final VoidCallback? onReplayAudio;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final isUser = message.isUser;

    return Align(
      alignment: isUser ? Alignment.centerRight : Alignment.centerLeft,
      child: Container(
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.all(12),
        constraints: const BoxConstraints(maxWidth: 320),
        decoration: BoxDecoration(
          color: isUser
              ? theme.colorScheme.primary
              : theme.colorScheme.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(14),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              message.content,
              style: TextStyle(
                color: isUser
                    ? theme.colorScheme.onPrimary
                    : theme.colorScheme.onSurface,
              ),
            ),
            if (message.executedTools.isNotEmpty) ...<Widget>[
              const SizedBox(height: 10),
              ...message.executedTools.map(
                (tool) => _ToolOutcomeCard(tool: tool),
              ),
            ],
            if (onReplayAudio != null) ...<Widget>[
              const SizedBox(height: 6),
              TextButton.icon(
                style: TextButton.styleFrom(
                  padding: EdgeInsets.zero,
                  visualDensity: VisualDensity.compact,
                ),
                onPressed: onReplayAudio,
                icon: const Icon(Icons.volume_up_outlined, size: 16),
                label: const Text('Replay TTS'),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _ToolOutcomeCard extends StatelessWidget {
  const _ToolOutcomeCard({required this.tool});

  final ExecutedToolOutcome tool;

  @override
  Widget build(BuildContext context) {
    final isSuccess = tool.outcome.toUpperCase() == 'SUCCESS';
    final badgeColor = isSuccess ? NovaColors.success : NovaColors.warning;

    return Container(
      margin: const EdgeInsets.only(top: 6),
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: badgeColor.withAlpha(24),
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: badgeColor.withAlpha(140)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Icon(
            isSuccess ? Icons.check_circle_outline : Icons.shield_outlined,
            size: 16,
            color: badgeColor,
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text(
                  '${tool.toolName} · ${tool.outcome}',
                  style: Theme.of(context).textTheme.labelMedium?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                ),
                if (tool.detail != null && tool.detail!.isNotEmpty)
                  Text(
                    tool.detail!,
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
