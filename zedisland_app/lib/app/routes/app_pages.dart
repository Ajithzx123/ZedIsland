import 'package:get/get.dart';

import '../../core/platform/app_prefs.dart';
import '../../data/repositories/island_repository.dart';
import '../../features/calibration/calibration_controller.dart';
import '../../features/calibration/calibration_screen.dart';
import '../../features/dashboard/dashboard_screen.dart';
import '../../features/island/island_controller.dart';
import '../../features/onboarding/onboarding_controller.dart';
import '../../features/onboarding/onboarding_screen.dart';
import '../../features/permissions/permission_center_screen.dart';
import '../../features/settings/apps_controller.dart';
import '../../features/settings/apps_screen.dart';
import '../../features/settings/settings_screen.dart';

class AppPages {
  static final pages = <GetPage>[
    GetPage(
      name: '/onboarding',
      page: () => const OnboardingScreen(),
      binding: BindingsBuilder(() {
        Get.put(OnboardingController(Get.find<IslandController>(), Get.find<AppPrefs>()));
      }),
    ),
    GetPage(name: '/home', page: () => const DashboardScreen()),
    GetPage(
      name: '/calibration',
      page: () => const CalibrationScreen(),
      binding: BindingsBuilder(() {
        final args = Get.arguments;
        Get.put(CalibrationController(Get.find<IslandRepository>(), manual: args is Map && args['manual'] == true));
      }),
    ),
    GetPage(name: '/permissions', page: () => const PermissionCenterScreen()),
    GetPage(name: '/settings', page: () => const SettingsScreen()),
    GetPage(
      name: '/apps',
      page: () => const AppsScreen(),
      binding: BindingsBuilder(() {
        Get.put(AppsController(Get.find<IslandRepository>()));
      }),
    ),
  ];
}
