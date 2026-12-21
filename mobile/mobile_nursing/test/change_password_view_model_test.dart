import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/auth/auth_repository.dart';
import 'package:mobile_nursing/features/me/change_password_view_model.dart';

class _FakeAuthRepository extends AuthRepository {
  _FakeAuthRepository({this.error}) : super(ApiClient(Dio()), Dio());

  final String? error;
  int calls = 0;

  @override
  Future<void> changePassword(String oldPassword, String newPassword) async {
    calls++;
    if (error != null) throw ApiException(error!);
  }
}

ProviderContainer _container(AuthRepository repository) {
  final container = ProviderContainer(
    overrides: [authRepositoryProvider.overrideWithValue(repository)],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  test('改密输入校验在 ViewModel 内完成且不发起请求', () async {
    final repository = _FakeAuthRepository();
    final container = _container(repository);
    final viewModel = container.read(changePasswordViewModelProvider.notifier);

    await viewModel.submit(
      oldPassword: '',
      newPassword: '123456',
      confirmPassword: '123456',
    );
    expect(viewModel.currentState.error, '请输入旧密码');

    await viewModel.submit(
      oldPassword: 'old-password',
      newPassword: '123',
      confirmPassword: '123',
    );
    expect(viewModel.currentState.error, '新密码长度 6-64 位');

    await viewModel.submit(
      oldPassword: 'old-password',
      newPassword: '123456',
      confirmPassword: '654321',
    );
    expect(viewModel.currentState.error, '两次输入的新密码不一致');

    await viewModel.submit(
      oldPassword: '123456',
      newPassword: '123456',
      confirmPassword: '123456',
    );
    expect(viewModel.currentState.error, '新密码不能与旧密码相同');
    expect(repository.calls, 0);
  });

  test('改密请求失败后释放提交状态并暴露错误', () async {
    final repository = _FakeAuthRepository(error: '旧密码不正确');
    final container = _container(repository);
    final viewModel = container.read(changePasswordViewModelProvider.notifier);

    await viewModel.submit(
      oldPassword: 'old-password',
      newPassword: '123456',
      confirmPassword: '123456',
    );

    expect(repository.calls, 1);
    expect(viewModel.currentState.saving, isFalse);
    expect(viewModel.currentState.completed, isFalse);
    expect(viewModel.currentState.error, '旧密码不正确');
  });
}
