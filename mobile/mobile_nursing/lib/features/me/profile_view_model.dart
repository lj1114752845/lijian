import 'dart:io';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/utils/avatar_compress.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';

final profileVmProvider =
    NotifierProvider.autoDispose<ProfileViewModel, void>(ProfileViewModel.new);

/// 个人资料：资料读写与头像上传，View 只绑表单与 Toast。
class ProfileViewModel extends AutoDisposeNotifier<void> {
  @override
  void build() {}

  ApiClient get _api => ref.read(apiClientProvider);

  Future<CurrentUser> refreshUser() =>
      ref.read(sessionProvider.notifier).refreshCurrentUser();

  Future<CurrentUser> patchProfile({
    String? phone,
    String? jobTitle,
    String? email,
  }) async {
    final user = await _api.patch<CurrentUser>(
      '/auth/me',
      body: {
        'phone': phone,
        'jobTitle': jobTitle,
        'email': email,
      },
      parse: (d) => CurrentUser.fromJson((d as Map).cast<String, dynamic>()),
    );
    await ref.read(sessionProvider.notifier).patchUser(user);
    return user;
  }

  /// 压缩并上传头像，返回更新后的用户与是否压缩。
  Future<({CurrentUser user, bool compressed})> uploadAvatar({
    required Uint8List rawBytes,
    required String originalName,
  }) async {
    final prepared = await prepareAvatarBytes(
      rawBytes,
      originalName: originalName,
    );
    File? temp;
    try {
      temp = await writePreparedAvatarTemp(prepared);
      final form = FormData.fromMap({
        'file': await MultipartFile.fromFile(
          temp.path,
          filename: prepared.fileName,
        ),
      });
      final resource = await _api.upload<Map<String, dynamic>>(
        '/upload-resources',
        formData: form,
        query: {
          'category': 'USER_AVATAR',
          'fileName': prepared.fileName,
        },
        parse: (d) => (d as Map).cast<String, dynamic>(),
      );
      final url = resource['url']?.toString().trim() ?? '';
      if (url.isEmpty || !url.startsWith('/uploads/')) {
        throw ApiException('头像上传失败');
      }
      final user = await _api.patch<CurrentUser>(
        '/auth/me/avatar',
        body: {'avatar': url},
        parse: (d) => CurrentUser.fromJson((d as Map).cast<String, dynamic>()),
      );
      await ref.read(sessionProvider.notifier).patchUser(user);
      return (user: user, compressed: prepared.compressed);
    } finally {
      if (temp != null) {
        try {
          await temp.delete();
        } catch (_) {}
      }
    }
  }

  Future<CurrentUser> clearAvatar() async {
    final user = await _api.delete<CurrentUser>(
      '/auth/me/avatar',
      parse: (d) => CurrentUser.fromJson((d as Map).cast<String, dynamic>()),
    );
    await ref.read(sessionProvider.notifier).patchUser(user);
    return user;
  }
}
