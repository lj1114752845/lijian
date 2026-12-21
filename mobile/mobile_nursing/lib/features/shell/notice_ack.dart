import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/app_notice.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/router/app_router.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 重要通知强制弹窗队列（与危急值弹窗同构，但确认是幂等写，无需处理并发冲突）。
/// - 只装 IMPORTANT 且未 ack；
/// - 以服务端为准：确认后消失，重连/重登继续弹；
/// - 撤回或他端确认 → SSE NOTICE_CHANGED 到达后重拉队列。
class NoticeAckNotifier extends StateNotifier<List<AppNotice>> {
  NoticeAckNotifier(this._ref) : super(const []);

  final Ref _ref;
  bool _loading = false;
  Timer? _retry;

  String get _ward => _ref.read(workingWardProvider).trim();

  Future<void> reload() async {
    if (_loading) return;
    final ward = _ward;
    final me = (_ref.read(sessionProvider)?.user.empNo ?? '').trim();
    if (ward.isEmpty || me.isEmpty) {
      state = const [];
      return;
    }
    _loading = true;
    try {
      final list = await _ref.read(nursingRepositoryProvider).listPendingNotices(ward);
      state = list;
      _retry?.cancel();
      _retry = null;
    } catch (_) {
      // 确定性失败不重试到底；30s 后补一次，SSE 仍会触发
      _retry?.cancel();
      _retry = Timer(const Duration(seconds: 30), () {
        // ignore: discarded_futures
        reload();
      });
    } finally {
      _loading = false;
    }
  }

  /// 确认队首；成功后出队，失败保留并重拉。
  Future<void> confirmCurrent() async {
    final row = state.isEmpty ? null : state.first;
    if (row == null) return;
    final ward = _ward;
    await _ref.read(nursingRepositoryProvider).ackNotice(row.id, ward);
    state = [...state]..removeWhere((x) => x.id == row.id);
  }

  @override
  void dispose() {
    _retry?.cancel();
    super.dispose();
  }
}

final noticeAckProvider =
    StateNotifierProvider<NoticeAckNotifier, List<AppNotice>>((ref) {
  final notifier = NoticeAckNotifier(ref);
  // 登录/病区变化时自动拉一次
  ref.listen(sessionProvider, (_, _) {
    // ignore: discarded_futures
    notifier.reload();
  });
  ref.listen(workingWardProvider, (_, __) {
    // ignore: discarded_futures
    notifier.reload();
  });
  // ignore: discarded_futures
  notifier.reload();
  return notifier;
});

/// 全局宿主：挂在 app builder Stack（与 CriticalAlertHost 并列），位于 Navigator 之上，
/// 自身 context 不含 Navigator/Overlay——弹窗、关窗与提示统一走 rootNavigatorKey。
class NoticeAckHost extends ConsumerStatefulWidget {
  const NoticeAckHost({super.key});

  @override
  ConsumerState<NoticeAckHost> createState() => _NoticeAckHostState();
}

class _NoticeAckHostState extends ConsumerState<NoticeAckHost> {
  bool _dialogOpen = false;
  bool _confirming = false;

  /// 根 Navigator 的 context（Navigator.of 可直接识别其自身 context）；未就绪时为 null。
  BuildContext? get _navContext {
    final ctx = rootNavigatorKey.currentContext;
    return (ctx != null && ctx.mounted) ? ctx : null;
  }

  /// 轻提示：用时再取根 Navigator context 并判 mounted，避免跨 async gap 持有 context。
  void _toastText(String text) {
    final ctx = _navContext;
    if (ctx != null) TToast.showText(text, context: ctx);
  }

  @override
  Widget build(BuildContext context) {
    final rows = ref.watch(noticeAckProvider);
    WidgetsBinding.instance.addPostFrameCallback((_) => _sync(rows));
    return const SizedBox.shrink();
  }

  void _sync(List<AppNotice> rows) {
    if (!mounted) return;
    if (rows.isEmpty) {
      if (_dialogOpen) {
        _dialogOpen = false;
        rootNavigatorKey.currentState?.pop();
      }
      return;
    }
    if (!_dialogOpen) _open();
  }

  void _open() {
    final navContext = _navContext;
    if (navContext == null) return;
    _dialogOpen = true;
    // ignore: discarded_futures
    showDialog<void>(
      context: navContext,
      barrierDismissible: false,
      builder: (dialogContext) => PopScope(
        canPop: false,
        child: _NoticeAckDialog(
          confirming: _confirming,
          onConfirm: () => _onConfirm(dialogContext),
        ),
      ),
    ).then((_) {
      _dialogOpen = false;
      if (mounted && ref.read(noticeAckProvider).isNotEmpty) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted && !_dialogOpen && ref.read(noticeAckProvider).isNotEmpty) {
            _open();
          }
        });
      }
    });
  }

  Future<void> _onConfirm(BuildContext dialogContext) async {
    if (_confirming) return;
    setState(() => _confirming = true);
    try {
      await ref.read(noticeAckProvider.notifier).confirmCurrent();
      if (!mounted) return;
      if (ref.read(noticeAckProvider).isEmpty && _dialogOpen) {
        _dialogOpen = false;
        if (dialogContext.mounted) Navigator.of(dialogContext).pop();
      }
    } catch (_) {
      _toastText('确认失败，请重试');
    } finally {
      if (mounted) setState(() => _confirming = false);
    }
  }
}

class _NoticeAckDialog extends ConsumerWidget {
  const _NoticeAckDialog({required this.confirming, required this.onConfirm});

  final bool confirming;
  final VoidCallback onConfirm;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final rows = ref.watch(noticeAckProvider);
    final row = rows.isEmpty ? null : rows.first;
    if (row == null) return const SizedBox.shrink();
    final td = context.tTheme;
    return AlertDialog(
      title: Row(
        children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
            decoration: BoxDecoration(
              color: td.errorColor.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(4),
            ),
            child: Text(
              '重要通知',
              style: TextStyle(fontSize: 12, color: td.errorColor),
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              row.title,
              style: const TextStyle(fontSize: 16),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
          ),
        ],
      ),
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            if ((row.content ?? '').trim().isNotEmpty)
              Text(row.content!, style: const TextStyle(height: 1.6)),
            const SizedBox(height: 10),
            Text(
              '${row.createName ?? row.createBy ?? ''}  ${row.createTime ?? ''}',
              style: TextStyle(fontSize: 12, color: td.textColorSecondary),
            ),
            if (rows.length > 1)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text(
                  '待确认 ${rows.length}',
                  style: TextStyle(fontSize: 12, color: td.textColorSecondary),
                ),
              ),
          ],
        ),
      ),
      actions: [
        SizedBox(
          width: double.infinity,
          child: TButton(
            size: TButtonSize.large,
            variant: TButtonVariant.fill,
            colorPreset: TButtonColorPreset.primary,
            onPressed: confirming ? null : onConfirm,
            child: Text(confirming ? '提交中…' : '我知道了'),
          ),
        ),
      ],
    );
  }
}
