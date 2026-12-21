import 'dart:async';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/storage/secure_store.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/widgets/app_logo.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/auth/login_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class LoginPage extends ConsumerStatefulWidget {
  const LoginPage({super.key});

  @override
  ConsumerState<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends ConsumerState<LoginPage> {
  final _empNoCtrl = TextEditingController();
  final _passwordCtrl = TextEditingController();
  final _captchaCtrl = TextEditingController();
  bool _remember = false;
  bool _submitting = false;
  bool _captchaLoading = false;
  bool _captchaEnabled = true;
  String? _captchaId;
  Uint8List? _captchaBytes;

  Timer? _loginHoldTimer;
  bool _openedServerConfig = false;

  @override
  void initState() {
    super.initState();
    _hydrate();
    WidgetsBinding.instance.addPostFrameCallback((_) => _toastLogoutReason());
  }

  /// 鉴权踢出 / 冷启动校验失败：展示退出原因（与 PC login?reason=expired 对齐）。
  void _toastLogoutReason() {
    if (!mounted) return;
    final fromQuery = GoRouterState.of(
      context,
    ).uri.queryParameters['reason']?.trim();
    final fromProvider = ref.read(logoutReasonProvider)?.trim();
    final reason = (fromQuery != null && fromQuery.isNotEmpty)
        ? fromQuery
        : (fromProvider != null && fromProvider.isNotEmpty
              ? fromProvider
              : null);
    if (reason == null) return;
    ref.read(logoutReasonProvider.notifier).state = null;
    TToast.showText(reason, context: context);
    // 去掉 query，避免返回登录页反复弹
    if (fromQuery != null && fromQuery.isNotEmpty) {
      context.go('/login');
    }
  }

  Future<void> _hydrate() async {
    // 历史明文密码一律丢弃，只回填工号
    final empNo = await SecureStore.read(SecureStore.rememberedEmpNo);
    if (!mounted) return;
    if (empNo != null && empNo.isNotEmpty) {
      setState(() {
        _empNoCtrl.text = empNo;
        _remember = true;
      });
    }
    await _loadLoginPolicy();
    if (_captchaEnabled) await _loadCaptcha();
  }

  Future<void> _loadLoginPolicy() async {
    final enabled = await ref.read(loginViewModelProvider).loadCaptchaEnabled();
    if (!mounted) return;
    setState(() => _captchaEnabled = enabled);
  }

  Future<void> _loadCaptcha() async {
    if (!_captchaEnabled) return;
    setState(() => _captchaLoading = true);
    try {
      final captcha = await ref.read(loginViewModelProvider).loadCaptcha();
      if (!mounted) return;
      setState(() {
        _captchaId = captcha.id.isEmpty ? null : captcha.id;
        _captchaBytes = captcha.image;
        _captchaCtrl.clear();
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _captchaId = null;
        _captchaBytes = null;
      });
      final msg = e is ApiException ? e.message : e.toString();
      TToast.showText(msg.isEmpty ? '验证码加载失败' : msg, context: context);
    } finally {
      if (mounted) setState(() => _captchaLoading = false);
    }
  }

  @override
  void dispose() {
    _loginHoldTimer?.cancel();
    _empNoCtrl.dispose();
    _passwordCtrl.dispose();
    _captchaCtrl.dispose();
    super.dispose();
  }

  void _onLoginPointerDown(PointerDownEvent _) {
    _openedServerConfig = false;
    _loginHoldTimer?.cancel();
    _loginHoldTimer = Timer(const Duration(seconds: 6), () {
      if (!mounted) return;
      _openedServerConfig = true;
      _openServerConfig();
    });
  }

  void _onLoginPointerCancel() {
    _loginHoldTimer?.cancel();
    _loginHoldTimer = null;
  }

  Future<void> _openServerConfig() async {
    await context.push('/server-config');
    if (!mounted) return;
    await _loadLoginPolicy();
    if (_captchaEnabled) await _loadCaptcha();
  }

  void _onLoginPressed() {
    if (_openedServerConfig) {
      _openedServerConfig = false;
      return;
    }
    _submit();
  }

  String? _validate() {
    if (_empNoCtrl.text.trim().isEmpty) return '请输入账号';
    if (_passwordCtrl.text.isEmpty) return '请输入密码';
    if (_captchaEnabled) {
      if (_captchaCtrl.text.trim().isEmpty) return '请输入验证码';
      if (_captchaId == null || _captchaId!.isEmpty) return '请先获取验证码';
    }
    return null;
  }

  Future<void> _submit() async {
    final err = _validate();
    if (err != null) {
      TToast.showText(err, context: context);
      return;
    }
    setState(() => _submitting = true);
    try {
      await ref
          .read(loginViewModelProvider)
          .signIn(
            _empNoCtrl.text.trim(),
            _passwordCtrl.text,
            remember: _remember,
            captchaId: _captchaEnabled ? (_captchaId ?? '') : '',
            captchaCode: _captchaEnabled ? _captchaCtrl.text.trim() : '',
          );
    } catch (e) {
      if (!mounted) return;
      final msg = e is ApiException ? e.message : e.toString();
      TToast.showText(msg, context: context);
      if (_captchaEnabled) await _loadCaptcha();
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final skin = ref.watch(skinProvider);
    final td = context.tTheme;

    return Scaffold(
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 420),
            child: SingleChildScrollView(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 24),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Center(child: AppLogo(size: 88, brand: Color(skin.brand))),
                  const SizedBox(height: 16),
                  TText(
                    '移动护理',
                    textAlign: TextAlign.center,
                    font: td.fontTitleLarge,
                    style: TextStyle(
                      fontWeight: FontWeight.w700,
                      color: Color(skin.brand),
                    ),
                  ),
                  const SizedBox(height: 8),
                  TText(
                    '登录后开始病区护理工作',
                    textAlign: TextAlign.center,
                    font: td.fontBodyMedium,
                    style: TextStyle(color: td.textColorPlaceholder),
                  ),
                  const SizedBox(height: 28),
                  TInput(
                    hintText: '工号 / 账号',
                    controller: _empNoCtrl,
                    prefix: const Text('账号'),
                    clearButtonMode: TInputClearButtonMode.always,
                    inputAction: TextInputAction.next,
                  ),
                  const SizedBox(height: 8),
                  TInput(
                    hintText: '请输入密码',
                    controller: _passwordCtrl,
                    prefix: const Text('密码'),
                    obscureText: true,
                    showPasswordToggle: true,
                    inputAction: TextInputAction.next,
                  ),
                  if (_captchaEnabled) ...[
                    const SizedBox(height: 8),
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.center,
                      children: [
                        Expanded(
                          child: TInput(
                            hintText: '输入验证码',
                            controller: _captchaCtrl,
                            prefix: const Text('验证'),
                            inputAction: TextInputAction.done,
                            onSubmitted: (_) => _submit(),
                          ),
                        ),
                        const SizedBox(width: 8),
                        GestureDetector(
                          onTap: _captchaLoading ? null : _loadCaptcha,
                          child: Container(
                            width: 120,
                            height: 40,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: const Color(0xFFF4F8FB),
                              border: Border.all(
                                color: const Color(0xFFE6EEF4),
                              ),
                              borderRadius: BorderRadius.circular(4),
                            ),
                            child: _captchaBytes != null
                                ? ClipRRect(
                                    borderRadius: BorderRadius.circular(3),
                                    child: Image.memory(
                                      _captchaBytes!,
                                      width: 120,
                                      height: 40,
                                      fit: BoxFit.cover,
                                    ),
                                  )
                                : Text(
                                    _captchaLoading ? '加载中' : '点击刷新',
                                    style: TextStyle(
                                      fontSize: 12,
                                      color: td.textColorPlaceholder,
                                    ),
                                  ),
                          ),
                        ),
                      ],
                    ),
                  ],
                  TCheckbox(
                    title: '记住账号',
                    value: _remember,
                    showDivider: false,
                    onChanged: (v) => setState(() => _remember = v ?? false),
                  ),
                  const SizedBox(height: 20),
                  Listener(
                    onPointerDown: _onLoginPointerDown,
                    onPointerUp: (_) => _onLoginPointerCancel(),
                    onPointerCancel: (_) => _onLoginPointerCancel(),
                    child: SizedBox(
                      width: double.infinity,
                      child: TButton(
                        size: TButtonSize.large,
                        shape: TButtonShape.round,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: _submitting ? null : _onLoginPressed,
                        child: Text(_submitting ? '登录中…' : '登录'),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
