import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/auth/auth_repository.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';

class ChangePasswordUiState {
  const ChangePasswordUiState({
    this.saving = false,
    this.completed = false,
    this.error,
  });

  final bool saving;
  final bool completed;
  final String? error;

  ChangePasswordUiState copyWith({
    bool? saving,
    bool? completed,
    String? error,
    bool clearError = false,
  }) => ChangePasswordUiState(
    saving: saving ?? this.saving,
    completed: completed ?? this.completed,
    error: clearError ? null : (error ?? this.error),
  );
}

final changePasswordViewModelProvider =
    StateNotifierProvider.autoDispose<
      ChangePasswordViewModel,
      ChangePasswordUiState
    >(ChangePasswordViewModel.new);

class ChangePasswordViewModel extends StateNotifier<ChangePasswordUiState> {
  ChangePasswordViewModel(this._ref) : super(const ChangePasswordUiState());

  final Ref _ref;

  ChangePasswordUiState get currentState => state;

  Future<void> submit({
    required String oldPassword,
    required String newPassword,
    required String confirmPassword,
  }) async {
    if (state.saving) return;
    final validationError = _validate(
      oldPassword,
      newPassword,
      confirmPassword,
    );
    if (validationError != null) {
      state = state.copyWith(error: validationError);
      return;
    }
    state = state.copyWith(saving: true, completed: false, clearError: true);
    try {
      await _ref
          .read(authRepositoryProvider)
          .changePassword(oldPassword, newPassword);
      await _ref.read(sessionProvider.notifier).clearLocal();
      if (mounted) state = state.copyWith(saving: false, completed: true);
    } catch (e) {
      if (!mounted) return;
      state = state.copyWith(
        saving: false,
        error: e is ApiException ? e.message : e.toString(),
      );
    }
  }

  String? _validate(
    String oldPassword,
    String newPassword,
    String confirmPassword,
  ) {
    if (oldPassword.isEmpty) return '请输入旧密码';
    if (newPassword.length < 6 || newPassword.length > 64) {
      return '新密码长度 6-64 位';
    }
    if (newPassword != confirmPassword) return '两次输入的新密码不一致';
    if (oldPassword == newPassword) return '新密码不能与旧密码相同';
    return null;
  }
}
