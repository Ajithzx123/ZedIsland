import 'package:flutter/material.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import '../../core/widgets/zed_widgets.dart';
import '../../data/models/island_state.dart';
import '../island/island_controller.dart';

class SettingsScreen extends GetView<IslandController> {
  const SettingsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: Obx(() {
        final s = controller.state.value;
        return ListView(
          padding: const EdgeInsets.fromLTRB(20, 0, 20, 32),
          children: [
            const SectionTitle('Charging ring'),
            Card(
              child: RadioGroup<ChargingRing>(
                groupValue: s.chargingRing,
                onChanged: (x) => controller.setChargingRing(x!),
                child: Column(children: [
                  for (final v in ChargingRing.values)
                    RadioListTile<ChargingRing>(
                      value: v,
                      title: Text(v.label, style: const TextStyle(fontWeight: FontWeight.w600)),
                      subtitle: Text(v.hint, style: const TextStyle(color: ZedColors.muted)),
                      activeColor: ZedColors.accent,
                    ),
                ]),
              ),
            ),
            const Padding(
              padding: EdgeInsets.fromLTRB(6, 10, 6, 0),
              child: Text('Long-press the island to hide the ring until you plug in again.',
                  style: TextStyle(color: ZedColors.muted, fontSize: 13)),
            ),
            const SectionTitle('Messages'),
            Card(
              child: Column(children: [
                SwitchListTile(
                  value: s.messagesEnabled,
                  onChanged: s.permissions.notificationAccess ? controller.setMessagesEnabled : null,
                  title: const Text('Message previews', style: TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: Text(
                    s.permissions.notificationAccess ? 'Show new messages in the island' : 'Needs notification access',
                    style: const TextStyle(color: ZedColors.muted),
                  ),
                ),
                const Divider(height: 1),
                ListTile(
                  title: const Text('Choose apps', style: TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: const Text('And turn off their system banners', style: TextStyle(color: ZedColors.muted)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () => Get.toNamed('/apps'),
                ),
              ]),
            ),
            const SectionTitle('Position'),
            Card(
              child: ListTile(
                title: const Text('Camera alignment', style: TextStyle(fontWeight: FontWeight.w600)),
                subtitle: Text(
                  s.calibration.source.isEmpty ? 'Fit the island to your camera' : 'Source: ${_source(s.calibration.source)}',
                  style: const TextStyle(color: ZedColors.muted),
                ),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: controller.openCalibration,
              ),
            ),
            const SizedBox(height: 10),
            Card(
              child: ListTile(
                title: const Text('Align manually', style: TextStyle(fontWeight: FontWeight.w600)),
                subtitle: const Text('Drag the island onto your camera', style: TextStyle(color: ZedColors.muted)),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => controller.openCalibration(manual: true),
              ),
            ),
            const SectionTitle('Gestures'),
            const Card(
              child: Padding(
                padding: EdgeInsets.all(16),
                child: Text(
                  'Tap: open the player\nSwipe up on the player: close it\nSwipe the music pill sideways: hide it\n'
                  'Long-press: hide or show the charging ring\nTap or swipe a message: open the app or dismiss',
                  style: TextStyle(color: ZedColors.muted, height: 1.6),
                ),
              ),
            ),
            const SectionTitle('Developer'),
            Card(
              child: ListTile(
                title: const Text('Native test panel', style: TextStyle(fontWeight: FontWeight.w600)),
                subtitle: const Text('The original spike controls', style: TextStyle(color: ZedColors.muted)),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => controller.repo.openDebugPanel(),
              ),
            ),
          ],
        );
      }),
    );
  }

  static String _source(String s) => switch (s) {
        'LOCAL' => 'your adjustment',
        'PROFILE_EXACT' || 'PROFILE_MODEL' => 'known device profile',
        'ANDROID' => 'detected by Android',
        _ => 'estimated',
      };
}
