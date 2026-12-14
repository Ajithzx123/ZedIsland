import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:get/get.dart';

import '../../data/models/island_state.dart';
import '../../data/repositories/island_repository.dart';

/// Single source of truth for what the native island is doing. Pure UI state: it only mirrors the
/// native snapshot and sends commands; nothing here is needed for the island to keep running.
class IslandController extends GetxController with WidgetsBindingObserver {
  IslandController(this.repo);

  final IslandRepository repo;
  final state = const IslandState().obs;
  final ready = false.obs;
  final error = RxnString();
  StreamSubscription<IslandState>? _sub;

  PermissionStates get permissions => state.value.permissions;

  /// Island is shown above the status bar (needs the accessibility overlay).
  bool get isEnhanced => state.value.mode == IslandMode.enhanced;

  @override
  void onInit() {
    super.onInit();
    WidgetsBinding.instance.addObserver(this);
    _load();
  }

  Future<void> _load() async {
    try {
      state.value = await repo.getState();
      ready.value = true;
      _sub = repo.watch().listen((s) => state.value = s, onError: (_) {});
    } catch (e) {
      error.value = 'Could not reach the island service';
      ready.value = true;
    }
  }

  @override
  Future<void> refresh() async {
    try {
      state.value = await repo.getState();
    } catch (_) {}
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) refresh();
  }

  Future<bool> startIsland() async {
    try {
      await repo.startIsland();
      error.value = null;
      return true;
    } catch (_) {
      error.value = 'Allow "Display over other apps" first';
      return false;
    }
  }

  Future<void> stopIsland() => repo.stopIsland();

  Future<void> setChargingRing(ChargingRing v) async {
    state.value = state.value.copyWith(chargingRing: v);
    await repo.updateConfig(chargingRing: v);
  }

  Future<void> setMessagesEnabled(bool v) async {
    state.value = state.value.copyWith(messagesEnabled: v);
    await repo.updateConfig(messagesEnabled: v);
  }

  Future<void> openPermission(PermissionKind k) => repo.openPermissionSettings(k);
  Future<void> requestPostNotifications() => repo.requestPostNotifications();
  /// Opens the Flutter alignment screen (the real island previews the changes live).
  /// [manual] skips the "does it look right?" review and goes straight to moving the island by hand.
  void openCalibration({bool manual = false}) => Get.toNamed('/calibration', arguments: {'manual': manual});

  @override
  void onClose() {
    WidgetsBinding.instance.removeObserver(this);
    _sub?.cancel();
    super.onClose();
  }
}
