import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_image_compress/flutter_image_compress.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

/// 与 PC `imageCompress.ts` 对齐：选图 ≤10MB，落库约 300KB JPEG（base64 入库）。
const avatarMaxPickBytes = 10 * 1024 * 1024;
const avatarCompressOverBytes = 2 * 1024 * 1024;
const avatarTargetBytes = 300 * 1024;
const avatarMaxEdge = 960;

class PreparedAvatar {
  const PreparedAvatar({required this.bytes, required this.fileName, required this.compressed});

  final Uint8List bytes;
  final String fileName;
  final bool compressed;
}

Future<PreparedAvatar> prepareAvatarBytes(Uint8List raw, {required String originalName}) async {
  if (raw.isEmpty) {
    throw StateError('请选择头像文件');
  }
  if (raw.lengthInBytes > avatarMaxPickBytes) {
    throw StateError('图片不能超过 10MB，请换一张较小的图');
  }
  if (raw.lengthInBytes <= avatarTargetBytes) {
    return PreparedAvatar(
      bytes: raw,
      fileName: _keepOrJpeg(originalName, forceJpeg: false),
      compressed: false,
    );
  }

  var maxEdge = avatarMaxEdge;
  var quality = 85;
  Uint8List? best;
  for (var i = 0; i < 10; i++) {
    final next = await FlutterImageCompress.compressWithList(
      raw,
      minWidth: maxEdge,
      minHeight: maxEdge,
      quality: quality,
      format: CompressFormat.jpeg,
    );
    best = next;
    if (next.lengthInBytes <= avatarTargetBytes) {
      return PreparedAvatar(
        bytes: Uint8List.fromList(next),
        fileName: _keepOrJpeg(originalName, forceJpeg: true),
        compressed: true,
      );
    }
    if (quality > 45) {
      quality -= 10;
    } else {
      maxEdge = (maxEdge * 0.75).floor().clamp(240, avatarMaxEdge);
      quality = 80;
    }
  }

  final fallback = await FlutterImageCompress.compressWithList(
    raw,
    minWidth: 480,
    minHeight: 480,
    quality: 65,
    format: CompressFormat.jpeg,
  );
  best = fallback;
  if (best.lengthInBytes > avatarCompressOverBytes) {
    throw StateError('压缩后仍过大，请换一张较小的图片');
  }
  return PreparedAvatar(
    bytes: Uint8List.fromList(best),
    fileName: _keepOrJpeg(originalName, forceJpeg: true),
    compressed: true,
  );
}

/// 写出临时文件，供 multipart 上传。
Future<File> writePreparedAvatarTemp(PreparedAvatar prepared) async {
  final dir = await getTemporaryDirectory();
  final file = File(p.join(dir.path, 'avatar_${DateTime.now().millisecondsSinceEpoch}_${prepared.fileName}'));
  await file.writeAsBytes(prepared.bytes, flush: true);
  return file;
}

String _keepOrJpeg(String name, {required bool forceJpeg}) {
  final base = p.basenameWithoutExtension(name).trim();
  final safe = base.isEmpty ? 'avatar' : base;
  if (forceJpeg) return '$safe.jpg';
  final ext = p.extension(name).toLowerCase();
  if (ext == '.jpg' || ext == '.jpeg' || ext == '.png' || ext == '.webp' || ext == '.gif') {
    return '$safe$ext';
  }
  return '$safe.jpg';
}
