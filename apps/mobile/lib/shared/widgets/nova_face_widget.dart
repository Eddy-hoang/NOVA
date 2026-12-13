import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

/// All 9 canonical NOVA robot expressions matching `firmware/robot` & Web Console.
enum NovaEmotion {
  idle('IDLE', 'Idle', Color(0xFF11A8E3)),
  listening('LISTENING', 'Listening', Color(0xFF22D3EE)),
  thinking('THINKING', 'Thinking', Color(0xFF818CF8)),
  speaking('SPEAKING', 'Speaking', Color(0xFF34D399)),
  happy('HAPPY', 'Happy', Color(0xFF38BDF8)),
  sad('SAD', 'Sad', Color(0xFF60A5FA)),
  surprised('SURPRISED', 'Surprised', Color(0xFFFBBF24)),
  sleeping('SLEEPING', 'Sleeping', Color(0xFF64748B)),
  error('ERROR', 'Error', Color(0xFFE53955));

  const NovaEmotion(this.code, this.label, this.accentColor);

  final String code;
  final String label;
  final Color accentColor;

  static NovaEmotion fromBackendString(String? value) {
    final normalized = (value ?? '').trim().toUpperCase();
    for (final emotion in NovaEmotion.values) {
      if (emotion.code == normalized) {
        return emotion;
      }
    }
    return NovaEmotion.idle;
  }
}

/// Interactive NOVA companion face widget rendered via [CustomPainter] with
/// privacy hardware indicator badges (`MIC` and `CAM`).
class NovaFaceWidget extends StatelessWidget {
  const NovaFaceWidget({
    super.key,
    required this.emotion,
    this.size = 160,
    this.micActive = false,
    this.cameraActive = false,
    this.showLabel = false,
  });

  final NovaEmotion emotion;
  final double size;
  final bool micActive;
  final bool cameraActive;
  final bool showLabel;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'NOVA robot face expression ${emotion.label}',
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: <Widget>[
          SizedBox(
            width: size,
            height: size,
            child: Stack(
              children: <Widget>[
                Positioned.fill(
                  child: CustomPaint(
                    key: ValueKey<String>('nova-face-paint-${emotion.code}'),
                    painter: NovaFacePainter(emotion: emotion),
                  ),
                ),
                if (micActive || cameraActive)
                  Positioned(
                    top: size * 0.08,
                    right: size * 0.08,
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: <Widget>[
                        if (micActive)
                          const _PrivacyIndicatorBadge(
                            key: ValueKey<String>('privacy-badge-mic'),
                            icon: Icons.mic,
                            label: 'MIC',
                            color: Color(0xFF10B981),
                          ),
                        if (micActive && cameraActive) const SizedBox(width: 4),
                        if (cameraActive)
                          const _PrivacyIndicatorBadge(
                            key: ValueKey<String>('privacy-badge-cam'),
                            icon: Icons.videocam,
                            label: 'CAM',
                            color: Color(0xFFF59E0B),
                          ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
          if (showLabel) ...<Widget>[
            const SizedBox(height: 8),
            Text(
              emotion.label,
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: emotion.accentColor,
                    fontWeight: FontWeight.w600,
                    letterSpacing: 0.4,
                  ),
            ),
          ],
        ],
      ),
    );
  }
}

class _PrivacyIndicatorBadge extends StatelessWidget {
  const _PrivacyIndicatorBadge({
    super.key,
    required this.icon,
    required this.label,
    required this.color,
  });

  final IconData icon;
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 3),
      decoration: BoxDecoration(
        color: color.withAlpha(46),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color, width: 1),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: <Widget>[
          Icon(icon, size: 11, color: color),
          const SizedBox(width: 3),
          Text(
            label,
            style: TextStyle(
              color: color,
              fontSize: 9,
              fontWeight: FontWeight.w700,
              letterSpacing: 0.5,
            ),
          ),
        ],
      ),
    );
  }
}

class NovaFacePainter extends CustomPainter {
  const NovaFacePainter({required this.emotion});

  final NovaEmotion emotion;

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;
    final rect = Offset.zero & size;
    final radius = Radius.circular(w * 0.22);
    final accent = emotion.accentColor;

