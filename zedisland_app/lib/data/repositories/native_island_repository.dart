import 'package:flutter/services.dart';

import '../../core/constants/channels.dart';
import '../models/island_state.dart';
import 'island_repository.dart';

class NativeIslandRepository implements IslandRepository {
  static const _commands = MethodChannel(Channels.commands);
  static const _permissions = MethodChannel(Channels.permissions);
  static const _events = EventChannel(Channels.events);

  @override
  Future<IslandState> getState() async =>
      IslandState.fromMap(await _commands.invokeMethod<Map>('getState') ?? const {});

  @override
  Stream<IslandState> watch() => _events.receiveBroadcastStream().map((e) => IslandState.fromMap(e as Map));

  @override
  Future<void> startIsland() => _commands.invokeMethod('startIsland');

  @override
  Future<void> stopIsland() => _commands.invokeMethod('stopIsland');

  @override
  Future<void> updateConfig({ChargingRing? chargingRing, bool? messagesEnabled}) =>
      _commands.invokeMethod('updateConfig', {
        'schemaVersion': Channels.schemaVersion,
        'payload': {
          'chargingRing': ?chargingRing?.wire,
          'messagesEnabled': ?messagesEnabled,
        },
      });

  @override
  Future<List<KnownApp>> knownApps() async {
    final list = await _commands.invokeMethod<List>('getKnownApps') ?? const [];
    return list.map((e) => KnownApp.fromMap(e as Map)).toList();
  }

  @override
  Future<void> setAppBlocked(String package, bool blocked) =>
      _commands.invokeMethod('setAppBlocked', {'package': package, 'blocked': blocked});

  @override
  Future<void> openPermissionSettings(PermissionKind kind) =>
      _permissions.invokeMethod('openSettings', {'permission': kind.name});

  @override
  Future<void> requestPostNotifications() => _permissions.invokeMethod('requestPostNotifications');

  Future<CalibrationSnapshot> _calibration(String method, [Map<String, Object?>? args]) async =>
      CalibrationSnapshot.fromMap(await _commands.invokeMethod<Map>(method, args) ?? const {});

  @override
  Future<CalibrationSnapshot> calibrationBegin() => _calibration('calibrationBegin');
  @override
  Future<CalibrationSnapshot> calibrationAdjust() => _calibration('calibrationAdjust');
  @override
  Future<CalibrationSnapshot> calibrationNudge({double dx = 0, double dy = 0, double dw = 0, double dh = 0}) =>
      _calibration('calibrationNudge', {'dx': dx, 'dy': dy, 'dw': dw, 'dh': dh});
  @override
  Future<CalibrationSnapshot> calibrationReset() => _calibration('calibrationReset');
  @override
  Future<CalibrationSnapshot> calibrationAccept() => _calibration('calibrationAccept');
  @override
  Future<CalibrationSnapshot> calibrationSave() async {
    final r = await _commands.invokeMethod<Map>('calibrationSave');
    return CalibrationSnapshot.fromMap((r?['snapshot'] as Map?) ?? const {});
  }

  @override
  Future<void> calibrationEnd() => _commands.invokeMethod('calibrationEnd');

  @override
  Future<void> openAppNotificationSettings(String package) =>
      _commands.invokeMethod('openAppNotificationSettings', {'package': package});

  @override
  Future<void> openDebugPanel() => _commands.invokeMethod('openDebugPanel');
}
