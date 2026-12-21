import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/auth/auth_repository.dart';
import 'package:mobile_nursing/features/auth/login_view_model.dart';

class _FakeAuthRepository extends AuthRepository {
  _FakeAuthRepository({this.enabled = true, this.failPolicy = false})
    : super(ApiClient(Dio()), Dio());

  final bool enabled;
  final bool failPolicy;

  @override
  Future<bool> captchaEnabled() async {
    if (failPolicy) throw Exception('offline');
    return enabled;
  }

  @override
  Future<LoginCaptcha> captcha() async {
    return LoginCaptcha(id: 'captcha-1', image: Uint8List.fromList([1, 2, 3]));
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
  test('登录策略读取失败时默认启用验证码', () async {
    final container = _container(_FakeAuthRepository(failPolicy: true));

    final enabled = await container
        .read(loginViewModelProvider)
        .loadCaptchaEnabled();

    expect(enabled, isTrue);
  });

  test('品牌策略可关闭验证码', () async {
    final container = _container(_FakeAuthRepository(enabled: false));

    final enabled = await container
        .read(loginViewModelProvider)
        .loadCaptchaEnabled();

    expect(enabled, isFalse);
  });

  test('验证码由 ViewModel 返回标识与图片字节', () async {
    final container = _container(_FakeAuthRepository());

    final captcha = await container.read(loginViewModelProvider).loadCaptcha();

    expect(captcha.id, 'captcha-1');
    expect(captcha.image, [1, 2, 3]);
  });
}
