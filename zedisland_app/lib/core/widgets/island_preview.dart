import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../app/theme/app_theme.dart';

enum _Stage { idle, music, charging, message }

/// Illustrative live preview: cycles through the states the real island shows. Drawn in Flutter,
/// independent of the native overlay.
class IslandPreview extends StatefulWidget {
  const IslandPreview({super.key, this.active = true});
  final bool active;

  @override
  State<IslandPreview> createState() => _IslandPreviewState();
}

class _IslandPreviewState extends State<IslandPreview> with SingleTickerProviderStateMixin {
  late final AnimationController _bars;
  Timer? _timer;
  int _i = 0;
  static const _order = [_Stage.idle, _Stage.music, _Stage.charging, _Stage.message];

  _Stage get _stage => widget.active ? _order[_i % _order.length] : _Stage.idle;

  @override
  void initState() {
    super.initState();
    _bars = AnimationController(vsync: this, duration: const Duration(milliseconds: 1200))..repeat();
    _timer = Timer.periodic(const Duration(milliseconds: 2600), (_) => setState(() => _i++));
  }

  @override
  void dispose() {
    _timer?.cancel();
    _bars.dispose();
    super.dispose();
  }

  (double, double) get _size => switch (_stage) {
        _Stage.idle => (34, 34),
        _Stage.music => (150, 34),
        _Stage.charging => (196, 34),
        _Stage.message => (272, 62),
      };

  @override
  Widget build(BuildContext context) {
    final (w, h) = _size;
    return Container(
      height: 150,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(24),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF2B2250), Color(0xFF14233F)],
        ),
        border: Border.all(color: ZedColors.border),
      ),
      child: Stack(
        alignment: Alignment.topCenter,
        children: [
          const Positioned(
            top: 14,
            left: 20,
            child: Text('9:41', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
          ),
          Positioned(
            top: 14,
            right: 18,
            child: Icon(Icons.battery_5_bar_rounded, size: 16, color: Colors.white.withValues(alpha: .7)),
          ),
          Positioned(
            top: 10,
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 520),
              curve: Curves.easeOutBack,
              width: w,
              height: h,
              decoration: BoxDecoration(color: Colors.black, borderRadius: BorderRadius.circular(h / 2.4)),
              clipBehavior: Clip.antiAlias,
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 260),
                child: KeyedSubtree(key: ValueKey(_stage), child: _content()),
              ),
            ),
          ),
          Positioned(
            bottom: 14,
            child: Text(
              switch (_stage) {
                _Stage.idle => 'Idle: just the camera',
                _Stage.music => 'Music playing',
                _Stage.charging => 'Plugged in',
                _Stage.message => 'New message',
              },
              style: const TextStyle(color: ZedColors.muted, fontSize: 12),
            ),
          ),
        ],
      ),
    );
  }

  Widget _content() => switch (_stage) {
        _Stage.idle => const SizedBox.expand(),
        _Stage.music => Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14),
            child: Row(children: [
              const Text('1:24', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
              const Spacer(),
              _Equalizer(_bars),
            ]),
          ),
        _Stage.charging => Padding(
            padding: const EdgeInsets.symmetric(horizontal: 6),
            child: Row(children: const [
              SizedBox(
                width: 24,
                height: 24,
                child: CircularProgressIndicator(
                    value: .72, strokeWidth: 2.5, color: ZedColors.good, backgroundColor: Color(0x33FFFFFF)),
              ),
              SizedBox(width: 8),
              Icon(Icons.bolt_rounded, size: 16, color: ZedColors.good),
              SizedBox(width: 2),
              Text('Charging', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
              Spacer(),
              Padding(
                padding: EdgeInsets.only(right: 8),
                child: Text('72%', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: ZedColors.good)),
              ),
            ]),
          ),
        _Stage.message => Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(children: [
              const CircleAvatar(radius: 16, backgroundColor: ZedColors.accent, child: Text('A', style: TextStyle(fontWeight: FontWeight.w800))),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: const [
                    Text('Asha Raman', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
                    Text('Are we still meeting at 6?',
                        maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 12, color: ZedColors.muted)),
                  ],
                ),
              ),
            ]),
          ),
      };
}

class _Equalizer extends StatelessWidget {
  const _Equalizer(this.anim);
  final Animation<double> anim;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: anim,
        builder: (_, _) => Row(
          mainAxisSize: MainAxisSize.min,
          children: List.generate(4, (i) {
            final amp = .35 + .65 * (math.sin(anim.value * 2 * math.pi * (1 + i * .3) + i).abs());
            return Container(
              width: 3,
              height: 20 * amp,
              margin: const EdgeInsets.only(left: 2.5),
              decoration: BoxDecoration(color: ZedColors.good, borderRadius: BorderRadius.circular(2)),
            );
          }),
        ),
      );
}
