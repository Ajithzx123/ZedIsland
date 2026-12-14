import 'dart:async';

import 'package:zedisland/core/platform/app_prefs.dart';
import 'package:zedisland/data/models/island_state.dart';
import 'package:zedisland/data/repositories/island_repository.dart';

class FakeIslandRepository implements IslandRepository {
  FakeIslandRepository([IslandState? initial]) : state = initial ?? const IslandState();

  IslandState state;
  final _events = StreamController<IslandState>.broadcast();
  final calls = <String>[];
  bool startFails = false;
  List<KnownApp> apps = [];

  void push(IslandState s) {
    state = s;
    _events.add(s);
  }

  @override
  Future<IslandState> getState() async => state;
  @override
  Stream<IslandState> watch() => _events.stream;
  @override
  Future<void> startIsland() async {
    calls.add('start');
    if (startFails) throw Exception('no overlay');
  }

  @override
  Future<void> stopIsland() async => calls.add('stop');
  @override
  Future<void> updateConfig({ChargingRing? chargingRing, bool? messagesEnabled}) async =>
      calls.add('config:${chargingRing?.wire}:$messagesEnabled');
  @override
  Future<List<KnownApp>> knownApps() async => apps;
  @override
  Future<void> setAppBlocked(String package, bool blocked) async => calls.add('block:$package:$blocked');
  @override
  Future<void> openPermissionSettings(PermissionKind kind) async => calls.add('open:${kind.name}');
  @override
  Future<void> requestPostNotifications() async => calls.add('postNotifications');
  CalibrationSnapshot snap = const CalibrationSnapshot(
    source: 'PROFILE_EXACT', action: 'ASK_CHECK', reason: '', adjusting: false,
    holeCenterX: 105, holeCenterY: 73, holeWidth: 94, holeHeight: 94,
    screenWidth: 1080, screenHeight: 2400, density: 3, device: 'realme RMX2170',
  );
  double _w = 94, _cx = 105, _cy = 73;

  CalibrationSnapshot _snap({bool? adjusting, String? action}) => snap = CalibrationSnapshot(
        source: snap.source, action: action ?? snap.action, reason: snap.reason, adjusting: adjusting ?? snap.adjusting,
        holeCenterX: _cx, holeCenterY: _cy, holeWidth: _w, holeHeight: _w,
        screenWidth: 1080, screenHeight: 2400, density: 3, device: snap.device,
      );

  @override
  Future<CalibrationSnapshot> calibrationBegin() async { calls.add('cal:begin'); return _snap(adjusting: false); }
  @override
  Future<CalibrationSnapshot> calibrationAdjust() async { calls.add('cal:adjust'); return _snap(adjusting: true); }
  @override
  Future<CalibrationSnapshot> calibrationNudge({double dx = 0, double dy = 0, double dw = 0, double dh = 0}) async {
    calls.add('cal:nudge:$dx,$dy,$dw,$dh');
    _cx += dx; _cy += dy; _w += dw;
    return _snap(adjusting: true);
  }
  @override
  Future<CalibrationSnapshot> calibrationReset() async { calls.add('cal:reset'); _cx = 105; _cy = 73; _w = 94; return _snap(adjusting: true); }
  @override
  Future<CalibrationSnapshot> calibrationAccept() async { calls.add('cal:accept'); return _snap(adjusting: false, action: 'START'); }
  @override
  Future<CalibrationSnapshot> calibrationSave() async { calls.add('cal:save'); return _snap(adjusting: false, action: 'START'); }
  @override
  Future<void> calibrationEnd() async => calls.add('cal:end');
  @override
  Future<void> openAppNotificationSettings(String package) async => calls.add('banner:$package');
  @override
  Future<void> openDebugPanel() async => calls.add('debug');
}

class FakeAppPrefs implements AppPrefs {
  @override
  bool onboardingDone = false;
  @override
  Future<void> setOnboardingDone(bool v) async => onboardingDone = v;
}

IslandState stateWith({
  bool running = false,
  IslandMode mode = IslandMode.stopped,
  PermissionStates permissions = const PermissionStates(),
  ChargingRing ring = ChargingRing.always,
  bool messages = true,
  String action = 'START',
}) =>
    IslandState(
      islandRunning: running,
      mode: mode,
      permissions: permissions,
      chargingRing: ring,
      messagesEnabled: messages,
      calibration: CalibrationInfo(source: 'ANDROID', action: action, reason: ''),
      deviceName: 'realme RMX2170',
    );
