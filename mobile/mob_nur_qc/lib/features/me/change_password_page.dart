import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/theme/skin_provider.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/features/me/change_password_view_model.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class ChangePasswordPage extends ConsumerStatefulWidget {
  const ChangePasswordPage({super.key});

  @override
  ConsumerState<ChangePasswordPage> createState() => _ChangePasswordPageState();
}

class _ChangePasswordPageState extends ConsumerState<ChangePasswordPage> {
  final _oldPwdCtrl = TextEditingController();
  final _newPwdCtrl = TextEditingController();
  final _confirmPwdCtrl = TextEditingController();
  bool _pwdSaving = false;

  @override
  void dispose() {
    _oldPwdCtrl.dispose();
    _newPwdCtrl.dispose();
    _confirmPwdCtrl.dispose();
    super.dispose();
  }

  Future<void> _changePassword() async {
    if (ref.read(currentUserProvider)?.reserved == true) {
      TToast.showText('内置超管不允许修改密码', context: context);
      return;
    }
    final oldPwd = _oldPwdCtrl.text;
    final newPwd = _newPwdCtrl.text;
    final viewModel = ref.read(changePasswordViewModelProvider);
    final err = viewModel.validate(
      oldPassword: oldPwd,
      newPassword: newPwd,
      confirmPassword: _confirmPwdCtrl.text,
    );
    if (err != null) {
      TToast.showText(err, context: context);
      return;
    }
    setState(() => _pwdSaving = true);
    try {
      await viewModel.changePassword(oldPwd, newPwd);
      if (!mounted) return;
      TToast.showSuccess('密码已修改，请重新登录', context: context);
      if (context.mounted) Navigator.of(context).popUntil((r) => r.isFirst);
    } catch (e) {
      if (!mounted) return;
      TToast.showText(e is ApiException ? e.message : e.toString(), context: context);
    } finally {
      if (mounted) setState(() => _pwdSaving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final skin = ref.watch(skinProvider);
    final reserved = ref.watch(currentUserProvider)?.reserved == true;

    return Scaffold(
      appBar: const QcAppBar(title: '修改密码'),
      body: reserved
          ? const Padding(
              padding: EdgeInsets.fromLTRB(8, 16, 8, 16),
              child: TText('内置超管不允许修改密码。'),
            )
          : ListView(
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
              children: [
                TCellGroup(
                  variant: TCellGroupVariant.card,
                  cells: [
                    TCell(
                      title: qcTextWithRequired('旧密码', required: true),
                      note: TInput(
                        controller: _oldPwdCtrl,
                        hintText: '当前登录密码',
                        obscureText: true,
                        showPasswordToggle: true,
                        borderless: true,
                      ),
                    ),
                    TCell(
                      title: qcTextWithRequired('新密码', required: true),
                      note: TInput(
                        controller: _newPwdCtrl,
                        hintText: '6-64 位',
                        obscureText: true,
                        showPasswordToggle: true,
                        borderless: true,
                      ),
                    ),
                    TCell(
                      title: qcTextWithRequired('确认密码', required: true),
                      note: TInput(
                        controller: _confirmPwdCtrl,
                        hintText: '再次输入新密码',
                        obscureText: true,
                        showPasswordToggle: true,
                        borderless: true,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                TText(
                  '修改成功后，其它已登录设备需重新登录。',
                  font: context.tTheme.fontBodySmall,
                  style: TextStyle(color: Color(skin.textMuted)),
                ),
                const SizedBox(height: 12),
                SizedBox(
                  width: double.infinity,
                  child: TButton(
                    size: TButtonSize.large,
                    shape: TButtonShape.round,
                    variant: TButtonVariant.fill,
                    colorPreset: TButtonColorPreset.primary,
                    onPressed: _pwdSaving ? null : _changePassword,
                    child: Text(_pwdSaving ? '提交中…' : '修改密码'),
                  ),
                ),
              ],
            ),
    );
  }
}
