import 'package:flutter/material.dart';
import 'package:get/get.dart';

import 'app/app.dart';
import 'core/platform/app_prefs.dart';
import 'data/repositories/island_repository.dart';
import 'data/repositories/native_island_repository.dart';
import 'features/island/island_controller.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final prefs = await SharedAppPrefs.load();
  Get.put<AppPrefs>(prefs);
  Get.put<IslandRepository>(NativeIslandRepository());
  Get.put(IslandController(Get.find<IslandRepository>()), permanent: true);
  runApp(ZedApp(initialRoute: prefs.onboardingDone ? '/home' : '/onboarding'));
}
