import 'package:flutter_test/flutter_test.dart';
import 'package:get/get.dart';
import 'package:zedisland/data/models/island_state.dart';
import 'package:zedisland/features/island/island_controller.dart';
import 'package:zedisland/features/onboarding/onboarding_controller.dart';

import 'fakes.dart';

void main() {
  setUp(Get.reset);
  TestWidgetsFlutterBinding.ensureInitialized();

  Future<IslandController> island(FakeIslandRepository repo) async {
    final c = IslandController(repo);
    Get.put(c);
    await Future<void>.delayed(Duration.zero);
    return c;
  }

  test('loads the native state and follows pushed updates', () async {
    final repo = FakeIslandRepository(stateWith());
    final c = await island(repo);
    expect(c.ready.value, isTrue);
    expect(c.state.value.islandRunning, isFalse);
    repo.push(stateWith(running: true, mode: IslandMode.standard));
    await Future<void>.delayed(Duration.zero);
    expect(c.state.value.islandRunning, isTrue);
    expect(c.isEnhanced, isFalse);
  });

  test('changing settings updates the UI immediately and tells native', () async {
    final repo = FakeIslandRepository(stateWith());
    final c = await island(repo);
    await c.setChargingRing(ChargingRing.off);
    await c.setMessagesEnabled(false);
    expect(c.state.value.chargingRing, ChargingRing.off);
    expect(c.state.value.messagesEnabled, isFalse);
    expect(repo.calls, ['config:OFF:null', 'config:null:false']);
  });

  test('starting without overlay permission reports an error', () async {
    final repo = FakeIslandRepository(stateWith())..startFails = true;
    final c = await island(repo);
    expect(await c.startIsland(), isFalse);
    expect(c.error.value, contains('Display over other apps'));
  });

  group('onboarding', () {
    test('only the overlay permission is mandatory', () {
      const none = PermissionStates();
      expect(OnboardingController.isSatisfied(OnboardingStep.overlay, none), isFalse);
      expect(OnboardingController.isSatisfied(OnboardingStep.notifications, none), isFalse);
      expect(OnboardingController.isSatisfied(OnboardingStep.welcome, none), isTrue);
      expect(OnboardingController.isSatisfied(OnboardingStep.alignment, none), isTrue);
    });

    test('skip is offered for optional steps only', () async {
      final c = await island(FakeIslandRepository(stateWith()));
      final o = OnboardingController(c, FakeAppPrefs());
      o.step.value = OnboardingStep.overlay;
      expect(o.canSkip, isFalse);
      o.step.value = OnboardingStep.notifications;
      expect(o.canSkip, isTrue);
      o.step.value = OnboardingStep.enhanced;
      expect(o.canSkip, isTrue);
    });

    test('granting a permission in settings advances the flow by itself', () async {
      final repo = FakeIslandRepository(stateWith());
      final c = await island(repo);
      final o = Get.put(OnboardingController(c, FakeAppPrefs()));
      o.step.value = OnboardingStep.overlay;
      repo.push(stateWith(permissions: const PermissionStates(overlay: true)));
      await Future<void>.delayed(const Duration(milliseconds: 700));
      expect(o.step.value, OnboardingStep.notifications);
    });

    test('finishing saves the flag and starts the island when allowed', () async {
      final repo = FakeIslandRepository(stateWith(permissions: const PermissionStates(overlay: true)));
      final c = await island(repo);
      final prefs = FakeAppPrefs();
      final o = OnboardingController(c, prefs);
      // Get.offAllNamed needs an app; only the observable effects are checked here.
      try {
        await o.finish();
      } catch (_) {}
      expect(prefs.onboardingDone, isTrue);
      expect(repo.calls, contains('start'));
    });
  });
}
