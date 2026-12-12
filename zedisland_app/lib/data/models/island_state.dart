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
  bool operator ==(Object o) =>
      o is PermissionStates &&
      o.overlay == overlay &&
      o.notificationAccess == notificationAccess &&
      o.accessibility == accessibility &&
      o.postNotifications == postNotifications &&
      o.batteryOptimizationIgnored == batteryOptimizationIgnored;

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

enum PermissionKind { overlay, notificationAccess, accessibility, batteryOptimization, appDetails }
