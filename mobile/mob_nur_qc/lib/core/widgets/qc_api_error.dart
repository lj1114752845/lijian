import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 12a-H2：统一 API 错误提示。鉴权踢出（suppressToast=true）已由拦截器跳登录并
/// 经 logoutReasonProvider 在登录页提示，业务页不再重复弹 toast，避免双重弹窗。
void qcShowApiError(BuildContext context, ApiException e) {
  if (e.suppressToast) return;
  TToast.showText(e.message, context: context);
}
