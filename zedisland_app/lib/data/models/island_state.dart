enum ChargingRing {
  always('ALWAYS', 'Always while charging', 'Ring stays around the camera'),
  plugIn('PLUG_IN', 'Only when plugging in', 'A 3.5 second notice'),
  off('OFF', 'Off', 'No charging display');

  const ChargingRing(this.wire, this.label, this.hint);
  final String wire;
  final String label;
  final String hint;

  static ChargingRing fromWire(String? v) =>
      ChargingRing.values.firstWhere((e) => e.wire == v, orElse: () => ChargingRing.always);
}

enum IslandMode { stopped, standard, enhanced }

class PermissionStates {
  const PermissionStates({
    this.overlay = false,
    this.notificationAccess = false,
    this.accessibility = false,
    this.postNotifications = true,
    this.batteryOptimizationIgnored = false,
  });

  final bool overlay;
  final bool notificationAccess;
  final bool accessibility;
  final bool postNotifications;
  final bool batteryOptimizationIgnored;

  factory PermissionStates.fromMap(Map<dynamic, dynamic>? m) => PermissionStates(
        overlay: m?['overlay'] == true,
        notificationAccess: m?['notificationAccess'] == true,
        accessibility: m?['accessibility'] == true,
        postNotifications: m?['postNotifications'] != false,
        batteryOptimizationIgnored: m?['batteryOptimizationIgnored'] == true,
      );

  @override
  bool operator ==(Object other) =>
      other is PermissionStates &&
      other.overlay == overlay &&
      other.notificationAccess == notificationAccess &&
      other.accessibility == accessibility &&
      other.postNotifications == postNotifications &&
      other.batteryOptimizationIgnored == batteryOptimizationIgnored;

  @override
  int get hashCode =>
      Object.hash(overlay, notificationAccess, accessibility, postNotifications, batteryOptimizationIgnored);
}

class CalibrationInfo {
  const CalibrationInfo({this.source = '', this.action = '', this.reason = ''});
  final String source;
  final String action; // START, START_OFFER_CHECK, ASK_CHECK
  final String reason;

  bool get needsCheck => action == 'ASK_CHECK';

  /// Android's placement was never confirmed by the user and they have not saved their own.
  bool get unconfirmed => (action == 'ASK_CHECK' || action == 'START_OFFER_CHECK') && source != 'LOCAL';

  factory CalibrationInfo.fromMap(Map<dynamic, dynamic>? m) => CalibrationInfo(
        source: (m?['source'] ?? '') as String,
        action: (m?['action'] ?? '') as String,
        reason: (m?['reason'] ?? '') as String,
      );
}

/// Snapshot of the native island, as pushed over zedisland/events.
class IslandState {
  const IslandState({
    this.islandRunning = false,
    this.mode = IslandMode.stopped,
    this.permissions = const PermissionStates(),
    this.chargingRing = ChargingRing.always,
    this.messagesEnabled = true,
    this.calibration = const CalibrationInfo(),
    this.deviceName = '',
  });

  final bool islandRunning;
  final IslandMode mode;
  final PermissionStates permissions;
  final ChargingRing chargingRing;
  final bool messagesEnabled;
  final CalibrationInfo calibration;
  final String deviceName;

  factory IslandState.fromMap(Map<dynamic, dynamic> m) {
    final config = (m['config'] as Map?) ?? const {};
    final device = (m['device'] as Map?) ?? const {};
    return IslandState(
      islandRunning: m['islandRunning'] == true,
      mode: IslandMode.values.firstWhere((e) => e.name == m['mode'], orElse: () => IslandMode.stopped),
      permissions: PermissionStates.fromMap(m['permissions'] as Map?),
      chargingRing: ChargingRing.fromWire(config['chargingRing'] as String?),
      messagesEnabled: config['messagesEnabled'] != false,
      calibration: CalibrationInfo.fromMap(m['calibration'] as Map?),
      deviceName: '${device['manufacturer'] ?? ''} ${device['model'] ?? ''}'.trim(),
    );
  }

  IslandState copyWith({ChargingRing? chargingRing, bool? messagesEnabled}) => IslandState(
        islandRunning: islandRunning,
        mode: mode,
        permissions: permissions,
        chargingRing: chargingRing ?? this.chargingRing,
        messagesEnabled: messagesEnabled ?? this.messagesEnabled,
        calibration: calibration,
        deviceName: deviceName,
      );
}

class KnownApp {
  const KnownApp({required this.package, required this.label, required this.blocked, this.icon});
  final String package;
  final String label;
  final bool blocked;
  final List<int>? icon;

  KnownApp copyWith({bool? blocked}) =>
      KnownApp(package: package, label: label, blocked: blocked ?? this.blocked, icon: icon);

  factory KnownApp.fromMap(Map<dynamic, dynamic> m) => KnownApp(
        package: m['package'] as String,
        label: m['label'] as String,
        blocked: m['blocked'] == true,
        icon: (m['icon'] as List?)?.cast<int>(),
      );
}

/// Live alignment state from the native session (geometry in physical pixels).
class CalibrationSnapshot {
  const CalibrationSnapshot({
    required this.source,
    required this.action,
    required this.reason,
    required this.adjusting,
    required this.holeCenterX,
    required this.holeCenterY,
    required this.holeWidth,
    required this.holeHeight,
    required this.screenWidth,
    required this.screenHeight,
    required this.density,
    required this.device,
  });

  final String source;
  final String action;
  final String reason;
  final bool adjusting;
  final double holeCenterX;
  final double holeCenterY;
  final double holeWidth;
  final double holeHeight;
  final int screenWidth;
  final int screenHeight;
  final double density;
  final String device;

  /// Bottom edge of the island circle in logical pixels, so the UI can keep clear of it.
  double get islandBottomDp => (holeCenterY + holeHeight / 2) / density;

  factory CalibrationSnapshot.fromMap(Map<dynamic, dynamic> m) => CalibrationSnapshot(
        source: (m['source'] ?? '') as String,
        action: (m['action'] ?? '') as String,
        reason: (m['reason'] ?? '') as String,
        adjusting: m['adjusting'] == true,
        holeCenterX: (m['holeCenterX'] as num? ?? 0).toDouble(),
        holeCenterY: (m['holeCenterY'] as num? ?? 0).toDouble(),
        holeWidth: (m['holeWidth'] as num? ?? 0).toDouble(),
        holeHeight: (m['holeHeight'] as num? ?? 0).toDouble(),
        screenWidth: (m['screenWidth'] as num? ?? 0).toInt(),
        screenHeight: (m['screenHeight'] as num? ?? 0).toInt(),
        density: (m['density'] as num? ?? 1).toDouble(),
        device: (m['device'] ?? '') as String,
      );
}

enum PermissionKind { overlay, notificationAccess, accessibility, batteryOptimization, appDetails }
