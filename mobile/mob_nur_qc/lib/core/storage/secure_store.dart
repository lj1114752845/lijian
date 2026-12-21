import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class SecureStore {
  SecureStore._();

  static const _storage = FlutterSecureStorage(
    aOptions: AndroidOptions(),
    iOptions: IOSOptions(accessibility: KeychainAccessibility.first_unlock),
  );

  static const accessToken = 'access_token';
  static const refreshToken = 'refresh_token';
  static const sessionJson = 'session_json';
  static const rememberedEmpNo = 'remembered_emp_no';
  /// 历史键：曾明文存密码，现已停用并在启动时清除。
  static const rememberedPassword = 'remembered_password';

  static Future<void> write(String key, String? value) async {
    if (value == null || value.isEmpty) {
      await _storage.delete(key: key);
    } else {
      await _storage.write(key: key, value: value);
    }
  }

  static Future<String?> read(String key) => _storage.read(key: key);

  static Future<void> delete(String key) => _storage.delete(key: key);

  static Future<void> clearSession() async {
    await Future.wait([
      delete(accessToken),
      delete(refreshToken),
      delete(sessionJson),
    ]);
  }
}
