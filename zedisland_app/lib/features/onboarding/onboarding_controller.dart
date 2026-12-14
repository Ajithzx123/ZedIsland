import 'package:get/get.dart';

import '../../core/platform/app_prefs.dart';
import '../../data/models/island_state.dart';
import '../island/island_controller.dart';

enum OnboardingStep { welcome, overlay, notifications, enhanced, alignment, done }

class OnboardingController extends GetxController {
  OnboardingController(this.island, this.prefs);

  final IslandController island;
  final AppPrefs prefs;
  final step = OnboardingStep.welcome.obs;
  Worker? _worker;

  static bool isSatisfied(OnboardingStep s, PermissionStates p) => switch (s) {
        OnboardingStep.overlay => p.overlay,
        OnboardingStep.notifications => p.notificationAccess,
        OnboardingStep.enhanced => p.accessibility,
        _ => true,
      };

  bool get satisfied => isSatisfied(step.value, island.permissions);

  /// Only the overlay is mandatory; the rest can be skipped and set up later.
  bool get canSkip => step.value == OnboardingStep.notifications || step.value == OnboardingStep.enhanced;

  int get index => step.value.index;
  int get total => OnboardingStep.values.length;

  @override
  void onInit() {
    super.onInit();
    // A permission granted in system settings moves the flow forward by itself.
    _worker = ever<IslandState>(island.state, (s) {
      final st = step.value;
      if ({OnboardingStep.overlay, OnboardingStep.notifications, OnboardingStep.enhanced}.contains(st) &&
          isSatisfied(st, s.permissions)) {
        Future.delayed(const Duration(milliseconds: 500), () {
          if (step.value == st) next();
        });
      }
    });
  }

  void next() {
    if (step.value.index < OnboardingStep.values.length - 1) {
      step.value = OnboardingStep.values[step.value.index + 1];
    }
  }

  void back() {
    if (step.value.index > 0) step.value = OnboardingStep.values[step.value.index - 1];
  }

  Future<void> finish() async {
    await prefs.setOnboardingDone(true);
    if (island.permissions.overlay) await island.startIsland();
    Get.offAllNamed('/home');
  }

  @override
  void onClose() {
    _worker?.dispose();
    super.onClose();
  }
}
