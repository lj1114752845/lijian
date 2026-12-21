import 'package:flutter_riverpod/flutter_riverpod.dart';

/// 病区临床 Tab 共用的当前病人（换病区时由宿主清空）。
final wardSelectedCureNoProvider = StateProvider<String?>((ref) => null);
