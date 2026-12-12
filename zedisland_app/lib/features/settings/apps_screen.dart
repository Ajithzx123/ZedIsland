import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:get/get.dart';

import '../../app/theme/app_theme.dart';
import 'apps_controller.dart';

class AppsScreen extends GetView<AppsController> {
  const AppsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Message previews by app')),
      body: Obx(() {
        if (controller.loading.value) return const Center(child: CircularProgressIndicator());
        return ListView(
          padding: const EdgeInsets.fromLTRB(20, 4, 20, 32),
          children: [
            const Text(
              'Apps appear here after they send a notification.\n'
              'The switch controls island previews. "System banner" opens the app\'s own notification settings, '
              'where you can turn off its pop-up so only the island shows the message.',
              style: TextStyle(color: ZedColors.muted, height: 1.4),
            ),
            const SizedBox(height: 16),
            if (controller.apps.isEmpty)
              const Card(
                child: Padding(
                  padding: EdgeInsets.all(20),
                  child: Text('No apps yet. They will show up when they send their first notification.',
                      style: TextStyle(color: ZedColors.muted)),
                ),
              ),
            for (final app in controller.apps) ...[
              Card(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(14, 12, 8, 8),
                  child: Column(children: [
                    Row(children: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(10),
                        child: app.icon == null
                            ? const SizedBox(width: 40, height: 40, child: Icon(Icons.apps_rounded))
                            : Image.memory(Uint8List.fromList(app.icon!), width: 40, height: 40),
                      ),
                      const SizedBox(width: 14),
                      Expanded(child: Text(app.label, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
                      Switch(value: !app.blocked, onChanged: (v) => controller.setAllowed(app, v)),
                    ]),
                    Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton.icon(
                        onPressed: () => controller.openBannerSettings(app),
                        icon: const Icon(Icons.open_in_new_rounded, size: 16),
                        label: const Text('System banner settings'),
                      ),
                    ),
                  ]),
                ),
              ),
              const SizedBox(height: 10),
            ],
          ],
        );
      }),
    );
  }
}
