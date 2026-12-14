import 'dart:async';

import 'package:flutter/material.dart';

import '../../app/theme/app_theme.dart';

/// Fires once on tap, then repeats while held (for fine position and size adjustments).
class RepeatButton extends StatefulWidget {
  const RepeatButton({super.key, required this.onStep, this.icon, this.label, this.size = 56});
  final VoidCallback onStep;
  final IconData? icon;
  final String? label;
  final double size;

  @override
  State<RepeatButton> createState() => _RepeatButtonState();
}

class _RepeatButtonState extends State<RepeatButton> {
  Timer? _hold;
  Timer? _repeat;
  bool _down = false;

  void _start() {
    _down = true;
    widget.onStep();
    _hold = Timer(const Duration(milliseconds: 380), () {
      _repeat = Timer.periodic(const Duration(milliseconds: 90), (_) => widget.onStep());
    });
    setState(() {});
  }

  void _stop() {
    _hold?.cancel();
    _repeat?.cancel();
    if (_down) setState(() => _down = false);
  }

  @override
  void dispose() {
    _hold?.cancel();
    _repeat?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => GestureDetector(
        onTapDown: (_) => _start(),
        onTapUp: (_) => _stop(),
        onTapCancel: _stop,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 90),
          width: widget.label == null ? widget.size : null,
          height: widget.size,
          padding: widget.label == null ? null : const EdgeInsets.symmetric(horizontal: 10),
          decoration: BoxDecoration(
            color: _down ? ZedColors.accent : ZedColors.surface2,
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: ZedColors.border),
          ),
          alignment: Alignment.center,
          child: widget.label != null
              ? Row(mainAxisSize: MainAxisSize.min, children: [
                  if (widget.icon != null) Icon(widget.icon, size: 20),
                  if (widget.icon != null) const SizedBox(width: 6),
                  Flexible(child: Text(widget.label!, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700))),
                ])
              : Icon(widget.icon, size: 26),
        ),
      );
}
