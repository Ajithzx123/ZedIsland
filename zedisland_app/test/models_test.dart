import 'package:flutter_test/flutter_test.dart';
import 'package:zedisland/data/models/island_state.dart';

void main() {
  test('parses a native snapshot (contract v1)', () {
    final s = IslandState.fromMap({
      'schemaVersion': 1,
      'islandRunning': true,
      'mode': 'enhanced',
      'permissions': {
        'overlay': true,
        'notificationAccess': true,
        'accessibility': false,
        'postNotifications': true,
        'batteryOptimizationIgnored': false,
      },
      'config': {'chargingRing': 'PLUG_IN', 'messagesEnabled': false},
      'calibration': {'source': 'LOCAL', 'action': 'START', 'reason': 'user calibration'},
      'device': {'manufacturer': 'realme', 'model': 'RMX2170', 'api': 31},
    });
    expect(s.islandRunning, isTrue);
    expect(s.mode, IslandMode.enhanced);
    expect(s.permissions.overlay, isTrue);
    expect(s.permissions.accessibility, isFalse);
    expect(s.chargingRing, ChargingRing.plugIn);
    expect(s.messagesEnabled, isFalse);
    expect(s.calibration.needsCheck, isFalse);
    expect(s.deviceName, 'realme RMX2170');
  });

  test('missing or unknown fields fall back to safe defaults', () {
    final s = IslandState.fromMap({'mode': 'weird', 'config': {'chargingRing': 'nope'}});
    expect(s.mode, IslandMode.stopped);
    expect(s.chargingRing, ChargingRing.always);
    expect(s.messagesEnabled, isTrue);
    expect(s.permissions.overlay, isFalse);
  });

  test('ASK_CHECK means the user must confirm alignment', () {
    expect(CalibrationInfo.fromMap({'action': 'ASK_CHECK'}).needsCheck, isTrue);
    expect(CalibrationInfo.fromMap({'action': 'START_OFFER_CHECK'}).needsCheck, isFalse);
  });

  test('charging ring wire names match the native enum', () {
    expect(ChargingRing.values.map((e) => e.wire), ['ALWAYS', 'PLUG_IN', 'OFF']);
  });

  test('known app parses icon bytes and blocked flag', () {
    final a = KnownApp.fromMap({'package': 'com.whatsapp', 'label': 'WhatsApp', 'blocked': true, 'icon': [1, 2, 3]});
    expect(a.blocked, isTrue);
    expect(a.icon, [1, 2, 3]);
    expect(a.copyWith(blocked: false).blocked, isFalse);
  });
}
