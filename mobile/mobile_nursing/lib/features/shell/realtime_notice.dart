import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/realtime/notice_sound.dart';
import 'package:mobile_nursing/core/realtime/realtime_event.dart';

class RealtimeNotice {
  const RealtimeNotice({required this.text, required this.id});

  final String text;
  final int id;
}

class RealtimeNoticeNotifier extends StateNotifier<RealtimeNotice?> {
  RealtimeNoticeNotifier() : super(null);

  Timer? _hide;
  String _lastKey = '';
  DateTime _lastAt = DateTime.fromMillisecondsSinceEpoch(0);

  static const _visible = Duration(seconds: 2);
  static const _throttle = Duration(seconds: 2);

  void showFromEvent(RealtimeEvent e, {String? myEmpNo, String? myWardCode}) {
    // 不良事件：只提醒上报人本人；重报成功不弹（本人操作反馈已在页面）
    if (e.type == RealtimeEvent.adverseChanged) {
      final reporter = (e.reporterEmpNo ?? '').trim();
      final me = (myEmpNo ?? '').trim();
      if (reporter.isNotEmpty &&
          me.isNotEmpty &&
          reporter.toUpperCase() != me.toUpperCase()) {
        return;
      }
      if ((e.op ?? '').toUpperCase() == 'RESUBMITTED') return;
    }
    if (e.type == RealtimeEvent.noticeChanged) {
      final me = (myEmpNo ?? '').trim();
      if (me.isEmpty) return;
      final scope = (e.scope ?? '').trim().toUpperCase();
      if (scope == 'LIST') {
        final list = e.empNos ?? const <String>[];
        if (!list.any((x) => x.trim().toUpperCase() == me.toUpperCase())) {
          return;
        }
      } else if (scope == 'WARD') {
        // 病区通知只提醒本机工作病区，避免他病区标题串扰
        final mine = (myWardCode ?? '').trim().toUpperCase();
        final target = (e.wardCode ?? '').trim().toUpperCase();
        if (mine.isEmpty || target.isEmpty || mine != target) {
          return;
        }
      }
    }
    if (e.type == RealtimeEvent.checkChanged) {
      final owner = (e.ownerEmpNo ?? '').trim();
      final me = (myEmpNo ?? '').trim();
      final op = (e.op ?? '').toUpperCase();
      if (op == 'START') return;
      if (op == 'ASSIGN' &&
          owner.isNotEmpty &&
          me.isNotEmpty &&
          owner.toUpperCase() != me.toUpperCase()) {
        return;
      }
      if (op == 'ISSUE_DONE') return;
    }
    if (e.type == RealtimeEvent.riskChanged) {
      final owner = (e.ownerEmpNo ?? '').trim();
      final me = (myEmpNo ?? '').trim();
      final op = (e.op ?? '').toUpperCase();
      if ((op == 'ASSIGN' || op == 'ENROLL') &&
          owner.isNotEmpty &&
          me.isNotEmpty &&
          owner.toUpperCase() != me.toUpperCase()) {
        return;
      }
      if (op == 'MEASURE_DONE') return;
    }
    final text = realtimeNoticeText(e);
    if (text == null) return;
    final key = '${e.type}:${(e.op ?? '').toUpperCase()}:$text';
    final now = DateTime.now();
    if (key == _lastKey && now.difference(_lastAt) < _throttle) return;
    _lastKey = key;
    _lastAt = now;
    _hide?.cancel();
    // 本人在其它端（PC）引发：只提示不播音；他人/系统事件正常播音
    final actor = (e.actorEmpNo ?? '').trim().toUpperCase();
    final me = (myEmpNo ?? '').trim().toUpperCase();
    final selfAction = me.isNotEmpty && actor.isNotEmpty && actor == me;
    if (!selfAction) {
      unawaited(NoticeSound.play());
    }
    state = RealtimeNotice(text: text, id: now.millisecondsSinceEpoch);
    _hide = Timer(_visible, () {
      state = null;
    });
  }

  @override
  void dispose() {
    _hide?.cancel();
    super.dispose();
  }
}

final realtimeNoticeProvider =
    StateNotifierProvider<RealtimeNoticeNotifier, RealtimeNotice?>((ref) {
  return RealtimeNoticeNotifier();
});

String realtimePatientLabel(RealtimeEvent e) {
  final bed = (e.bedNo ?? '').trim();
  final name = (e.patientName ?? '').trim();
  if (bed.isNotEmpty && name.isNotEmpty) return '$bed床 $name';
  if (name.isNotEmpty) return name;
  if (bed.isNotEmpty) return '$bed床';
  return (e.cureNo ?? '').trim();
}

String withPatient(RealtimeEvent e, String text) {
  final who = realtimePatientLabel(e);
  return who.isEmpty ? text : '$who · $text';
}

