import 'package:shared_preferences/shared_preferences.dart';

/// Flutter-side UI preferences only (onboarding done). Island behaviour is stored natively.
abstract class AppPrefs {
  bool get onboardingDone;
  Future<void> setOnboardingDone(bool v);
}

class SharedAppPrefs implements AppPrefs {
  SharedAppPrefs._(this._sp);
  final SharedPreferences _sp;

  static Future<SharedAppPrefs> load() async => SharedAppPrefs._(await SharedPreferences.getInstance());

  @override
  bool get onboardingDone => _sp.getBool('onboarding_done') ?? false;

  @override
  Future<void> setOnboardingDone(bool v) => _sp.setBool('onboarding_done', v);
}