    // 1. Dark visor faceplate background
    final bgPaint = Paint()
      ..shader = const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: <Color>[Color(0xFF0A1221), Color(0xFF132036)],
      ).createShader(rect);
    canvas.drawRRect(RRect.fromRectAndRadius(rect, radius), bgPaint);

    // 2. Subtle outer bezel glow matching emotion accent
    final borderPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = math.max(2, w * 0.022)
      ..color = accent.withAlpha(184);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect.deflate(w * 0.02), radius),
      borderPaint,
    );

    final eyeY = h * 0.44;
    final leftEyeX = w * 0.34;
    final rightEyeX = w * 0.66;
    final eyePaint = Paint()
      ..color = accent
      ..style = PaintingStyle.fill;
    final strokePaint = Paint()
      ..color = accent
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeWidth = math.max(3, w * 0.042);

    // 3. Draw eyes + mouth per emotion
    switch (emotion) {
      case NovaEmotion.idle:
        _drawRoundedEye(canvas, Offset(leftEyeX, eyeY), w * 0.14, h * 0.17, eyePaint);
        _drawRoundedEye(canvas, Offset(rightEyeX, eyeY), w * 0.14, h * 0.17, eyePaint);
        _drawSmileArc(canvas, Offset(w * 0.5, h * 0.68), w * 0.18, h * 0.06, strokePaint);

      case NovaEmotion.listening:
        _drawRoundedEye(canvas, Offset(leftEyeX, eyeY), w * 0.15, h * 0.20, eyePaint);
        _drawRoundedEye(canvas, Offset(rightEyeX, eyeY), w * 0.15, h * 0.20, eyePaint);
        // Acoustic ring below eyes
        final ringPaint = Paint()
          ..color = accent.withAlpha(140)
          ..style = PaintingStyle.stroke
          ..strokeWidth = math.max(2, w * 0.022);
        canvas.drawCircle(Offset(w * 0.5, h * 0.72), w * 0.08, ringPaint);
        canvas.drawCircle(Offset(w * 0.5, h * 0.72), w * 0.13, ringPaint);

      case NovaEmotion.thinking:
        _drawRoundedEye(canvas, Offset(leftEyeX, eyeY - h * 0.02), w * 0.13, h * 0.15, eyePaint);
        _drawRoundedEye(canvas, Offset(rightEyeX, eyeY - h * 0.04), w * 0.13, h * 0.11, eyePaint);
        // Three thinking dots
        for (var i = -1; i <= 1; i++) {
          canvas.drawCircle(
            Offset(w * 0.5 + i * w * 0.08, h * 0.72),
            w * 0.026,
            eyePaint,
          );
        }

      case NovaEmotion.speaking:
        _drawRoundedEye(canvas, Offset(leftEyeX, eyeY), w * 0.14, h * 0.16, eyePaint);
        _drawRoundedEye(canvas, Offset(rightEyeX, eyeY), w * 0.14, h * 0.16, eyePaint);
        // 5-bar voice equalizer mouth
        const heights = <double>[0.06, 0.12, 0.16, 0.11, 0.07];
        for (var i = 0; i < heights.length; i++) {
          final bx = w * 0.36 + i * (w * 0.07);
          final bh = h * heights[i];
          canvas.drawRRect(
            RRect.fromRectAndRadius(
              Rect.fromCenter(
                center: Offset(bx, h * 0.72),
                width: w * 0.036,
                height: bh,
              ),
              Radius.circular(w * 0.02),
            ),
            eyePaint,
          );
        }

      case NovaEmotion.happy:
        _drawHappyArchEye(canvas, Offset(leftEyeX, eyeY), w * 0.15, h * 0.12, strokePaint);
        _drawHappyArchEye(canvas, Offset(rightEyeX, eyeY), w * 0.15, h * 0.12, strokePaint);
        _drawSmileArc(canvas, Offset(w * 0.5, h * 0.65), w * 0.24, h * 0.12, strokePaint);

      case NovaEmotion.sad:
        // Drooping eyes
        canvas.drawLine(
          Offset(leftEyeX - w * 0.08, eyeY + h * 0.03),
          Offset(leftEyeX + w * 0.07, eyeY - h * 0.02),
          strokePaint,
        );
        canvas.drawLine(
          Offset(rightEyeX - w * 0.07, eyeY - h * 0.02),
          Offset(rightEyeX + w * 0.08, eyeY + h * 0.03),
          strokePaint,
        );
        // Frown arc
        final frownRect = Rect.fromCenter(
          center: Offset(w * 0.5, h * 0.76),
          width: w * 0.22,
          height: h * 0.12,
        );
        canvas.drawArc(frownRect, math.pi * 1.15, math.pi * 0.7, false, strokePaint);

      case NovaEmotion.surprised:
        canvas.drawCircle(Offset(leftEyeX, eyeY), w * 0.085, strokePaint);
        canvas.drawCircle(Offset(rightEyeX, eyeY), w * 0.085, strokePaint);
        canvas.drawCircle(Offset(leftEyeX, eyeY), w * 0.028, eyePaint);
        canvas.drawCircle(Offset(rightEyeX, eyeY), w * 0.028, eyePaint);
        canvas.drawOval(
          Rect.fromCenter(
            center: Offset(w * 0.5, h * 0.72),
            width: w * 0.11,
            height: h * 0.12,
          ),
          strokePaint,
        );

      case NovaEmotion.sleeping:
        // Closed eyes
        canvas.drawLine(
          Offset(leftEyeX - w * 0.08, eyeY),
          Offset(leftEyeX + w * 0.08, eyeY),
          strokePaint,
        );
        canvas.drawLine(
          Offset(rightEyeX - w * 0.08, eyeY),
          Offset(rightEyeX + w * 0.08, eyeY),
          strokePaint,
        );
        // Subtle "Z" sleep mark
        final zPath = Path()
          ..moveTo(w * 0.68, h * 0.23)
          ..lineTo(w * 0.78, h * 0.23)
          ..lineTo(w * 0.68, h * 0.31)
          ..lineTo(w * 0.78, h * 0.31);
        final zPaint = Paint()
          ..color = accent.withAlpha(216)
          ..style = PaintingStyle.stroke
          ..strokeWidth = math.max(2, w * 0.024)
          ..strokeCap = StrokeCap.round
          ..strokeJoin = StrokeJoin.round;
        canvas.drawPath(zPath, zPaint);

      case NovaEmotion.error:
        _drawCrossEye(canvas, Offset(leftEyeX, eyeY), w * 0.07, strokePaint);
        _drawCrossEye(canvas, Offset(rightEyeX, eyeY), w * 0.07, strokePaint);
        // Zigzag mouth
        final zigPath = Path()
          ..moveTo(w * 0.34, h * 0.72)
          ..lineTo(w * 0.42, h * 0.68)
          ..lineTo(w * 0.50, h * 0.74)
          ..lineTo(w * 0.58, h * 0.68)
          ..lineTo(w * 0.66, h * 0.72);
        canvas.drawPath(zigPath, strokePaint);
    }
  }

  void _drawRoundedEye(
    Canvas canvas,
    Offset center,
    double width,
    double height,
    Paint paint,
  ) {
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        Rect.fromCenter(center: center, width: width, height: height),
        Radius.circular(width * 0.45),
      ),
      paint,
    );
  }

  void _drawHappyArchEye(
    Canvas canvas,
    Offset center,
    double width,
    double height,
    Paint paint,
  ) {
    final rect = Rect.fromCenter(center: center, width: width, height: height);
    canvas.drawArc(rect, math.pi * 1.1, math.pi * 0.8, false, paint);
  }

  void _drawSmileArc(
    Canvas canvas,
    Offset center,
    double width,
    double height,
    Paint paint,
  ) {
    final rect = Rect.fromCenter(center: center, width: width, height: height);
    canvas.drawArc(rect, math.pi * 0.12, math.pi * 0.76, false, paint);
  }

  void _drawCrossEye(Canvas canvas, Offset center, double r, Paint paint) {
    canvas.drawLine(
      Offset(center.dx - r, center.dy - r),
      Offset(center.dx + r, center.dy + r),
      paint,
    );
    canvas.drawLine(
      Offset(center.dx + r, center.dy - r),
      Offset(center.dx - r, center.dy + r),
      paint,
    );
  }

  @override
  bool shouldRepaint(covariant NovaFacePainter oldDelegate) {
    return oldDelegate.emotion != emotion;
  }
}
