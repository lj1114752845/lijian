import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/realtime/realtime_event.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/router/app_router.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// SSE 回调里的轻提示（他端签收/作废）：复用 router 的 rootNavigatorKey 取全局 context。
class CriticalAlertNotice {
  static void show(String text) {
    final ctx = rootNavigatorKey.currentContext;
    if (ctx != null && ctx.mounted) {
      TToast.showText(text, context: ctx);
    }
  }
}

/// 危急值强制弹窗队列（全局单例状态）。
/// - 只装当前护士应签收的开放危急值（后端 /critical-values/alerts 已按责护过滤；无责护兜底全员）；
/// - 弹窗状态以危急值表为准：签收即消失，未签收重启/换端继续弹；
/// - 跨端同步：他端签收 → SSE 到达 → 移除该条；正在展示的消失并提示「已被确认」。
class CriticalAlertNotifier extends StateNotifier<List<CriticalValue>> {
  CriticalAlertNotifier(this._ref) : super(const []);

  final Ref _ref;
  bool _loading = false;

  /// 弹窗是唯一待签收入口：查询失败必须可见并自动重试，不能静默。
  Timer? _retry;
  bool _failureNotified = false;

  @override
  void dispose() {
    _retry?.cancel();
    super.dispose();
  }

  Future<void> reload() async {
    if (_loading) return;
    final ward = _ref.read(workingWardProvider).trim();
    final session = _ref.read(sessionProvider);
    final me = session?.user.empNo.trim() ?? '';
    if (ward.isEmpty || me.isEmpty) {
      _retry?.cancel();
      _retry = null;
      state = const [];
      return;
    }
    _loading = true;
    try {
      final alerts = await _ref.read(nursingRepositoryProvider).listCriticalAlerts(ward);
      state = alerts;
      _failureNotified = false;
      _retry?.cancel();
      _retry = null;
    } catch (e) {
      // 仅网络/5xx 自动重试；401/403 等鉴权、参数类错误重试也无用，停止并只提示一次。
      final retry = _retryable(e);
      if (!_failureNotified) {
        _failureNotified = true;
        CriticalAlertNotice.show(retry ? '危急值提醒加载失败，正在自动重试' : '危急值提醒加载失败');
      }
      _retry?.cancel();
      if (retry) {
        _retry = Timer(const Duration(seconds: 30), () {
          _retry = null;
          // ignore: discarded_futures
          reload();
        });
      } else {
        _retry = null;
      }
    } finally {
      _loading = false;
    }
  }

  /// 网络/超时（status=0 且 code=-1）与 5xx 才值得自动重试；其余视为确定性失败。
  bool _retryable(Object error) {
    if (error is! ApiException) return false;
    if (error.status >= 500) return true;
    return error.status == 0 && error.code == -1;
  }

  /// SSE 到达：新危急值/作废 → 重拉；他端签收/取消 → 移除该条（返回是否移除了队首供提示）。
  bool handleEvent(RealtimeEvent e) {
    if (e.type != RealtimeEvent.taskChanged) return false;
    final op = (e.op ?? '').toUpperCase();
    if (op == 'CRITICAL_RAISED' ||
        op == 'CRITICAL_UPDATED' ||
        op == 'CREATE' ||
        op == 'CRITICAL_CANCELLED') {
      // ignore: discarded_futures
      reload();
      return false;
    }
    if ((op == 'COMPLETE' || op == 'CANCEL') && (e.taskId ?? '').isNotEmpty) {
      return drop(e.taskId!, cancelled: op == 'CANCEL');
    }
    return false;
  }

  /// 移除指定危急值；返回是否移除了队首（正在展示的那条）。
  bool drop(String id, {bool cancelled = false}) {
    final idx = state.indexWhere((c) => c.id == id);
    if (idx < 0) return false;
    final next = [...state]..removeAt(idx);
    state = next;
    return idx == 0;
  }

