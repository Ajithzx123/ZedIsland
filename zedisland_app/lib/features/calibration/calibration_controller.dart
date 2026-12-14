import 'dart:async';

import 'package:flutter/services.dart';
import 'package:get/get.dart';

import '../../data/models/island_state.dart';
import '../../data/repositories/island_repository.dart';

/// Drives the alignment screen. Every change goes to the native session, which moves the real island
/// instantly; the snapshot it returns is only used to show numbers.
class CalibrationController extends GetxController {
  CalibrationController(this.repo, {this.manual = false});

  final IslandRepository repo;
  /// Opened from "Align manually": skip the review question and start in adjust mode.
  final bool manual;
  final snapshot = Rxn<CalibrationSnapshot>();
  final coarse = false.obs; // 1 px steps, or 4 px
  final showShape = false.obs; // separate width/height for non-round cameras
  final busy = false.obs;
  Future<void> _queue = Future.value();

  double get step => coarse.value ? 4 : 1;
  bool get adjusting => snapshot.value?.adjusting == true;

  @override
  void onInit() {
    super.onInit();
    _run(() async {
      snapshot.value = await repo.calibrationBegin();
      if (manual) snapshot.value = await repo.calibrationAdjust();
    });
  }

  // Drag-to-move: finger movement arrives faster than native round trips, so whole pixels are
  // accumulated and flushed one batch at a time (the fraction carries over).
  double _dragX = 0, _dragY = 0;
  bool _flushing = false;

  /// Moves the island by a finger drag, in physical pixels.
  void dragPx(double dx, double dy) {
    _dragX += dx;
    _dragY += dy;
    if (!_flushing) _flush();
  }

  Future<void> _flush() async {
    _flushing = true;
    while (_dragX.abs() >= 1 || _dragY.abs() >= 1) {
      final x = _dragX.truncateToDouble(), y = _dragY.truncateToDouble();
      _dragX -= x;
      _dragY -= y;
      await _run(() async => snapshot.value = await repo.calibrationNudge(dx: x, dy: y));
    }
    _flushing = false;
  }

  /// Calls are serialized so quick taps always reach native in order.
  Future<void> _run(Future<void> Function() job) {
    _queue = _queue.then((_) => job()).catchError((_) {});
    return _queue;
  }

  Future<void> startAdjust() => _run(() async => snapshot.value = await repo.calibrationAdjust());

  Future<void> move(double dx, double dy) => _nudge(dx: dx * step, dy: dy * step);
  Future<void> resize(double dir) => _nudge(dw: dir * step, dh: dir * step);
  Future<void> resizeWidth(double dir) => _nudge(dw: dir * step);
  Future<void> resizeHeight(double dir) => _nudge(dh: dir * step);

  Future<void> _nudge({double dx = 0, double dy = 0, double dw = 0, double dh = 0}) {
    HapticFeedback.selectionClick();
    return _run(() async => snapshot.value = await repo.calibrationNudge(dx: dx, dy: dy, dw: dw, dh: dh));
  }

  Future<void> reset() => _run(() async => snapshot.value = await repo.calibrationReset());

  /// "Even ring: looks good" (also saves a draft if the user was adjusting).
  Future<void> accept() async {
    await _run(() async => snapshot.value = adjusting ? await repo.calibrationSave() : await repo.calibrationAccept());
    _close();
  }

  Future<void> save() async {
    await _run(() async => snapshot.value = await repo.calibrationSave());
    // Close first: while a snackbar is open, Get.back() only dismisses the snackbar.
    _close();
    if (Get.context != null) {
      Get.snackbar('Saved', 'Your island position is saved on this phone.', snackPosition: SnackPosition.BOTTOM);
    }
  }

  /// Leave without saving: the native session drops the draft when the screen closes.
  void discardAndClose() => _close();

  void _close() {
    if (Get.key.currentState?.canPop() ?? false) Get.back(result: true);
  }

  @override
  void onClose() {
    // Leaves the session: the red preview goes away and an unsaved draft is discarded.
    repo.calibrationEnd();
    super.onClose();
  }
}
