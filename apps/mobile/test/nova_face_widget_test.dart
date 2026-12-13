import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nova_mobile/shared/widgets/nova_face_widget.dart';

void main() {
  group('NovaFaceWidget', () {
    test('defines all 9 canonical NOVA emotions', () {
      expect(NovaEmotion.values, hasLength(9));
      expect(
        NovaEmotion.values.map((e) => e.code).toList(),
        <String>[
          'IDLE',
          'LISTENING',
          'THINKING',
          'SPEAKING',
          'HAPPY',
          'SAD',
          'SURPRISED',
          'SLEEPING',
          'ERROR',
        ],
      );
    });

    test('maps backend strings case-insensitively with IDLE fallback', () {
      expect(NovaEmotion.fromBackendString('happy'), NovaEmotion.happy);
      expect(NovaEmotion.fromBackendString(' LISTENING '), NovaEmotion.listening);
      expect(NovaEmotion.fromBackendString('UNKNOWN_STATE'), NovaEmotion.idle);
      expect(NovaEmotion.fromBackendString(null), NovaEmotion.idle);
    });

    for (final emotion in NovaEmotion.values) {
      testWidgets('renders ${emotion.code} cleanly with privacy badges',
          (WidgetTester tester) async {
        await tester.pumpWidget(
          MaterialApp(
            home: Scaffold(
              body: Center(
                child: NovaFaceWidget(
                  emotion: emotion,
                  size: 160,
                  micActive: true,
                  cameraActive: true,
                  showLabel: true,
                ),
              ),
            ),
          ),
        );

        expect(
          find.byKey(ValueKey<String>('nova-face-paint-${emotion.code}')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey<String>('privacy-badge-mic')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey<String>('privacy-badge-cam')),
          findsOneWidget,
        );
        expect(find.text(emotion.label), findsOneWidget);
        expect(tester.takeException(), isNull);
      });
    }

    testWidgets('hides privacy badges when mic and camera are inactive',
        (WidgetTester tester) async {
      await tester.pumpWidget(
        const MaterialApp(
          home: Scaffold(
            body: Center(
              child: NovaFaceWidget(
                emotion: NovaEmotion.idle,
                micActive: false,
                cameraActive: false,
              ),
            ),
          ),
        ),
      );

      expect(
        find.byKey(const ValueKey<String>('privacy-badge-mic')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey<String>('privacy-badge-cam')),
        findsNothing,
      );
    });
  });
}
