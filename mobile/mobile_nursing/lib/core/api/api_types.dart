class ApiException implements Exception {
  ApiException(
    this.message, {
    this.code = -1,
    this.status = 0,
    /// 鉴权踢出等：已统一跳登录并 toast，业务页勿再弹一次。
    this.suppressToast = false,
  });

  final String message;
  final int code;
  final int status;
  final bool suppressToast;

  bool get isUnauthorized => status == 401 || code == 401;

  @override
  String toString() => message;
}
