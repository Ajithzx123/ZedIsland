import 'package:flutter/material.dart';

import '../../data/models/island_state.dart';

class PermissionItem {
  const PermissionItem({
    required this.kind,
    required this.title,
    required this.why,
    required this.icon,
    required this.required,
    required this.isGranted,
  });

  final PermissionKind kind;
  final String title;
  final String why;
  final IconData icon;
  final bool required;
  final bool Function(PermissionStates) isGranted;

  static final all = <PermissionItem>[
    PermissionItem(
      kind: PermissionKind.overlay,
      title: 'Display over other apps',
      why: 'Lets the island appear around your camera. Required.',
      icon: Icons.layers_rounded,
      required: true,
      isGranted: (p) => p.overlay,
    ),
    PermissionItem(
      kind: PermissionKind.notificationAccess,
      title: 'Notification access',
      why: 'Reads what is playing for the music island and shows message previews. Everything stays on your phone.',
      icon: Icons.notifications_active_rounded,
      required: false,
      isGranted: (p) => p.notificationAccess,
    ),
    PermissionItem(
      kind: PermissionKind.accessibility,
      title: 'Enhanced touch',
      why: 'Draws the island above the status bar so you can tap it on the camera. Does not read your screen.',
      icon: Icons.touch_app_rounded,
      required: false,
      isGranted: (p) => p.accessibility,
    ),
    PermissionItem(
      kind: PermissionKind.batteryOptimization,
      title: 'Keep running in background',
      why: 'Some phones stop background apps. Exempting ZedIsland keeps the island alive.',
      icon: Icons.battery_charging_full_rounded,
      required: false,
      isGranted: (p) => p.batteryOptimizationIgnored,
    ),
  ];
}
