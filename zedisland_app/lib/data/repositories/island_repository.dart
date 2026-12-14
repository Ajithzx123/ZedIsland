import '../models/island_state.dart';

/// Everything the UI can ask of the native island. The Flutter app never touches the overlay.
abstract class IslandRepository {
  Future<IslandState> getState();
  Stream<IslandState> watch();
  Future<void> startIsland();
  Future<void> stopIsland();
  Future<void> updateConfig({ChargingRing? chargingRing, bool? messagesEnabled});
  Future<List<KnownApp>> knownApps();
  Future<void> setAppBlocked(String package, bool blocked);
  Future<void> openPermissionSettings(PermissionKind kind);
  Future<void> requestPostNotifications();
  // Alignment: the real island previews every change live; Flutter only sends intents.
  Future<CalibrationSnapshot> calibrationBegin();
  Future<CalibrationSnapshot> calibrationAdjust();
  Future<CalibrationSnapshot> calibrationNudge({double dx = 0, double dy = 0, double dw = 0, double dh = 0});
  Future<CalibrationSnapshot> calibrationReset();
  Future<CalibrationSnapshot> calibrationAccept();
  Future<CalibrationSnapshot> calibrationSave();
  Future<void> calibrationEnd();
  Future<void> openAppNotificationSettings(String package);
  Future<void> openDebugPanel();
}
