import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';
import 'package:mobile_nursing/core/theme/skins.dart';

class SkinNotifier extends StateNotifier<AppSkin> {
  SkinNotifier() : super(skinOf(skinIdFromString(AppPrefs.instance.getString(AppPrefs.skinKey)))) {
    // state already set from prefs
  }

  Future<void> setSkin(SkinId id) async {
    await AppPrefs.instance.setString(AppPrefs.skinKey, id.name);
    state = skinOf(id);
  }
}

final skinProvider = StateNotifierProvider<SkinNotifier, AppSkin>((ref) => SkinNotifier());
