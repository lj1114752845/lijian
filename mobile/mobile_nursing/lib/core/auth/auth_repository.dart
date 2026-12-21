import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/auth/login_crypto.dart';

class LoginCaptcha {
  const LoginCaptcha({required this.id, this.image});

  final String id;
  final Uint8List? image;
}

class AuthRepository {
  AuthRepository(this._api, this._dio);

  final ApiClient _api;
  final Dio _dio;

  Future<bool> captchaEnabled() async {
    final data = await _api.get<Map<String, dynamic>>(
      '/public/branding',
      auth: false,
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
    return data['captchaEnabled'] != false;
  }

  Future<LoginCaptcha> captcha() async {
    final data = await _api.get<Map<String, dynamic>>(
      '/auth/captcha',
      auth: false,
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
    final id = (data['captchaId'] ?? '').toString();
    final image = (data['imageBase64'] ?? '').toString();
    return LoginCaptcha(
      id: id,
      image: image.isEmpty ? null : base64Decode(image),
    );
  }

  Future<void> changePassword(String oldPassword, String newPassword) async {
    final key = await fetchPasswordKey(_dio);
    final publicKey = (key['publicKey'] ?? '').toString();
    if (publicKey.isEmpty) throw ApiException('获取加密公钥失败');
    await _api.patch<dynamic>(
      '/auth/me/password',
      body: {
        'oldPassword': encryptLoginPassword(oldPassword, publicKey),
        'newPassword': encryptLoginPassword(newPassword, publicKey),
      },
    );
  }
}

final authRepositoryProvider = Provider<AuthRepository>((ref) {
  return AuthRepository(ref.watch(apiClientProvider), ref.watch(dioProvider));
});