  /// 签收队首：sign 成功移除；409=他端刚签收/被 HIS 作废（移除并重拉）；其余错误抛出供 UI toast。
  Future<void> confirmCurrent() async {
    final row = state.isEmpty ? null : state.first;
    if (row == null) return;
    try {
      await _ref.read(nursingRepositoryProvider).signCriticalValue(row.id);
      // 按 id 移除：他端 SSE COMPLETE 可能已先移除本条，按位置 skip(1) 会误删下一条
      drop(row.id);
    } on ApiException catch (e) {
      if (e.code == 409) {
        drop(row.id);
        // 不臆断是「已被签收」还是「已被作废」，以后端为准重拉队列
        // ignore: discarded_futures
        reload();
        rethrow;
      }
      rethrow;
    }
  }
}

final criticalAlertProvider =
    StateNotifierProvider<CriticalAlertNotifier, List<CriticalValue>>((ref) {
  final notifier = CriticalAlertNotifier(ref);
  // 登录/病区变化 → 重拉
  ref.listen(sessionProvider, (_, _) => notifier.reload());
  ref.listen(workingWardProvider, (_, _) => notifier.reload());
  // ignore: discarded_futures
  notifier.reload();
  return notifier;
});

/// 全局宿主：挂在 app builder Stack（与 RealtimeNoticeBanner 并列）。
/// 队首存在即弹强制对话框：无关闭/无遮罩关闭/无返回键，唯一动作「确认签收」。
class CriticalAlertHost extends ConsumerStatefulWidget {
  const CriticalAlertHost({super.key});

  @override
  ConsumerState<CriticalAlertHost> createState() => _CriticalAlertHostState();
}

class _CriticalAlertHostState extends ConsumerState<CriticalAlertHost> {
  bool _dialogOpen = false;
  bool _confirming = false;

  /// 宿主挂在 Navigator 之上（app builder Stack），自身 context 不含 Navigator/Overlay；
  /// 弹窗、关窗与提示统一用根 Navigator 的 context（Navigator.of 可直接识别其自身 context）。
  BuildContext? get _navContext {
    final ctx = rootNavigatorKey.currentContext;
    return (ctx != null && ctx.mounted) ? ctx : null;
  }

  /// 轻提示：用时再取根 Navigator context 并判 mounted，避免跨 async gap 持有 context。
  void _toastText(String text) {
    final ctx = _navContext;
    if (ctx != null) TToast.showText(text, context: ctx);
  }

  void _toastSuccess(String text) {
    final ctx = _navContext;
    if (ctx != null) TToast.showSuccess(text, context: ctx);
  }

  @override
  Widget build(BuildContext context) {
    final alerts = ref.watch(criticalAlertProvider);
    // 队列变化（新危急值/他端签收移除）→ 同步对话框
    WidgetsBinding.instance.addPostFrameCallback((_) => _syncDialog(alerts));
    return const SizedBox.shrink();
  }

  void _syncDialog(List<CriticalValue> alerts) {
    if (!mounted) return;
    if (alerts.isEmpty) {
      if (_dialogOpen) {
        _dialogOpen = false;
        rootNavigatorKey.currentState?.pop();
      }
      return;
    }
    if (_dialogOpen) {
      // 队首换人（他端签收了当前条）：关旧弹新，提示已被确认
      // 对话框内容用 ref.read 实时取队首，无需重开；仅当对话框因异常关闭时补开
      return;
    }
    _openDialog();
  }

  void _openDialog() {
    final navContext = _navContext;
    if (navContext == null) return;
    _dialogOpen = true;
    // ignore: discarded_futures
    showDialog<void>(
      context: navContext,
      barrierDismissible: false,
      builder: (dialogContext) => PopScope(
        canPop: false,
        child: _CriticalAlertDialog(
          confirming: _confirming,
          onConfirm: () => _onConfirm(dialogContext),
        ),
      ),
    ).then((_) {
      _dialogOpen = false;
      // 对话框被关闭（签收/他端同步）后若队列仍有 → 补开下一条
      if (mounted && ref.read(criticalAlertProvider).isNotEmpty) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted && !_dialogOpen && ref.read(criticalAlertProvider).isNotEmpty) {
            _openDialog();
          }
        });
      }
    });
  }

  Future<void> _onConfirm(BuildContext dialogContext) async {
    if (_confirming) return;
    setState(() => _confirming = true);
    try {
      await ref.read(criticalAlertProvider.notifier).confirmCurrent();
      _toastSuccess('已签收');
      if (dialogContext.mounted) {
        Navigator.of(dialogContext).pop();
      }
    } on ApiException catch (e) {
      if (e.code == 409) {
        // confirmCurrent 已 drop 并重拉 → 队列变化经 _syncDialog 统一关窗；
        // 此处再 pop 会 double-pop 弹掉底层页面，只提示不关窗。
        _toastText('该危急值状态已变化');
      } else {
        _toastText(e.message);
      }
    } catch (e) {
      _toastText('签收失败：$e');
    } finally {
      if (mounted) setState(() => _confirming = false);
    }
  }
}

