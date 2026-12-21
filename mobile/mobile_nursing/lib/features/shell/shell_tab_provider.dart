import 'package:flutter_riverpod/flutter_riverpod.dart';

/// 当前底栏分支索引（StatefulShellRoute.indexedStack）。
/// 页面可据此判断自己是否正显示，用于启停硬件扫码等页面级监听。
final activeShellBranchProvider = StateProvider<int>((ref) => 0);
