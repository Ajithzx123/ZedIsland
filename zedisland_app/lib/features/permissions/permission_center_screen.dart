import 'package:flutter/material.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import '../../core/widgets/zed_widgets.dart';
import '../../data/models/island_state.dart';
import '../island/island_controller.dart';
import 'accessibility_disclosure.dart';
import 'permission_item.dart';

class PermissionCenterScreen extends GetView<IslandController> {
  const PermissionCenterScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Permissions')),
      body: Obx(() {
        final p = controller.permissions;
        return ListView(
          padding: const EdgeInsets.fromLTRB(20, 4, 20, 32),
          children: [
            const Padding(
              padding: EdgeInsets.only(bottom: 16),
              child: Text(
                'ZedIsland only asks for what each feature needs. Nothing here is uploaded.',
                style: TextStyle(color: ZedColors.muted, height: 1.4),
              ),
            ),
            for (final item in PermissionItem.all) ...[
              _PermissionCard(
                item: item,
                granted: item.isGranted(p),
                onTap: () async {
                  if (item.kind.name == 'accessibility' && !await showAccessibilityDisclosure(context)) return;
                  controller.openPermission(item.kind);
                },
              ),
              const SizedBox(height: 12),
            ],
            if (!p.postNotifications)
              _PostNotificationsCard(onTap: controller.requestPostNotifications),
            const SizedBox(height: 4),
            OutlinedButton(
              onPressed: () => Get.dialog(AlertDialog(
                backgroundColor: ZedColors.surface,
                title: const Text('Switch is greyed out?'),
                content: const Text(
                  'If Android says "Restricted setting", open ZedIsland in Settings → Apps, tap the three dots, '
                  'choose "Allow restricted settings", then try again.',
                  style: TextStyle(color: ZedColors.muted, height: 1.4),
                ),
                actions: [
                  TextButton(onPressed: Get.back, child: const Text('Close')),
                  TextButton(
                    onPressed: () {
                      Get.back();
                      controller.openPermission(_appDetails);
                    },
                    child: const Text('Open app settings'),
                  ),
                ],
              )),
              child: const Text('A switch is greyed out'),
            ),
          ],
        );
      }),
    );
  }
}

const _appDetails = PermissionKind.appDetails;

class _PermissionCard extends StatelessWidget {
  const _PermissionCard({required this.item, required this.granted, required this.onTap});
  final PermissionItem item;
  final bool granted;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(children: [
                IconBadge(item.icon, color: granted ? ZedColors.good : ZedColors.accent),
                const SizedBox(width: 12),
                Expanded(child: Text(item.title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
                StatusChip(
                  granted ? 'On' : (item.required ? 'Required' : 'Off'),
                  color: granted ? ZedColors.good : (item.required ? ZedColors.warn : ZedColors.muted),
                ),
              ]),
              const SizedBox(height: 10),
              Text(item.why, style: const TextStyle(color: ZedColors.muted, height: 1.4)),
              if (!granted) ...[
                const SizedBox(height: 14),
                OutlinedButton(onPressed: onTap, child: const Text('Open settings')),
              ] else
                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton(onPressed: onTap, child: const Text('Manage')),
                ),
            ],
          ),
        ),
      );
}

class _PostNotificationsCard extends StatelessWidget {
  const _PostNotificationsCard({required this.onTap});
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: const [
              IconBadge(Icons.notifications_none_rounded),
              SizedBox(width: 12),
              Expanded(child: Text('Status notification', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
              StatusChip('Off', color: ZedColors.muted),
            ]),
            const SizedBox(height: 10),
            const Text('Android shows a small ongoing notification while the island runs.',
                style: TextStyle(color: ZedColors.muted, height: 1.4)),
            const SizedBox(height: 14),
            OutlinedButton(onPressed: onTap, child: const Text('Allow')),
          ]),
        ),
      );
}
