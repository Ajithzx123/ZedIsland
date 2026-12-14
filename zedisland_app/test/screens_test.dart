import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:get/get.dart';
import 'package:zedisland/app/theme/app_theme.dart';
import 'package:zedisland/data/models/island_state.dart';
import 'package:zedisland/data/repositories/island_repository.dart';
import 'package:zedisland/features/dashboard/dashboard_screen.dart';
import 'package:zedisland/features/island/island_controller.dart';
import 'package:zedisland/features/onboarding/onboarding_controller.dart';
import 'package:zedisland/features/onboarding/onboarding_screen.dart';
import 'package:zedisland/features/settings/apps_controller.dart';
import 'package:zedisland/features/settings/apps_screen.dart';

import 'fakes.dart';

Future<void> pump(WidgetTester t, Widget home, FakeIslandRepository repo) async {
  Get.reset();
  Get.put<IslandRepository>(repo);
  Get.put(IslandController(repo));
  await t.pumpWidget(GetMaterialApp(theme: buildTheme(), home: home));
  await t.pump(const Duration(milliseconds: 50));
}

void main() {
  testWidgets('dashboard: running island in standard mode suggests enhanced touch', (t) async {
    final repo = FakeIslandRepository(stateWith(
      running: true,
      mode: IslandMode.standard,
      permissions: const PermissionStates(overlay: true, notificationAccess: true),
    ));
    await pump(t, const DashboardScreen(), repo);
    expect(find.text('Island is on'), findsOneWidget);
    expect(find.text('Island sits under the status bar'), findsOneWidget);
    expect(find.text('Standard: below the status bar'), findsOneWidget);
    await t.pumpWidget(const SizedBox());
  });

  testWidgets('dashboard: missing overlay permission blocks the island and says so', (t) async {
    await pump(t, const DashboardScreen(), FakeIslandRepository(stateWith()));
    expect(find.text('Island is off'), findsOneWidget);
    expect(find.text('The island cannot be shown'), findsOneWidget);
    await t.pumpWidget(const SizedBox());
  });

  testWidgets('dashboard: alignment alert appears only when a check is needed', (t) async {
    await pump(t, const DashboardScreen(),
        FakeIslandRepository(stateWith(permissions: const PermissionStates(overlay: true), action: 'ASK_CHECK')));
    expect(find.text('Line the island up with your camera'), findsOneWidget);
    expect(find.text('Align manually'), findsWidgets);
    await t.pumpWidget(const SizedBox());
  });

  testWidgets('onboarding: welcome leads to the overlay step with its action', (t) async {
    final repo = FakeIslandRepository(stateWith());
    Get.reset();
    Get.put<IslandRepository>(repo);
    final island = Get.put(IslandController(repo));
    Get.put(OnboardingController(island, FakeAppPrefs()));
    await t.pumpWidget(GetMaterialApp(theme: buildTheme(), home: const OnboardingScreen()));
    await t.pump(const Duration(milliseconds: 50));
    expect(find.text('Get started'), findsOneWidget);
    await t.tap(find.text('Get started'));
    await t.pump(const Duration(milliseconds: 400));
    expect(find.text('Allow display over other apps'), findsOneWidget);
    expect(find.text('Skip for now'), findsNothing); // overlay is mandatory
    await t.tap(find.text('Allow display over other apps'));
    expect(repo.calls, contains('open:overlay'));
    await t.pumpWidget(const SizedBox());
  });

  testWidgets('apps: lists apps, toggles previews and opens banner settings', (t) async {
    final repo = FakeIslandRepository(stateWith())
      ..apps = [const KnownApp(package: 'com.whatsapp', label: 'WhatsApp', blocked: false)];
    Get.reset();
    Get.put<IslandRepository>(repo);
    Get.put(AppsController(repo));
    await t.pumpWidget(GetMaterialApp(theme: buildTheme(), home: const AppsScreen()));
    await t.pump(const Duration(milliseconds: 100));
    expect(find.text('WhatsApp'), findsOneWidget);
    await t.tap(find.byType(Switch));
    await t.pump();
    expect(repo.calls, contains('block:com.whatsapp:true'));
    await t.tap(find.text('System banner settings'));
    expect(repo.calls, contains('banner:com.whatsapp'));
    await t.pumpWidget(const SizedBox());
  });
}
