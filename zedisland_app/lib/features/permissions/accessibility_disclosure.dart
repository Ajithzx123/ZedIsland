import 'package:flutter/material.dart';

import '../../app/theme/app_theme.dart';

/// Prominent in-app disclosure required by Google Play before sending users to Accessibility settings.
/// Must be shown on its own, not combined with other text, and needs an explicit choice.
Future<bool> showAccessibilityDisclosure(BuildContext context) async {
  final ok = await showDialog<bool>(
    context: context,
    barrierDismissible: false,
    builder: (_) => AlertDialog(
      backgroundColor: ZedColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
      title: const Text('Accessibility permission'),
      content: const Text(
        'ZedIsland uses the Accessibility Service for one purpose only: to draw the island above the '
        'status bar so you can tap it right on the camera.\n\n'
        'It does not read what is on your screen, your passwords or your messages, and it does not '
        'perform actions for you.\n\n'
        'You can turn it off at any time in Android settings. The island still works without it, '
        'but sits below the status bar.',
        style: TextStyle(height: 1.4, color: ZedColors.muted),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('No thanks')),
        TextButton(onPressed: () => Navigator.pop(context, true), child: const Text('Agree and continue')),
      ],
    ),
  );
  return ok == true;
}
