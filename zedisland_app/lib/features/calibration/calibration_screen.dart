import 'package:flutter/material.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import '../../core/widgets/repeat_button.dart';
import '../../core/widgets/zed_widgets.dart';
import 'calibration_controller.dart';
import 'ring_guide.dart';

/// Aligns the island with the physical camera. The red circle is the real island, drawn by the
/// native overlay at the top of the screen: this screen keeps clear of it and only sends intents.
class CalibrationScreen extends GetView<CalibrationController> {
  const CalibrationScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Obx(() => PopScope(
          // Leaving with unsaved changes asks first, so an aligned position is never lost by accident.
          canPop: !controller.adjusting,
          onPopInvokedWithResult: (didPop, _) async {
            if (didPop) return;
            final choice = await showDialog<String>(
              context: context,
              builder: (ctx) => AlertDialog(
                title: const Text('Save this position?'),
                content: const Text('You moved the island. Save it so it stays on your camera.'),
                actions: [
                  TextButton(onPressed: () => Navigator.pop(ctx, 'discard'), child: const Text('Discard')),
                  TextButton(onPressed: () => Navigator.pop(ctx, 'keep'), child: const Text('Keep editing')),
                  FilledButton(
                    style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
                    onPressed: () => Navigator.pop(ctx, 'save'),
                    child: const Text('Save'),
                  ),
                ],
              ),
            );
            if (choice == 'save') await controller.save();
            if (choice == 'discard') controller.discardAndClose();
          },
          child: _scaffold(context),
        ));
  }

  Widget _scaffold(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        bottom: false,
        child: Obx(() {
          final snap = controller.snapshot.value;
          if (snap == null) return const Center(child: CircularProgressIndicator());
          // Keep everything below the island circle so nothing hides it or steals its touches.
          final clear = (snap.islandBottomDp - MediaQuery.paddingOf(context).top).clamp(0.0, 200.0) + 12;
          return Column(
            children: [
              SizedBox(height: clear),
              Expanded(
                child: ListView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 16),
                  children: [
                    _Pointer(adjusting: controller.adjusting),
                    const SizedBox(height: 16),
                    const _GuideCard(),
                    if (controller.adjusting) ...[
                      const SizedBox(height: 16),
                      _AdjustCard(c: controller),
                    ],
                    const SizedBox(height: 12),
                    _Info(source: snap.source, reason: snap.reason, hole: '${snap.holeWidth.round()} px', device: snap.device),
                  ],
                ),
              ),
              _BottomBar(c: controller),
            ],
          );
        }),
      ),
    );
  }
}

class _Pointer extends StatelessWidget {
  const _Pointer({required this.adjusting});
  final bool adjusting;

  @override
  Widget build(BuildContext context) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('Align your island', style: TextStyle(fontSize: 28, fontWeight: FontWeight.w800)),
          const SizedBox(height: 8),
          Text(
            adjusting
                ? 'Drag the colourful circle until your camera sits in the middle, then make it just big enough to show a thin coloured ring all the way round. Tap Save when it looks right.'
                : 'Look at the colourful, turning circle at the top of your screen. Your camera should have a thin coloured ring around it, the same on every side.',
            style: const TextStyle(color: ZedColors.muted, height: 1.45, fontSize: 15),
          ),
        ],
      );
}

class _GuideCard extends StatelessWidget {
  const _GuideCard();

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 18, horizontal: 12),
          child: Row(
            children: const [
              Expanded(child: RingGuide(kind: RingKind.good)),
              Expanded(child: RingGuide(kind: RingKind.tooSmall)),
              Expanded(child: RingGuide(kind: RingKind.offCentre)),
            ],
          ),
        ),
      );
}

class _AdjustCard extends StatelessWidget {
  const _AdjustCard({required this.c});
  final CalibrationController c;

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.all(18),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            const _Label('Drag to move'),
            const SizedBox(height: 10),
            _DragPad(c: c),
            const SizedBox(height: 22),
            const _Label('Fine tune'),
            const SizedBox(height: 10),
            Center(child: _DPad(c: c)),
            const SizedBox(height: 22),
            const _Label('Size'),
            const SizedBox(height: 10),
            Row(children: [
              Expanded(child: RepeatButton(icon: Icons.remove_rounded, label: 'Smaller', onStep: () => c.resize(-1))),
              const SizedBox(width: 12),
              Expanded(child: RepeatButton(icon: Icons.add_rounded, label: 'Bigger', onStep: () => c.resize(1))),
            ]),
            const SizedBox(height: 18),
            Obx(() => SegmentedButton<bool>(
                  showSelectedIcon: false,
                  segments: const [
                    ButtonSegment(value: false, label: Text('Fine · 1 px')),
                    ButtonSegment(value: true, label: Text('Coarse · 4 px')),
                  ],
                  selected: {c.coarse.value},
                  onSelectionChanged: (s) => c.coarse.value = s.first,
                  style: SegmentedButton.styleFrom(
                    selectedBackgroundColor: ZedColors.accent,
                    selectedForegroundColor: Colors.white,
                    foregroundColor: ZedColors.muted,
                    side: const BorderSide(color: ZedColors.border),
                  ),
                )),
            const SizedBox(height: 6),
            Obx(() => Theme(
                  data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
                  child: ExpansionTile(
                    tilePadding: EdgeInsets.zero,
                    title: const Text('Camera not round?', style: TextStyle(fontSize: 14, color: ZedColors.muted)),
                    initiallyExpanded: c.showShape.value,
                    onExpansionChanged: (v) => c.showShape.value = v,
                    children: [
                      Row(children: [
                        const SizedBox(width: 56, child: Text('Width', style: TextStyle(color: ZedColors.muted))),
                        Expanded(child: RepeatButton(icon: Icons.remove_rounded, onStep: () => c.resizeWidth(-1), size: 46)),
                        const SizedBox(width: 10),
                        Expanded(child: RepeatButton(icon: Icons.add_rounded, onStep: () => c.resizeWidth(1), size: 46)),
                      ]),
                      const SizedBox(height: 10),
                      Row(children: [
                        const SizedBox(width: 56, child: Text('Height', style: TextStyle(color: ZedColors.muted))),
                        Expanded(child: RepeatButton(icon: Icons.remove_rounded, onStep: () => c.resizeHeight(-1), size: 46)),
                        const SizedBox(width: 10),
                        Expanded(child: RepeatButton(icon: Icons.add_rounded, onStep: () => c.resizeHeight(1), size: 46)),
                      ]),
                    ],
                  ),
                )),
          ]),
        ),
      );
}

