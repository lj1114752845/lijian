import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/bedside/bedside_work_detail_view_model.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 床旁作业执行详情（只读，对齐输血详情）：流程时间轴看每步状态/时间/执行人/复核人，
/// 文书步骤可打开已归档文书；执行仍回列表「执行」按钮。
class BedsideWorkDetailPage extends ConsumerStatefulWidget {
  const BedsideWorkDetailPage({super.key, required this.workId});

  final String workId;

  @override
  ConsumerState<BedsideWorkDetailPage> createState() => _BedsideWorkDetailPageState();
}

class _BedsideWorkDetailPageState extends ConsumerState<BedsideWorkDetailPage> {
  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final detailAsync = ref.watch(bedsideWorkDetailProvider(widget.workId));
    return Scaffold(
      appBar: const TNavBar(
        useSafeArea: true,
        title: Text('床旁详情'),
        useDefaultBack: true,
        centerTitle: false,
      ),
      body: detailAsync.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (detail) {
          if (_s(detail['id']).isEmpty) {
            return const Center(child: TEmpty(emptyText: '未找到床旁作业'));
          }
          final events = _listOfMaps(detail['events']);
          final steps = visibleBedsideDetailSteps(
            steps: _listOfMaps(detail['flowSteps'])
                .where((e) => e['isEntry'] != true),
            events: events,
          );
          // nextAction=后端 resolveCurrent 的有效待执行动作（已处理停用跳过）
          final currentAction = _s(detail['nextAction']).isEmpty
              ? _s(detail['currentAction']).toUpperCase()
              : _s(detail['nextAction']).toUpperCase();
          final entries = visibleBedsideDetailSteps(
            steps: _listOfMaps(detail['entries']),
            events: events,
          );
          return ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 20),
            children: [
              _workCard(td, detail),
              const SizedBox(height: 8),
              _sectionTitle(td, '流程执行'),
              _card(td, [
                if (steps.isEmpty) _muted(td, '流程配置为空或已停用')
                else
                  for (var i = 0; i < steps.length; i++)
                    _stepNode(
                      td,
                      detail,
                      steps[i],
                      _findEvent(events, _s(steps[i]['action'])),
                      currentAction,
                      first: i == 0,
                      last: i == steps.length - 1,
                    ),
              ]),
              if (entries.isNotEmpty) ...[
                const SizedBox(height: 8),
                _sectionTitle(td, '独立入口'),
                _card(td, [
                  for (var i = 0; i < entries.length; i++)
                    _entryRow(
                      td,
                      detail,
                      entries[i],
                      _findEvent(events, _s(entries[i]['action'])),
                      first: i == 0,
                    ),
                ]),
              ],
            ],
          );
        },
      ),
    );
  }

  Map<String, dynamic>? _findEvent(List<Map<String, dynamic>> events, String action) {
    for (final e in events) {
      if (_s(e['action']).toUpperCase() == action.toUpperCase()) return e;
    }
    return null;
  }

  Widget _workCard(TThemeData td, Map<String, dynamic> detail) {
    final patients = ref.watch(patientsProvider).valueOrNull ?? const <BedPatient>[];
    final cureNo = _s(detail['cureNo']);
    final bed = bedsideBedLabel(patients, cureNo);
    final status = detail['status'];
    final statusLabel = bedsideStatusWithOverdue(detail, bedsideWorkStatusLabel(status, work: detail));
    return _card(td, [
      Row(
        children: [
          Expanded(
            child: TText(
              _s(detail['title']).isEmpty ? '—' : _s(detail['title']),
              font: td.fontTitleSmall,
              style: TextStyle(fontWeight: FontWeight.w600, color: td.textColorPrimary),
            ),
          ),
          _chip(td, statusLabel, _statusColor(td, status)),
        ],
      ),
      const SizedBox(height: 6),
      _kv(td, '类型', _categoryLabel(_s(detail['category']))),
      _kv(td, '病人', bed.isEmpty ? cureNo : bed),
      if (_s(detail['barcode']).isNotEmpty) _kv(td, '条码', _s(detail['barcode'])),
      if (_s(detail['planTime']).isNotEmpty) _kv(td, '计划时间', formatDateTime(_s(detail['planTime']))),
      if (_s(detail['dueTime']).isNotEmpty) _kv(td, '截止时间', formatDateTime(_s(detail['dueTime']))),
      if (_s(detail['startedAt']).isNotEmpty) _kv(td, '开始时间', formatDateTime(_s(detail['startedAt']))),
      if (_s(detail['endedAt']).isNotEmpty) _kv(td, '结束时间', formatDateTime(_s(detail['endedAt']))),
    ]);
  }

  /// 单个流程节点：左侧时间轴（连线 + 节点），右侧步骤信息（对齐输血详情）。
  Widget _stepNode(
    TThemeData td,
    Map<String, dynamic> detail,
    Map<String, dynamic> step,
    Map<String, dynamic>? event,
    String currentAction, {
    required bool first,
    required bool last,
  }) {
    final code = _s(step['action']);
    final done = event != null;
    final pending = !done && code.toUpperCase() == currentAction;
    final label = done ? '已完成' : (pending ? '待执行' : '未开始');
    final color = done
        ? td.successColor
        : pending
            ? td.warningColor
            : td.textColorSecondary;
    final typeLabel = switch (_s(step['stepType']).toUpperCase()) {
      'RECORD' => '文书',
      'TOUR' => '巡视',
      _ => '执行',
    };
    final meta = [
      if (done) formatDateTime(_s(event['eventAt'])),
      if (done && _s(event['operName']).isNotEmpty) '执行 ${_s(event['operName'])}',
      if (done && _s(event['otherName']).isNotEmpty) '复核 ${_s(event['otherName'])}',
      if (done) _outboundLabel(_s(event['outboundStatus'])),
    ].where((e) => e.isNotEmpty).join(' · ');
    final sheetCode = _s((step['uiOptions'] as Map?)?['sheetCode']);
    final recordId = done ? _s((event['payload'] as Map?)?['recordId']) : '';
    final canViewSheet = done && _s(step['stepType']).toUpperCase() == 'RECORD' && recordId.isNotEmpty && sheetCode.isNotEmpty;

    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            width: 24,
            child: Column(
              children: [
                Container(
                  width: 2,
                  height: 6,
                  color: first ? Colors.transparent : td.componentStroke,
                ),
                Container(
                  width: 12,
                  height: 12,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: done
                        ? color
                        : pending
                            ? color.withValues(alpha: 0.15)
                            : td.bgColorContainer,
                    border: Border.all(color: color, width: 2),
                  ),
                ),
                Expanded(
                  child: Container(
                    width: 2,
                    color: last ? Colors.transparent : td.componentStroke,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(bottom: last ? 10 : 16, top: 1),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: TText(
                          _s(step['actionName']).isEmpty ? code : _s(step['actionName']),
                          font: td.fontBodyMedium,
                          style: TextStyle(
                            color: done || pending ? td.textColorPrimary : td.textColorSecondary,
                            fontWeight: done || pending ? FontWeight.w600 : FontWeight.w400,
                          ),
                        ),
                      ),
                      TText(label, font: td.fontBodySmall, style: TextStyle(color: color)),
                    ],
                  ),
                  const SizedBox(height: 2),
                  _muted(td, '$typeLabel · $code'),
                  if (meta.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    _muted(td, meta),
                  ],
                  if (canViewSheet)
                    Align(
                      alignment: Alignment.centerRight,
                      child: TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.text,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: () => _openSheet(detail, _s(step['actionName']), sheetCode, recordId),
                        child: const Text('查看文书'),
                      ),
                    ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  /// 独立入口：不参与主流程时间轴，单独展示执行情况（entries VO 直接带 sheetCode）。
  Widget _entryRow(
    TThemeData td,
    Map<String, dynamic> detail,
    Map<String, dynamic> step,
    Map<String, dynamic>? event, {
    required bool first,
  }) {
    final code = _s(step['action']);
    final done = event != null;
    final label = done ? '已执行' : '未执行';
    final color = done ? td.successColor : td.textColorSecondary;
    final meta = [
      if (done) formatDateTime(_s(event['eventAt'])),
      if (done && _s(event['operName']).isNotEmpty) '执行 ${_s(event['operName'])}',
      if (done && _s(event['otherName']).isNotEmpty) '复核 ${_s(event['otherName'])}',
      if (done) _outboundLabel(_s(event['outboundStatus'])),
    ].where((e) => e.isNotEmpty).join(' · ');
    final payload = (event?['payload'] as Map?)?.cast<String, dynamic>();
    final sheetCode = _s(step['sheetCode']).isEmpty ? _s(payload?['sheetCode']) : _s(step['sheetCode']);
    final recordId = _s(payload?['recordId']);
    final canViewSheet = done && recordId.isNotEmpty && sheetCode.isNotEmpty;

    return Container(
      padding: const EdgeInsets.symmetric(vertical: 8),
      decoration: BoxDecoration(
        border: first ? null : Border(top: BorderSide(color: td.componentStroke, width: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: TText(
                  _s(step['actionName']).isEmpty ? code : _s(step['actionName']),
                  font: td.fontBodyMedium,
                  style: TextStyle(color: td.textColorPrimary),
                ),
              ),
              _chip(td, label, color),
            ],
          ),
          const SizedBox(height: 2),
          _muted(td, '独立入口 · $code'),
          if (meta.isNotEmpty) ...[
            const SizedBox(height: 2),
            _muted(td, meta),
          ],
          if (canViewSheet)
            Align(
              alignment: Alignment.centerRight,
              child: TButton(
                size: TButtonSize.small,
                variant: TButtonVariant.text,
                colorPreset: TButtonColorPreset.primary,
                onPressed: () => _openSheet(detail, _s(step['actionName']), sheetCode, recordId),
                child: const Text('查看文书'),
              ),
            ),
        ],
      ),
    );
  }

  Future<void> _openSheet(
    Map<String, dynamic> detail,
    String sheetName,
    String sheetCode,
    String recordId,
  ) async {
    final cureNo = _s(detail['cureNo']);
    if (cureNo.isEmpty) return;
    final wardCode = _s(detail['wardCode']);
    await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: sheetName,
      cureNo: cureNo,
      recordId: recordId,
      mode: 'view',
      accessPermission: Perm.clinicalBedside,
      wardCode: wardCode.isEmpty ? null : wardCode,
    );
  }

  Widget _sectionTitle(TThemeData td, String text) => Padding(
        padding: const EdgeInsets.fromLTRB(4, 4, 4, 6),
        child: TText(
          text,
          font: td.fontTitleSmall,
          style: TextStyle(fontWeight: FontWeight.w600, color: td.textColorPrimary),
        ),
      );

  Widget _card(TThemeData td, List<Widget> children) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        decoration: BoxDecoration(
          color: td.bgColorContainer,
          borderRadius: BorderRadius.circular(td.radiusLarge),
          border: Border.all(color: td.componentStroke, width: 0.5),
        ),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: children),
      );

  Widget _kv(TThemeData td, String label, String value) => Padding(
        padding: const EdgeInsets.only(bottom: 3),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SizedBox(width: 68, child: _muted(td, label)),
            Expanded(
              child: TText(
                value.isEmpty ? '-' : value,
                font: td.fontBodySmall,
                style: TextStyle(color: td.textColorPrimary),
              ),
            ),
          ],
        ),
      );

  Widget _muted(TThemeData td, String text) => TText(
        text,
        font: td.fontBodySmall,
        style: TextStyle(color: td.textColorSecondary),
      );

  Widget _chip(TThemeData td, String text, Color color) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
        decoration: BoxDecoration(
          color: color.withValues(alpha: 0.12),
          borderRadius: BorderRadius.circular(4),
        ),
        child: TText(text, font: td.fontBodySmall, style: TextStyle(color: color)),
      );

  Color _statusColor(TThemeData td, Object? status) => switch (bedsideStatusCode(status)) {
        -1 => td.warningColor,
        1 => td.successColor,
        2 || 3 || 4 => td.errorColor,
        _ => td.brandColor,
      };

  String _categoryLabel(String category) => switch (category.toUpperCase()) {
        'MED_ORAL' => '口服药',
        'MED_INJECT' => '注射',
        'INFUSION' => '输液',
        'SKIN' => '皮试',
        'SPECIMEN' => '标本采集',
        'CARE_OP' => '护理治疗',
        'CARE_OP_SCAN' => '护理治疗·器具',
        _ => category.isEmpty ? '—' : category,
      };

  String _outboundLabel(String raw) => switch (raw.toUpperCase()) {
        'SUCCESS' => '已回写 HIS',
        'LOCAL' => '本地留痕',
        _ => '',
      };

  List<Map<String, dynamic>> _listOfMaps(Object? raw) {
    if (raw is! List) return <Map<String, dynamic>>[];
    return raw.whereType<Map>().map((e) => e.cast<String, dynamic>()).toList();
  }

  String _s(Object? raw) => '${raw ?? ''}'.trim();

}
