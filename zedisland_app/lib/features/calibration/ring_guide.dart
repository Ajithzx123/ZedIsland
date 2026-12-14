import 'package:flutter/material.dart';

import '../../app/theme/app_theme.dart';

enum RingKind { good, tooSmall, offCentre }

/// Close-up of a camera hole with the coloured circle behind it, showing what the user should look for.
class RingGuide extends StatelessWidget {
  const RingGuide({super.key, required this.kind});
  final RingKind kind;

  @override
  Widget build(BuildContext context) {
    final good = kind == RingKind.good;
    final (label, sub) = switch (kind) {
      RingKind.good => ('Right', 'Thin, even ring'),
      RingKind.tooSmall => ('Too small', 'No colour at all'),
      RingKind.offCentre => ('Off centre', 'Colour on one side'),
    };
    return Column(children: [
      Container(
        width: 96,
        height: 96,
        decoration: BoxDecoration(
          color: ZedColors.surface2,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(color: good ? ZedColors.good : ZedColors.border, width: good ? 2 : 1),
        ),
        child: CustomPaint(painter: _RingPainter(kind)),
      ),
      const SizedBox(height: 8),
      Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(good ? Icons.check_circle_rounded : Icons.cancel_rounded, size: 15, color: good ? ZedColors.good : ZedColors.bad),
        const SizedBox(width: 4),
        Flexible(child: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13))),
      ]),
      Text(sub, maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(color: ZedColors.muted, fontSize: 11)),
    ]);
  }
}

class _RingPainter extends CustomPainter {
  _RingPainter(this.kind);
  final RingKind kind;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    const hole = 17.0;
    final redR = switch (kind) { RingKind.good => hole + 5, RingKind.tooSmall => hole - 3, RingKind.offCentre => hole + 5 };
    final redC = kind == RingKind.offCentre ? c + const Offset(-6, 0) : c;
    canvas.drawCircle(
      redC,
      redR,
      Paint()
        ..shader = const SweepGradient(
          colors: [Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4)],
        ).createShader(Rect.fromCircle(center: redC, radius: redR)),
    );
    canvas.drawCircle(c, hole, Paint()..color = Colors.black); // the camera hole is black
    canvas.drawCircle(c, 6, Paint()..color = const Color(0xFF1B2433)); // lens
    canvas.drawCircle(c + const Offset(-2, -2), 1.6, Paint()..color = Colors.white24);
  }

  @override
  bool shouldRepaint(_RingPainter old) => old.kind != kind;
}