class _CriticalAlertDialog extends ConsumerWidget {
  const _CriticalAlertDialog({required this.confirming, required this.onConfirm});

  final bool confirming;
  final VoidCallback onConfirm;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final alerts = ref.watch(criticalAlertProvider);
    final value = alerts.isEmpty ? null : alerts.first;
    if (value == null) return const SizedBox.shrink();
    final td = context.tTheme;
    final rows = _detailRows(value);
    return AlertDialog(
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(12),
        side: BorderSide(color: td.errorColor, width: 2),
      ),
      title: Row(
        children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
            decoration: BoxDecoration(
              color: td.errorColor,
              borderRadius: BorderRadius.circular(4),
            ),
            child: const Text(
              '危急值',
              style: TextStyle(color: Colors.white, fontSize: 12, fontWeight: FontWeight.w700),
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              _title(value),
              style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            for (final r in rows) ...[
              Text(r.$1, style: TextStyle(fontSize: 12, color: td.textColorSecondary, height: 1.3)),
              const SizedBox(height: 2),
              Text(r.$2, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, height: 1.35)),
              const SizedBox(height: 10),
            ],
            if (alerts.length > 1)
              Text(
                '还有 ${alerts.length - 1} 条待确认',
                style: TextStyle(fontSize: 12, color: td.textColorSecondary),
              ),
            const SizedBox(height: 4),
            Text(
              '请立即核对并通知医生处理。确认前本弹窗不会关闭。',
              style: TextStyle(fontSize: 12, color: td.textColorSecondary),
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
            child: Text(confirming ? '签收中…' : '确认签收'),
          ),
        ),
      ],
    );
  }

  String _title(CriticalValue value) {
    final result = [
      if ((value.resultValue ?? '').trim().isNotEmpty) value.resultValue!.trim(),
      if ((value.resultUnit ?? '').trim().isNotEmpty) value.resultUnit!.trim(),
    ].join(' ');
    final text = [
      if ((value.itemName ?? '').trim().isNotEmpty) value.itemName!.trim(),
      if (result.isNotEmpty) result,
    ].join(' ');
    return text.isEmpty ? '危急值' : text;
  }

  List<(String, String)> _detailRows(CriticalValue value) {
    String pick(String? v) => (v ?? '').trim();
    final bed = pick(value.bedNo);
    final name = pick(value.patientName);
    final patient = [
      if (bed.isNotEmpty) '$bed床',
      if (name.isNotEmpty) name,
    ].join(' ');
    final kind = value.kind.toUpperCase();
    final kindLabel = switch (kind) {
      'EXAM' => '检查危急值',
      'LAB' => '检验危急值',
      _ => kind.isEmpty ? '危急值' : kind,
    };
    final item = pick(value.itemName);
    final result = pick(value.resultValue);
    final unit = pick(value.resultUnit);
    final resultText = [
      if (result.isNotEmpty) result,
      if (unit.isNotEmpty) unit,
    ].join(' ');
    final level = pick(value.criticalLevel);
    final remark = pick(value.notifyRemark);
    final reportTime = formatDateTime(value.reportTime);
    return [
      if (patient.isNotEmpty) ('患者', patient),
      ('类型', kindLabel),
      if (item.isNotEmpty) ('项目', item),
      if (resultText.isNotEmpty) ('结果', resultText),
      if (level.isNotEmpty) ('危急级别', level),
      if (reportTime.isNotEmpty) ('报告时间', reportTime),
      if (remark.isNotEmpty) ('说明', remark),
    ];
  }
}
