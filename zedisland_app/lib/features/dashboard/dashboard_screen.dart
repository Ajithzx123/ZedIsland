import 'package:flutter/material.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import '../../core/widgets/island_preview.dart';
import '../../core/widgets/zed_widgets.dart';
import '../../data/models/island_state.dart';
import '../island/island_controller.dart';
import '../permissions/accessibility_disclosure.dart';

class DashboardScreen extends GetView<IslandController> {
  const DashboardScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('ZedIsland'),
        actions: [
          IconButton(icon: const Icon(Icons.settings_rounded), onPressed: () => Get.toNamed('/settings')),
          const SizedBox(width: 4),
        ],
      ),
      body: Obx(() {
        if (!controller.ready.value) return const Center(child: CircularProgressIndicator());
        final s = controller.state.value;
        final p = s.permissions;
        return ListView(
          padding: const EdgeInsets.fromLTRB(20, 4, 20, 32),
          children: [
            if (s.deviceName.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(bottom: 14),
                child: Text(s.deviceName, style: const TextStyle(color: ZedColors.muted)),
              ),
            IslandPreview(active: s.islandRunning),
            const SizedBox(height: 14),
            _StatusCard(state: s, onToggle: _toggle),
            ..._alerts(context, s),
            const SectionTitle('Features'),
            _FeatureTile(
              icon: Icons.music_note_rounded,
              title: 'Music',
              subtitle: p.notificationAccess ? 'Shows what is playing, with time and controls' : 'Needs notification access',
              trailing: p.notificationAccess
                  ? const StatusChip('On', color: ZedColors.good)
                  : TextButton(onPressed: () => controller.openPermission(PermissionKind.notificationAccess), child: const Text('Allow')),
            ),
            const SizedBox(height: 10),
            _FeatureTile(
              icon: Icons.bolt_rounded,
              title: 'Charging ring',
              subtitle: s.chargingRing.label,
              trailing: const Icon(Icons.chevron_right_rounded, color: ZedColors.muted),
              onTap: () => Get.toNamed('/settings'),
            ),
            const SizedBox(height: 10),
            _FeatureTile(
              icon: Icons.chat_bubble_rounded,
              title: 'Message previews',
              subtitle: p.notificationAccess ? 'Choose which apps appear' : 'Needs notification access',
              trailing: Switch(value: s.messagesEnabled && p.notificationAccess, onChanged: p.notificationAccess ? controller.setMessagesEnabled : null),
              onTap: p.notificationAccess ? () => Get.toNamed('/apps') : null,
            ),
            const SectionTitle('Setup'),
            _FeatureTile(
              icon: Icons.verified_user_rounded,
              title: 'Permissions',
              subtitle: 'Review what ZedIsland can access',
              trailing: const Icon(Icons.chevron_right_rounded, color: ZedColors.muted),
              onTap: () => Get.toNamed('/permissions'),
            ),
            const SizedBox(height: 10),
            _FeatureTile(
              icon: Icons.center_focus_strong_rounded,
              title: 'Camera alignment',
              subtitle: s.calibration.needsCheck ? 'Needs a quick check' : 'Position found automatically',
              trailing: const Icon(Icons.chevron_right_rounded, color: ZedColors.muted),
              onTap: controller.openCalibration,
            ),
          ],
        );
      }),
    );
  }

  Future<void> _toggle(bool on) async {
    if (on) {
      await controller.startIsland();
      if (controller.error.value != null) {
        Get.snackbar('Island', controller.error.value!, snackPosition: SnackPosition.BOTTOM);
        Get.toNamed('/permissions');
      }
    } else {
      await controller.stopIsland();
    }
  }

  List<Widget> _alerts(BuildContext context, IslandState s) {
    final p = s.permissions;
    final out = <Widget>[];
    void add(Widget w) => out..add(const SizedBox(height: 12))..add(w);
    if (!p.overlay) {
      add(_Alert(
        color: ZedColors.bad,
        title: 'The island cannot be shown',
        body: 'Allow "Display over other apps" to turn it on.',
        action: 'Allow',
        onTap: () => controller.openPermission(PermissionKind.overlay),
      ));
    } else if (s.islandRunning && s.mode == IslandMode.standard) {
      add(_Alert(
        color: ZedColors.warn,
        title: p.accessibility ? 'Enhanced touch is starting' : 'Island sits under the status bar',
        body: p.accessibility
            ? 'Open the island once more if it does not switch.'
            : 'Turn on enhanced touch to draw it above the status bar and tap it on the camera.',
        action: p.accessibility ? null : 'Turn on',
        onTap: () async {
          if (await showAccessibilityDisclosure(Get.context!)) controller.openPermission(PermissionKind.accessibility);
        },
      ));
    }
    if (s.calibration.needsCheck) {
      add(_Alert(
        color: ZedColors.accent,
        title: 'Check the camera alignment',
        body: 'We are not sure where your camera is. This takes a few seconds.',
        action: 'Check',
        onTap: controller.openCalibration,
      ));
    }
    return out;
  }
}

class _StatusCard extends StatelessWidget {
  const _StatusCard({required this.state, required this.onToggle});
  final IslandState state;
  final ValueChanged<bool> onToggle;

  @override
  Widget build(BuildContext context) {
    final on = state.islandRunning;
    final mode = switch (state.mode) {
      IslandMode.enhanced => 'Enhanced: above the status bar',
      IslandMode.standard => 'Standard: below the status bar',
      IslandMode.stopped => 'Turned off',
    };
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(18, 14, 12, 14),
        child: Row(children: [
          Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(shape: BoxShape.circle, color: on ? ZedColors.good : ZedColors.muted),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(on ? 'Island is on' : 'Island is off', style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
              const SizedBox(height: 2),
              Text(mode, style: const TextStyle(color: ZedColors.muted, fontSize: 13)),
            ]),
          ),
          Switch(value: on, onChanged: onToggle),
        ]),
      ),
    );
  }
}

class _FeatureTile extends StatelessWidget {
  const _FeatureTile({required this.icon, required this.title, required this.subtitle, this.trailing, this.onTap});
  final IconData icon;
  final String title;
  final String subtitle;
  final Widget? trailing;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => Card(
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(children: [
              IconBadge(icon),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                  const SizedBox(height: 2),
                  Text(subtitle, style: const TextStyle(color: ZedColors.muted, fontSize: 13)),
                ]),
              ),
              ?trailing,
            ]),
          ),
        ),
      );
}

class _Alert extends StatelessWidget {
  const _Alert({required this.color, required this.title, required this.body, this.action, required this.onTap});
  final Color color;
  final String title;
  final String body;
  final String? action;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: color.withValues(alpha: .12),
          borderRadius: BorderRadius.circular(20),
          border: Border.all(color: color.withValues(alpha: .4)),
        ),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(title, style: TextStyle(color: color, fontWeight: FontWeight.w800, fontSize: 15)),
              const SizedBox(height: 4),
              Text(body, style: const TextStyle(color: ZedColors.muted, height: 1.35, fontSize: 13)),
            ]),
          ),
          if (action != null) ...[
            const SizedBox(width: 10),
            TextButton(onPressed: onTap, child: Text(action!, style: TextStyle(color: color, fontWeight: FontWeight.w800))),
          ],
        ]),
      );
}