String? realtimeNoticeText(RealtimeEvent e) {
  switch (e.type) {
    case RealtimeEvent.taskChanged:
      switch ((e.op ?? '').toUpperCase()) {
        case 'CREATE':
          return withPatient(e, '有新护理任务');
        case 'COMPLETE':
          return withPatient(e, '任务已完成');
        case 'CANCEL':
          return withPatient(e, '任务已取消');
        case 'ROLL':
          // 定时滚动：列表静默刷新，不弹提示
          return null;
        default:
          return withPatient(e, '任务有更新');
      }
    case RealtimeEvent.patientChanged:
      final op = (e.op ?? '').toUpperCase();
      if (op.contains('RISK')) return withPatient(e, '风险标识有更新');
      if (op == 'ADMIT') return withPatient(e, '新入院');
      if (op == 'DISCHARGE') return withPatient(e, '已出院');
      if (op == 'TRANSFER') return withPatient(e, '转床/转科');
      if (op == 'NURSE_LEVEL') return withPatient(e, '护理级别已更新');
      if (op == 'DIET') return withPatient(e, '饮食已更新');
      if (op == 'ORDER' || op.contains('ORDER')) return withPatient(e, '医嘱有更新');
      if (op == 'ALLERGY') return withPatient(e, '过敏信息有更新');
      if (op == 'LAB' || op == 'EXAM') return withPatient(e, '检验检查有更新');
      return withPatient(e, '病人信息有更新');
    case RealtimeEvent.assessChanged:
      return withPatient(e, '评估记录有更新');
    case RealtimeEvent.vitalChanged:
    case RealtimeEvent.handoverChanged:
      return null;
    case RealtimeEvent.adverseChanged:
      final no = (e.eventNo ?? '').trim();
      final suffix = no.isEmpty ? '' : '（$no）';
      switch ((e.op ?? '').toUpperCase()) {
        case 'RETURNED':
          return '不良事件已退回$suffix。如需重新申报，请在电脑端再填写一份发生报告并归档';
        case 'RESUBMITTED':
          return '不良事件已重新提交$suffix';
        case 'CLOSED':
          return '不良事件已结案$suffix';
        default:
          return '不良事件有更新$suffix';
      }
    case RealtimeEvent.noticeChanged:
      final t = (e.title ?? '').trim();
      return t.isEmpty ? '有新的院内通知' : t;
    case RealtimeEvent.checkChanged:
      final no = (e.planNo ?? '').trim();
      final suffix = no.isEmpty ? '' : '（$no）';
      switch ((e.op ?? '').toUpperCase()) {
        case 'ASSIGN':
          return '有检查整改待办$suffix';
        case 'CLOSED':
          return '质控检查已完成$suffix';
        default:
          return '质控检查有更新$suffix';
      }
    case RealtimeEvent.riskChanged:
      final no = (e.caseNo ?? '').trim();
      final suffix = no.isEmpty ? '' : '（$no）';
      switch ((e.op ?? '').toUpperCase()) {
        case 'ASSIGN':
        case 'ENROLL':
          return '有高危加码待办$suffix';
        case 'CLEARED':
          return '高危个案已转归$suffix';
        default:
          return '高危风险有更新$suffix';
      }
    default:
      return null;
  }
}

/// 顶部轻提示：IgnorePointer，不拦截点击，2 秒后消失。
class RealtimeNoticeBanner extends ConsumerWidget {
  const RealtimeNoticeBanner({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final notice = ref.watch(realtimeNoticeProvider);
    return IgnorePointer(
      child: SafeArea(
        bottom: false,
        child: Align(
          alignment: Alignment.topCenter,
          child: AnimatedSwitcher(
            duration: const Duration(milliseconds: 180),
            switchInCurve: Curves.easeOut,
            switchOutCurve: Curves.easeIn,
            transitionBuilder: (child, anim) => FadeTransition(
              opacity: anim,
              child: SlideTransition(
                position: Tween<Offset>(
                  begin: const Offset(0, -0.35),
                  end: Offset.zero,
                ).animate(anim),
                child: child,
              ),
            ),
            child: notice == null
                ? const SizedBox.shrink(key: ValueKey('empty'))
                : Padding(
                    key: ValueKey(notice.id),
                    padding: const EdgeInsets.fromLTRB(16, 6, 16, 0),
                    child: Material(
                      color: const Color(0xE61F2328),
                      elevation: 2,
                      borderRadius: BorderRadius.circular(8),
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                        child: Text(
                          notice.text,
                          textAlign: TextAlign.center,
                          style: const TextStyle(
                            color: Colors.white,
                            fontSize: 13,
                            height: 1.25,
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                      ),
                    ),
                  ),
          ),
        ),
      ),
    );
  }
}
