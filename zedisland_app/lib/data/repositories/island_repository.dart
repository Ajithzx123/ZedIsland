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
  Future<void> openCalibration();
  Future<void> openAppNotificationSettings(String package);
  Future<void> openDebugPanel();
}
