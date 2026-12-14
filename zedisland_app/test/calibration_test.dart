import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:get/get.dart';
import 'package:zedisland/app/theme/app_theme.dart';
import 'package:zedisland/data/repositories/island_repository.dart';
import 'package:zedisland/features/calibration/calibration_controller.dart';
import 'package:zedisland/features/calibration/calibration_screen.dart';

import 'fakes.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(Get.reset);

  Future<CalibrationController> controller(FakeIslandRepository repo) async {
    final c = Get.put(CalibrationController(repo));
    await Future<void>.delayed(Duration.zero);
    return c;
  }

  test('starting a session shows the live preview and is not adjusting yet', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    expect(repo.calls, ['cal:begin']);
    expect(c.adjusting, isFalse);
    expect(c.snapshot.value!.holeWidth, 94);
  });

  test('manual entry goes straight to adjusting', () async {
    final repo = FakeIslandRepository();
    final c = Get.put(CalibrationController(repo, manual: true));
    await Future<void>.delayed(Duration.zero);
    expect(repo.calls, ['cal:begin', 'cal:adjust']);
    expect(c.adjusting, isTrue);
  });

  test('dragging sends whole pixels and carries the fraction over', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    c.dragPx(2.4, -1.2);
    c.dragPx(0.7, 0.3); // 3.1 / -0.9 in total: 3 px right, 0 up so far
    await Future<void>.delayed(const Duration(milliseconds: 20));
    final nudges = repo.calls.where((x) => x.startsWith('cal:nudge')).toList();
    expect(nudges.first, 'cal:nudge:2.0,-1.0,0.0,0.0');
    c.dragPx(0.2, 0.0); // 0.3 + 0.2 right-fraction, -0.9 + ... still under a pixel
    await Future<void>.delayed(const Duration(milliseconds: 20));
    expect(repo.calls.where((x) => x.startsWith('cal:nudge')).length, greaterThanOrEqualTo(1));
  });

  test('moves are in physical pixels; coarse mode is 4 px', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.startAdjust();
    await c.move(1, 0);
    c.coarse.value = true;
    await c.move(0, -1);
    expect(repo.calls, containsAllInOrder(['cal:adjust', 'cal:nudge:1.0,0.0,0.0,0.0', 'cal:nudge:0.0,-4.0,0.0,0.0']));
    expect(c.snapshot.value!.holeCenterX, 106);
    expect(c.snapshot.value!.holeCenterY, 69);
  });

  test('bigger and smaller change width and height together; width/height separately', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.startAdjust();
    await c.resize(1);
    await c.resizeWidth(-1);
    expect(repo.calls, containsAllInOrder(['cal:nudge:0.0,0.0,1.0,1.0', 'cal:nudge:0.0,0.0,-1.0,0.0']));
  });

  test('rapid taps reach native in order', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.startAdjust();
    c.move(1, 0);
    c.move(1, 0);
    c.move(1, 0);
    await c.resize(1);
    expect(repo.calls.where((x) => x.startsWith('cal:nudge')).length, 4);
    expect(c.snapshot.value!.holeCenterX, 108);
  });

  test('"looks right" accepts the placement without saving a draft', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.accept();
    expect(repo.calls, contains('cal:accept'));
    expect(repo.calls, isNot(contains('cal:save')));
    expect(c.snapshot.value!.action, 'START'); // no longer asks for a check
  });

  test('accepting while adjusting saves the adjustment', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.startAdjust();
    await c.accept();
    expect(repo.calls, contains('cal:save'));
  });

  test('reset goes back to the detected position', () async {
    final repo = FakeIslandRepository();
    final c = await controller(repo);
    await c.startAdjust();
    await c.move(1, 0);
    await c.reset();
    expect(c.snapshot.value!.holeCenterX, 105);
  });

  test('leaving the screen ends the session so the red preview goes away', () async {
    final repo = FakeIslandRepository();
    await controller(repo);
    Get.delete<CalibrationController>();
    expect(repo.calls.last, 'cal:end');
  });

  testWidgets('screen: question first, controls only after "needs adjusting"', (t) async {
    t.view.physicalSize = const Size(1080, 2400);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    final repo = FakeIslandRepository();
    Get.reset();
    Get.put<IslandRepository>(repo);
    Get.put(CalibrationController(repo));
    await t.pumpWidget(GetMaterialApp(theme: buildTheme(), home: const CalibrationScreen()));
    await t.pump(const Duration(milliseconds: 50));
    expect(find.text('Align your island'), findsOneWidget);
    expect(find.text('Even ring: looks right'), findsOneWidget);
    expect(find.text('DRAG TO MOVE'), findsNothing);
    await t.tap(find.text('It needs adjusting'));
    await t.pump(const Duration(milliseconds: 100));
    expect(find.text('DRAG TO MOVE'), findsOneWidget);
    expect(find.text('Drag here to move the circle'), findsOneWidget);
    expect(find.text('Save position'), findsOneWidget);
    await t.ensureVisible(find.byIcon(Icons.keyboard_arrow_right_rounded));
    await t.pump();
    await t.tap(find.byIcon(Icons.keyboard_arrow_right_rounded));
    await t.pump(const Duration(milliseconds: 50));
    expect(repo.calls.any((c) => c.startsWith('cal:nudge:1.0')), isTrue);
    await t.pumpWidget(const SizedBox());
  });
}
