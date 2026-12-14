import 'package:flutter/material.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import '../../core/widgets/island_preview.dart';
import '../../data/models/island_state.dart';
import '../permissions/accessibility_disclosure.dart';
import 'onboarding_controller.dart';

class OnboardingScreen extends GetView<OnboardingController> {
  const OnboardingScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 16, 24, 24),
          child: Obx(() {
            final s = controller.step.value;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _Progress(index: controller.index, total: controller.total),
                const SizedBox(height: 28),
                Expanded(child: AnimatedSwitcher(duration: const Duration(milliseconds: 250), child: KeyedSubtree(key: ValueKey(s), child: _page(context, s)))),
                _actions(context, s),
              ],
            );
          }),
        ),
      ),
    );
  }

  Widget _page(BuildContext context, OnboardingStep s) {
    switch (s) {
      case OnboardingStep.welcome:
        return _Page(
          title: 'A smarter island\nfor Android',
          body: 'Music, charging and messages, right around your camera. Free to use, and everything stays on your phone.',
          visual: const IslandPreview(),
        );
      case OnboardingStep.overlay:
        return _Page(
          title: 'Show the island',
          body: 'Android needs your OK to draw the island over other apps. Tap the button, switch on "Allow display over other apps", then come back.',
          visual: _bigIcon(Icons.layers_rounded),
          status: controller.island.permissions.overlay,
        );
      case OnboardingStep.notifications:
        return _Page(
          title: 'Music and messages',
          body: 'Notification access lets the island show what is playing and preview messages. It is processed on your phone and never uploaded. You can choose which apps appear.',
          visual: _bigIcon(Icons.notifications_active_rounded),
          status: controller.island.permissions.notificationAccess,
        );
      case OnboardingStep.enhanced:
        return _Page(
          title: 'Tap right on the camera',
          body: 'Optional. Enhanced touch draws the island above the status bar, like on an iPhone. Without it the island sits just below the status bar. You will see exactly what it does before anything is turned on.',
          visual: _bigIcon(Icons.touch_app_rounded),
          status: controller.island.permissions.accessibility,
        );
      case OnboardingStep.alignment:
        final needs = controller.island.state.value.calibration.needsCheck;
        return _Page(
          title: 'Fit it to your camera',
          body: needs
              ? 'We could not be sure where your camera is. Check that the island lines up, and adjust it if needed.'
              : 'We found your camera automatically. You can fine tune the position any time in Settings.',
          visual: _bigIcon(Icons.center_focus_strong_rounded),
        );
      case OnboardingStep.done:
        return _Page(
          title: "You're all set",
          body: 'The island keeps running on its own, even when this app is closed. Open ZedIsland any time to change how it looks and behaves.',
          visual: const IslandPreview(),
        );
    }
  }

  Widget _actions(BuildContext context, OnboardingStep s) {
    final granted = controller.satisfied;
    switch (s) {
      case OnboardingStep.welcome:
        return FilledButton(onPressed: controller.next, child: const Text('Get started'));
      case OnboardingStep.overlay:
        return _permissionActions(
          granted: granted,
          primaryLabel: 'Allow display over other apps',
          onPrimary: () => controller.island.openPermission(PermissionKind.overlay),
        );
      case OnboardingStep.notifications:
        return _permissionActions(
          granted: granted,
          primaryLabel: 'Allow notification access',
          onPrimary: () => controller.island.openPermission(PermissionKind.notificationAccess),
          skippable: true,
        );
      case OnboardingStep.enhanced:
        return _permissionActions(
          granted: granted,
          primaryLabel: 'Turn on enhanced touch',
          onPrimary: () async {
            if (await showAccessibilityDisclosure(context)) {
              controller.island.openPermission(PermissionKind.accessibility);
            }
          },
          skippable: true,
        );
      case OnboardingStep.alignment:
        final needs = controller.island.state.value.calibration.needsCheck;
        return Column(children: [
          if (needs) ...[
            FilledButton(onPressed: controller.island.openCalibration, child: const Text('Check alignment')),
            const SizedBox(height: 10),
            OutlinedButton(onPressed: controller.next, child: const Text('Skip for now')),
          ] else ...[
            FilledButton(onPressed: controller.next, child: const Text('Continue')),
            const SizedBox(height: 10),
            OutlinedButton(onPressed: controller.island.openCalibration, child: const Text('Check alignment anyway')),
          ],
          TextButton(
            onPressed: () => controller.island.openCalibration(manual: true),
            child: const Text('Align manually'),
          ),
        ]);
      case OnboardingStep.done:
        return FilledButton(onPressed: controller.finish, child: const Text('Start the island'));
    }
  }

  Widget _permissionActions({
    required bool granted,
    required String primaryLabel,
    required VoidCallback onPrimary,
    bool skippable = false,
  }) {
    if (granted) return FilledButton(onPressed: controller.next, child: const Text('Continue'));
    return Column(children: [
      FilledButton(onPressed: onPrimary, child: Text(primaryLabel)),
      if (skippable) ...[
        const SizedBox(height: 10),
        OutlinedButton(onPressed: controller.next, child: const Text('Skip for now')),
      ],
    ]);
  }

  Widget _bigIcon(IconData icon) => Container(
        height: 150,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: ZedColors.surface,
          borderRadius: BorderRadius.circular(24),
          border: Border.all(color: ZedColors.border),
        ),
        child: Icon(icon, size: 64, color: ZedColors.accent),
      );
}

class _Page extends StatelessWidget {
  const _Page({required this.title, required this.body, required this.visual, this.status});
  final String title;
  final String body;
  final Widget visual;
  final bool? status;

  @override
  Widget build(BuildContext context) => SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            visual,
            const SizedBox(height: 32),
            Text(title, style: const TextStyle(fontSize: 32, fontWeight: FontWeight.w800, height: 1.1)),
            const SizedBox(height: 14),
            Text(body, style: const TextStyle(fontSize: 16, color: ZedColors.muted, height: 1.45)),
            if (status == true) ...[
              const SizedBox(height: 18),
              Row(children: const [
                Icon(Icons.check_circle_rounded, color: ZedColors.good, size: 20),
                SizedBox(width: 8),
                Text('Allowed', style: TextStyle(color: ZedColors.good, fontWeight: FontWeight.w700)),
              ]),
            ],
          ],
        ),
      );
}

class _Progress extends StatelessWidget {
  const _Progress({required this.index, required this.total});
  final int index;
  final int total;

  @override
  Widget build(BuildContext context) => Row(
        children: List.generate(
          total,
          (i) => Expanded(
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 250),
              height: 4,
              margin: EdgeInsets.only(right: i == total - 1 ? 0 : 6),
              decoration: BoxDecoration(
                color: i <= index ? ZedColors.accent : ZedColors.surface2,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
          ),
        ),
      );
}
