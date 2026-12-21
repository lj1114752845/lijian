import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/avatar_compress.dart';
import 'package:mobile_nursing/core/utils/avatar_url.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/me/profile_view_model.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class ProfilePage extends ConsumerStatefulWidget {
  const ProfilePage({super.key});

  @override
  ConsumerState<ProfilePage> createState() => _ProfilePageState();
}

class _ProfilePageState extends ConsumerState<ProfilePage> {
  final _nameCtrl = TextEditingController();
  final _phoneCtrl = TextEditingController();
  final _jobTitleCtrl = TextEditingController();
  final _emailCtrl = TextEditingController();

  bool _loading = true;
  bool _saving = false;
  bool _uploading = false;
  String? _avatar;
  String? _empNo;
  String? _defaultDeptName;
  bool _reserved = false;

  ProfileViewModel get _vm => ref.read(profileVmProvider.notifier);

  @override
  void initState() {
    super.initState();
    _hydrateFromSession();
    _reload();
  }

  void _hydrateFromSession() {
    final u = ref.read(currentUserProvider);
    if (u == null) return;
    _applyUser(u);
  }

  void _applyUser(CurrentUser u) {
    _empNo = u.empNo;
    _reserved = u.reserved;
    _defaultDeptName = u.defaultDeptName;
    _avatar = u.avatar;
    _nameCtrl.text = u.name;
    _phoneCtrl.text = u.phone ?? '';
    _jobTitleCtrl.text = u.jobTitle ?? '';
    _emailCtrl.text = u.email ?? '';
  }

