import 'package:get/get.dart';

import '../../data/models/island_state.dart';
import '../../data/repositories/island_repository.dart';

class AppsController extends GetxController {
  AppsController(this.repo);
  final IslandRepository repo;
  final apps = <KnownApp>[].obs;
  final loading = true.obs;

  @override
  void onInit() {
    super.onInit();
    load();
  }

  Future<void> load() async {
    loading.value = true;
    try {
      apps.assignAll(await repo.knownApps());
    } finally {
      loading.value = false;
    }
  }

  Future<void> setAllowed(KnownApp app, bool allowed) async {
    final i = apps.indexWhere((a) => a.package == app.package);
    if (i >= 0) apps[i] = app.copyWith(blocked: !allowed);
    await repo.setAppBlocked(app.package, !allowed);
  }

  Future<void> openBannerSettings(KnownApp app) => repo.openAppNotificationSettings(app.package);
}