/// Drag anywhere in the pad to move the island under your finger, 1:1 (the red circle follows live).
class _DragPad extends StatelessWidget {
  const _DragPad({required this.c});
  final CalibrationController c;

  @override
  Widget build(BuildContext context) {
    final dpr = MediaQuery.devicePixelRatioOf(context);
    // The pad sits inside a vertically scrolling list: an eager recognizer claims the touch at once so
    // the list never scrolls while the user is moving the island. Movement comes from raw pointer events.
    return Listener(
      onPointerMove: (e) => c.dragPx(e.delta.dx * dpr, e.delta.dy * dpr),
      onPointerUp: (_) => HapticFeedback.lightImpact(),
      child: RawGestureDetector(
        behavior: HitTestBehavior.opaque,
        gestures: {
          EagerGestureRecognizer: GestureRecognizerFactoryWithHandlers<EagerGestureRecognizer>(
            EagerGestureRecognizer.new,
            (_) {},
          ),
        },
        child: Container(
          height: 130,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: ZedColors.surface2,
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: ZedColors.border),
          ),
          child: Column(mainAxisSize: MainAxisSize.min, children: const [
            Icon(Icons.open_with_rounded, color: ZedColors.accent, size: 30),
            SizedBox(height: 8),
            Text('Drag here to move the circle', style: TextStyle(color: ZedColors.muted, fontSize: 13)),
          ]),
        ),
      ),
    );
  }
}

class _DPad extends StatelessWidget {
  const _DPad({required this.c});
  final CalibrationController c;

  @override
  Widget build(BuildContext context) {
    Widget cell(Widget? w) => SizedBox(width: 64, height: 64, child: Center(child: w));
    return Column(mainAxisSize: MainAxisSize.min, children: [
      Row(mainAxisSize: MainAxisSize.min, children: [
        cell(null),
        cell(RepeatButton(icon: Icons.keyboard_arrow_up_rounded, onStep: () => c.move(0, -1))),
        cell(null),
      ]),
      Row(mainAxisSize: MainAxisSize.min, children: [
        cell(RepeatButton(icon: Icons.keyboard_arrow_left_rounded, onStep: () => c.move(-1, 0))),
        cell(const Icon(Icons.open_with_rounded, color: ZedColors.muted)),
        cell(RepeatButton(icon: Icons.keyboard_arrow_right_rounded, onStep: () => c.move(1, 0))),
      ]),
      Row(mainAxisSize: MainAxisSize.min, children: [
        cell(null),
        cell(RepeatButton(icon: Icons.keyboard_arrow_down_rounded, onStep: () => c.move(0, 1))),
        cell(null),
      ]),
    ]);
  }
}

class _Label extends StatelessWidget {
  const _Label(this.text);
  final String text;

  @override
  Widget build(BuildContext context) => Text(text.toUpperCase(),
      style: const TextStyle(color: ZedColors.muted, fontSize: 12, fontWeight: FontWeight.w700, letterSpacing: 1.1));
}

class _Info extends StatelessWidget {
  const _Info({required this.source, required this.reason, required this.hole, required this.device});
  final String source;
  final String reason;
  final String hole;
  final String device;

  @override
  Widget build(BuildContext context) {
    final src = switch (source) {
      'LOCAL' => 'Your adjustment',
      'PROFILE_EXACT' || 'PROFILE_MODEL' => 'Known device profile',
      'ANDROID' => 'Detected by Android',
      _ => 'Estimated',
    };
    return Wrap(spacing: 8, runSpacing: 8, children: [
      StatusChip(src, color: ZedColors.accent),
      StatusChip('Circle $hole', color: ZedColors.muted),
      if (device.isNotEmpty) StatusChip(device, color: ZedColors.muted),
    ]);
  }
}

class _BottomBar extends StatelessWidget {
  const _BottomBar({required this.c});
  final CalibrationController c;

  @override
  Widget build(BuildContext context) => Container(
        padding: EdgeInsets.fromLTRB(20, 12, 20, 16 + MediaQuery.paddingOf(context).bottom),
        decoration: const BoxDecoration(
          color: ZedColors.surface,
          border: Border(top: BorderSide(color: ZedColors.border)),
        ),
        child: Obx(() {
          if (!c.adjusting) {
            return Column(mainAxisSize: MainAxisSize.min, children: [
              FilledButton(onPressed: c.accept, child: const Text('Even ring: looks right')),
              const SizedBox(height: 10),
              OutlinedButton(onPressed: c.startAdjust, child: const Text('It needs adjusting')),
            ]);
          }
          return Row(children: [
            Expanded(child: OutlinedButton(onPressed: c.reset, child: const Text('Reset'))),
            const SizedBox(width: 12),
            Expanded(flex: 2, child: FilledButton(onPressed: c.save, child: const Text('Save position'))),
          ]);
        }),
      );
}
