import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/auth/auth_repository.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';

final loginViewModelProvider = Provider<LoginViewModel>((ref) {
  return LoginViewModel(ref);
});

class LoginViewModel {
  LoginViewModel(this._ref);

  final Ref _ref;

  Future<bool> loadCaptchaEnabled() async {
    try {
      return await _ref.read(authRepositoryProvider).captchaEnabled();
    } catch (_) {
      return true;
    }
  }

  Future<LoginCaptcha> loadCaptcha() {
    return _ref.read(authRepositoryProvider).captcha();
  }

  String? validate({
    required String empNo,
    required String password,
    required bool captchaEnabled,
    required String captchaCode,
    required String? captchaId,
  }) {
    if (empNo.trim().isEmpty) return '请输入账号';
    if (password.isEmpty) return '请输入密码';
    if (captchaEnabled) {
      if (captchaCode.trim().isEmpty) return '请输入验证码';
      if (captchaId == null || captchaId.isEmpty) return '请先获取验证码';
    }
    return null;
  }

  Future<void> signIn(
    String empNo,
    String password, {
    required bool remember,
    required String captchaId,
    required String captchaCode,
  }) {
    return _ref.read(sessionProvider.notifier).signIn(
          empNo,
          password,
          remember: remember,
          captchaId: captchaId,
          captchaCode: captchaCode,
        );
  }
}