  Future<void> _reload() async {
    setState(() => _loading = true);
    try {
      final user = await _vm.refreshUser();
      if (!mounted) return;
      setState(() {
        _applyUser(user);
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _loading = false);
      if (e is ApiException && e.suppressToast) return;
      TToast.showText(e is ApiException ? e.message : e.toString(), context: context);
    }
  }

  @override
  void dispose() {
    _nameCtrl.dispose();
    _phoneCtrl.dispose();
    _jobTitleCtrl.dispose();
    _emailCtrl.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_reserved) {
      TToast.showText('内置超管账户信息不允许修改', context: context);
      return;
    }
    setState(() => _saving = true);
    try {
      final user = await _vm.patchProfile(
        phone: _phoneCtrl.text.trim().isEmpty ? null : _phoneCtrl.text.trim(),
        jobTitle:
            _jobTitleCtrl.text.trim().isEmpty ? null : _jobTitleCtrl.text.trim(),
        email: _emailCtrl.text.trim().isEmpty ? null : _emailCtrl.text.trim(),
      );
      if (!mounted) return;
      setState(() => _applyUser(user));
      TToast.showText('已保存', context: context);
    } catch (e) {
      if (!mounted || (e is ApiException && e.suppressToast)) return;
      TToast.showText(e is ApiException ? e.message : e.toString(), context: context);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _pickAvatar() async {
    if (_reserved) {
      TToast.showText('内置超管账户信息不允许修改', context: context);
      return;
    }
    final picked = await ImagePicker().pickImage(source: ImageSource.gallery);
    if (picked == null) return;
    if (!mounted) return;
    setState(() => _uploading = true);
    try {
      final raw = await picked.readAsBytes();
      if (raw.lengthInBytes > avatarCompressOverBytes && mounted) {
        TToast.showText('图片较大，正在压缩…', context: context);
      }
      final result = await _vm.uploadAvatar(
        rawBytes: Uint8List.fromList(raw),
        originalName: picked.name,
      );
      if (!mounted) return;
      setState(() => _avatar = result.user.avatar);
      TToast.showText(
        result.compressed ? '已压缩并保存头像' : '头像已更新',
        context: context,
      );
    } catch (e) {
      if (!mounted || (e is ApiException && e.suppressToast)) return;
      TToast.showText(e is ApiException ? e.message : e.toString(), context: context);
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  Future<void> _clearAvatar() async {
    if (_reserved) {
      TToast.showText('内置超管账户信息不允许修改', context: context);
      return;
    }
    setState(() => _uploading = true);
    try {
      final user = await _vm.clearAvatar();
      if (!mounted) return;
      setState(() {
        _applyUser(user);
      });
      TToast.showText('已清除头像', context: context);
    } catch (e) {
      if (!mounted || (e is ApiException && e.suppressToast)) return;
      TToast.showText(e is ApiException ? e.message : e.toString(), context: context);
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    // 订阅 VM，避免 AutoDispose 在 await 间隙销毁
    ref.watch(profileVmProvider);
    final skin = ref.watch(skinProvider);
    final td = context.tTheme;
    final canEdit = !_reserved;

    return Scaffold(
      appBar: const NursingAppBar(title: '个人资料'),
      body: _loading
          ? const Center(child: TLoading(size: 28))
          : ListView(
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
              children: [
                DecoratedBox(
                  decoration: BoxDecoration(
                    color: td.bgColorContainer,
                    borderRadius: BorderRadius.circular(td.radiusLarge),
                    border: Border.all(color: td.componentStroke, width: 0.5),
                  ),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 16, horizontal: 12),
                    child: Column(
                      children: [
                        _AvatarView(
                          avatar: _avatar,
                          name: _nameCtrl.text,
                          skinBrand: skin.brand,
                          apiBase: ref.watch(apiBaseProvider),
                        ),
                        const SizedBox(height: 12),
                        if (canEdit)
                          Wrap(
                            spacing: 8,
                            children: [
                              TButton(
                                size: TButtonSize.small,
                                variant: TButtonVariant.outline,
                                colorPreset: TButtonColorPreset.primary,
                                onPressed: _uploading ? null : _pickAvatar,
                                child: Text(_uploading ? '处理中…' : '上传头像'),
                              ),
                              if (_avatar != null && _avatar!.isNotEmpty)
                                TButton(
                                  size: TButtonSize.small,
                                  variant: TButtonVariant.text,
                                  colorPreset: TButtonColorPreset.defaultTheme,
                                  onPressed: _uploading ? null : _clearAvatar,
                                  child: const Text('清除'),
                                ),
                            ],
                          ),
                        if (_reserved) ...[
                          const SizedBox(height: 8),
                          TText(
                            '内置超管账户信息不允许修改',
                            font: td.fontBodySmall,
                            style: TextStyle(color: Color(skin.textMuted)),
                          ),
                        ],
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                TCellGroup(
                  variant: TCellGroupVariant.card,
                  cells: [
                    TCell(
                      title: const Text('工号'),
                      note: Text(_empNo ?? '-', style: TextStyle(color: Color(skin.textMuted))),
                    ),
                    TCell(
                      title: const Text('姓名'),
                      note: Text(
                        _nameCtrl.text.isEmpty ? '—' : _nameCtrl.text,
                        style: TextStyle(color: Color(skin.textMuted)),
                      ),
                    ),
                    TCell(
                      title: const Text('默认科室'),
                      note: Text(
                        (_defaultDeptName == null || _defaultDeptName!.isEmpty) ? '—' : _defaultDeptName!,
                        style: TextStyle(color: Color(skin.textMuted)),
                      ),
                    ),
                    TCell(
                      title: const Text('手机'),
                      note: canEdit
                          ? TInput(
                              controller: _phoneCtrl,
                              hintText: '选填',
                              inputType: TextInputType.phone,
                              borderless: true,
                            )
                          : Text((_phoneCtrl.text.isEmpty) ? '—' : _phoneCtrl.text),
                    ),
                    TCell(
                      title: const Text('职称'),
                      note: canEdit
                          ? TInput(
                              controller: _jobTitleCtrl,
                              hintText: '选填，如主管护师',
                              borderless: true,
                            )
                          : Text((_jobTitleCtrl.text.isEmpty) ? '—' : _jobTitleCtrl.text),
                    ),
                    TCell(
                      title: const Text('邮箱'),
                      note: canEdit
                          ? TInput(
                              controller: _emailCtrl,
                              hintText: '选填',
                              inputType: TextInputType.emailAddress,
                              borderless: true,
                            )
                          : Text((_emailCtrl.text.isEmpty) ? '—' : _emailCtrl.text),
                    ),
                  ],
                ),
                if (canEdit) ...[
                  const SizedBox(height: 20),
                  SizedBox(
                    width: double.infinity,
                    child: TButton(
                      size: TButtonSize.large,
                      shape: TButtonShape.round,
                      variant: TButtonVariant.fill,
                      colorPreset: TButtonColorPreset.primary,
                      onPressed: (_saving || _uploading) ? null : _save,
                      child: Text(_saving ? '保存中…' : '保存'),
                    ),
                  ),
                ],
              ],
            ),
    );
  }
}

class _AvatarView extends StatelessWidget {
  const _AvatarView({
    required this.avatar,
    required this.name,
    required this.skinBrand,
    required this.apiBase,
  });

  final String? avatar;
  final String name;
  final int skinBrand;
  final String apiBase;

  @override
  Widget build(BuildContext context) {
    final text = name.isNotEmpty ? name.characters.first : '?';
    final src = resolveAvatarUrl(avatar, apiBase);
    if (src != null && src.startsWith('data:') && src.contains(',')) {
      try {
        final bytes = base64Decode(src.split(',').last);
        return CircleAvatar(radius: 44, backgroundImage: MemoryImage(bytes));
      } catch (_) {}
    }
    if (src != null && (src.startsWith('http://') || src.startsWith('https://'))) {
      return CircleAvatar(
        radius: 44,
        backgroundColor: Color(skinBrand).withValues(alpha: 0.15),
        backgroundImage: NetworkImage(src),
        onBackgroundImageError: (_, __) {},
      );
    }
    return CircleAvatar(
      radius: 44,
      backgroundColor: Color(skinBrand).withValues(alpha: 0.15),
      child: Text(text, style: TextStyle(fontSize: 28, color: Color(skinBrand), fontWeight: FontWeight.w700)),
    );
  }
}
