import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/auth/auth_repository.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';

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

  Future<void> signIn(
    String empNo,
    String password, {
    required bool remember,
    required String captchaId,
    required String captchaCode,
  }) {
    return _ref
        .read(sessionProvider.notifier)
        .signIn(
          empNo,
          password,
          remember: remember,
          captchaId: captchaId,
          captchaCode: captchaCode,
        );
  }
}
