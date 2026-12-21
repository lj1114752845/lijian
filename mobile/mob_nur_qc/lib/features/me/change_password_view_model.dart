import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/auth/auth_repository.dart';
import 'package:mob_nur_qc/core/storage/secure_store.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';

final changePasswordViewModelProvider = Provider<ChangePasswordViewModel>((ref) {
  return ChangePasswordViewModel(ref);
});

class ChangePasswordViewModel {
  ChangePasswordViewModel(this._ref);

  final Ref _ref;

  String? validate({
    required String oldPassword,
    required String newPassword,
    required String confirmPassword,
  }) {
    final newPwd = newPassword.trim();
    final confirm = confirmPassword.trim();
    if (oldPassword.isEmpty) return '请输入旧密码';
    if (newPwd.length < 6 || newPwd.length > 64) return '新密码长度 6-64 位';
    if (newPwd != confirm) return '两次输入的新密码不一致';
    if (oldPassword == newPwd) return '新密码不能与旧密码相同';
    return null;
  }

  Future<void> changePassword(String oldPassword, String newPassword) async {
    await _ref.read(authRepositoryProvider).changePassword(oldPassword, newPassword.trim());
    await SecureStore.write(SecureStore.rememberedPassword, null);
    await _ref.read(sessionProvider.notifier).clearLocal();
  }
}
