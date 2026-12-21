import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/features/auth/server_url_scan_page.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 登录页长按进入：配置质控服务 API 基址，支持扫码填入。
class ServerConfigPage extends ConsumerStatefulWidget {
  const ServerConfigPage({super.key});

  @override
  ConsumerState<ServerConfigPage> createState() => _ServerConfigPageState();
}

class _ServerConfigPageState extends ConsumerState<ServerConfigPage> {
  final _urlCtrl = TextEditingController();
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _urlCtrl.text = resolveApiBase();
  }

  @override
  void dispose() {
    _urlCtrl.dispose();
    super.dispose();
  }

  String? _validate(String raw) {
    final t = raw.trim();
    if (t.isEmpty) return '请输入服务器地址';
    if (!t.startsWith('http://') && !t.startsWith('https://')) {
      return '地址需以 http:// 或 https:// 开头';
    }
    final uri = Uri.tryParse(t);
    if (uri == null || uri.host.isEmpty) return '服务器地址无效';
    return null;
  }

  Future<void> _scan() async {
    final result = await Navigator.of(context).push<String>(
      MaterialPageRoute(builder: (_) => const ServerUrlScanPage()),
    );
    if (!mounted || result == null || result.isEmpty) return;
    setState(() => _urlCtrl.text = result);
    TToast.showText('已填入扫码地址', context: context);
  }

  Future<void> _save() async {
    final err = _validate(_urlCtrl.text);
    if (err != null) {
      TToast.showText(err, context: context);
      return;
    }
    setState(() => _saving = true);
    try {
      await persistApiBase(ref, _urlCtrl.text);
      if (!mounted) return;
      TToast.showText('服务器地址已保存', context: context);
      context.pop();
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return Scaffold(
      appBar: const QcAppBar(title: '服务器设置', useDefaultBack: true),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
          children: [
            TText(
              '填写质控服务根地址（不含 /api），例如 http://192.168.1.100:8080',
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorSecondary),
            ),
            const SizedBox(height: 12),
            TInput(
              hintText: 'http://192.168.1.100:8080',
              controller: _urlCtrl,
              prefix: const Text('URL'),
              inputType: TextInputType.url,
              clearButtonMode: TInputClearButtonMode.always,
            ),
            const SizedBox(height: 16),
            SizedBox(
              width: double.infinity,
              child: TButton(
                size: TButtonSize.large,
                variant: TButtonVariant.outline,
                colorPreset: TButtonColorPreset.primary,
                onPressed: _scan,
                child: const Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(TIcons.scan, size: 18),
                    SizedBox(width: 6),
                    Text('扫码填入'),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            SizedBox(
              width: double.infinity,
              child: TButton(
                size: TButtonSize.large,
                shape: TButtonShape.round,
                variant: TButtonVariant.fill,
                colorPreset: TButtonColorPreset.primary,
                onPressed: _saving ? null : _save,
                child: Text(_saving ? '保存中…' : '保存'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
