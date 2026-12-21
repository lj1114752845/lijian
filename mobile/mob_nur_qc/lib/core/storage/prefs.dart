import 'package:shared_preferences/shared_preferences.dart';

class AppPrefs {
  AppPrefs._();

  static late final SharedPreferences _p;

  static Future<void> init() async {
    _p = await SharedPreferences.getInstance();
  }

  static SharedPreferences get instance => _p;

  static const skinKey = 'nursing-skin';
  static const wardCodeKey = 'nursing-working-ward';
  static const rememberFlagKey = 'nursing-remember-flag';
  static const apiBaseKey = 'nursing-api-base';
}
