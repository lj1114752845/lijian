import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/features/shell/critical_alert.dart';
import 'package:mobile_nursing/core/realtime/notice_sound.dart';
import 'package:mobile_nursing/core/realtime/realtime_event.dart';
import 'package:mobile_nursing/features/shell/notice_ack.dart';
import 'package:mobile_nursing/features/shell/realtime_notice.dart';
import 'package:mobile_nursing/core/realtime/realtime_stream.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/assess/assess_view_model.dart';
import 'package:mobile_nursing/features/assess/record_view_model.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_providers.dart';
import 'package:mobile_nursing/features/clinical/vitals_page.dart';
import 'package:mobile_nursing/features/infusion/ward_infusion_view_model.dart';
import 'package:mobile_nursing/features/transfusion/ward_transfusion_view_model.dart';
import 'package:mobile_nursing/features/med/ward_med_view_model.dart';

import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/qc/qc_tasks_page.dart';
import 'package:mobile_nursing/features/skin/ward_skin_view_model.dart';
import 'package:mobile_nursing/features/tasks/patient_tasks_view_model.dart';
import 'package:mobile_nursing/features/tasks/ward_tasks_view_model.dart';

/// 登录且选定工作病区后维持 SSE；按事件类型 invalidate 相关 Provider。
/// 在 [NursingApp] 中 `ref.watch(realtimeBridgeProvider)` 即可保持连接。
final realtimeBridgeProvider = Provider<void>((ref) {
  final session = ref.watch(sessionProvider);
  final ward = ref.watch(workingWardProvider).trim();
  final apiBase = ref.watch(apiBaseProvider);
  final token = session?.accessToken.trim() ?? '';
  if (token.isEmpty || ward.isEmpty) return;

  var disposed = false;
  // ignore: discarded_futures
  NoticeSound.warm();
  final client = RealtimeStreamClient(
    apiBase: apiBase,
    wardCode: ward,
    accessToken: token,
    onEvent: (e) {
      if (disposed) return;
      _handle(ref, e);
      // 危急值强制弹窗：他端确认 → 队首移除＋提示；新危急值 → 重拉
      final wasCurrent = ref.read(criticalAlertProvider.notifier).handleEvent(e);
      if (wasCurrent) {
        final op = (e.op ?? '').toUpperCase();
        // 提示由 CriticalAlertHost 所在上下文弹（此处无 context）；用全局 navigator key 兜底
        CriticalAlertNotice.show(op == 'CANCEL' ? '该危急值已取消' : '该危急值已被确认');
      }
      ref.read(realtimeNoticeProvider.notifier).showFromEvent(
            e,
            myEmpNo: session?.user.empNo,
            myWardCode: ward,
          );
    },
    onUnauthorized: () {
      if (disposed) return;
      // token 过期：刷新会话；sessionProvider 变化后本 Provider 重建并带新 token 重连
      // ignore: discarded_futures
      ref.read(sessionProvider.notifier).refreshTokens();
    },
  );
  client.start();
  ref.onDispose(() {
    disposed = true;
    client.stop();
  });
});

void _handle(Ref ref, RealtimeEvent e) {
  switch (e.type) {
    case RealtimeEvent.taskChanged:
      ref.invalidate(wardTasksProvider);
      ref.invalidate(wardBedsideRowsProvider);
      ref.invalidate(patientBedsideRowsProvider);
      ref.invalidate(wardMedWorksProvider);
      ref.invalidate(wardSkinWorksProvider);
      ref.invalidate(wardInfusionWorksProvider);
      ref.invalidate(wardTransfusionBagsProvider);
      ref.invalidate(qcTasksProvider);
      final cure = e.cureNo?.trim();
      if (cure != null && cure.isNotEmpty) {
        ref.invalidate(patientTasksProvider(cure));
      }
      break;
    case RealtimeEvent.patientChanged:
      ref.invalidate(patientsProvider);
      ref.invalidate(wardTasksProvider);
      ref.invalidate(wardBedsideRowsProvider);
      ref.invalidate(patientBedsideRowsProvider);
      final cure = e.cureNo?.trim();
      if (cure != null && cure.isNotEmpty) {
        ref.invalidate(patientByCureNoProvider(cure));
        ref.invalidate(patientTasksProvider(cure));
        ref.invalidate(sheetHistoryProvider((cureNo: cure, scope: 'ASSESS')));
        ref.invalidate(sheetHistoryProvider((cureNo: cure, scope: 'RECORD')));
      }
      break;
    case RealtimeEvent.assessChanged:
      ref.read(recordRealtimeEpochProvider.notifier).state++;
      final cure = e.cureNo?.trim();
      if (cure != null && cure.isNotEmpty) {
        ref.invalidate(sheetHistoryProvider((cureNo: cure, scope: 'ASSESS')));
        ref.invalidate(sheetHistoryProvider((cureNo: cure, scope: 'RECORD')));
      }
      break;
    case RealtimeEvent.vitalChanged:
      // 体温页用本地 state 加载，靠 epoch 触发重拉
      ref.read(vitalsRealtimeEpochProvider.notifier).state++;
      break;
    case RealtimeEvent.checkChanged:
    case RealtimeEvent.adverseChanged:
    case RealtimeEvent.riskChanged:
      ref.invalidate(qcTasksProvider);
      ref.invalidate(wardTasksProvider);
      break;
    case RealtimeEvent.noticeChanged:
      // 重要通知入弹窗队列（横幅由 showFromEvent 处理）；普通通知只刷横幅
      ref.invalidate(noticeAckProvider);
      break;
  }
}
