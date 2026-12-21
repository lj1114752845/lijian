import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_detail_view_model.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 输血执行详情（只读）：查看某血袋的流程步骤执行情况、核对记录；
/// 文书类步骤可直接打开已归档文书。
class TransfusionDetailPage extends ConsumerStatefulWidget {
  const TransfusionDetailPage({
    super.key,
    required this.transfusionId,
    required this.bagId,
  });

  final String transfusionId;
  final String bagId;

  @override
  ConsumerState<TransfusionDetailPage> createState() =>
      _TransfusionDetailPageState();
}

class _TransfusionDetailPageState extends ConsumerState<TransfusionDetailPage> {
  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final skin = ref.watch(skinProvider);
    final detailAsync = ref.watch(
      transfusionDetailProvider(widget.transfusionId),
    );
    return Scaffold(
      appBar: const TNavBar(
        useSafeArea: true,
        title: Text('输血详情'),
        useDefaultBack: true,
        centerTitle: false,
      ),
      body: detailAsync.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (detail) {
          final bag = _findBag(detail);
          if (bag == null) {
            return const Center(child: TEmpty(emptyText: '未找到血袋'));
          }
          final events = _bagItems(detail['events'], widget.bagId);
          final steps = visibleTransfusionDetailSteps(
            steps: _listOfMaps(detail['flowSteps'])
                .where((e) => e['isEntry'] != true),
            caseEvents: _listOfMaps(detail['events']),
            bagId: widget.bagId,
          );
          final currentAction = resolveTransfusionNextAction(
            bag: bag,
            allSteps: _listOfMaps(detail['flowSteps']),
          );
          // 发血核血步骤停用且未执行时隐藏；已有历史 RECEIVE 时保留。
          final receiveEnabled = steps.any(
            (e) => _s(e['action']).toUpperCase() == 'RECEIVE',
          );
          final checks = _bagItems(detail['checks'], widget.bagId)
              .where(
                (c) =>
                    receiveEnabled ||
                    _s(c['checkType']).toUpperCase() != 'ISSUE',
              )
              .toList();
          // 独立入口来自详情与血袋 VO，按 action 去重。
          final entries = _entrySteps(detail, bag, widget.bagId);
          final cancelEvent = _findEvent(events, 'CANCEL');
          final cancelReason = _s(
            (cancelEvent?['payload'] as Map?)?['cancelReason'],
          );
          final cancelStage = _s(
            (cancelEvent?['payload'] as Map?)?['cancelStage'],
          ).toUpperCase();
          final cancelTitle = cancelStage == 'IN_PROGRESS' ? '执行中作废' : '已取消输血';
          return ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 20),
            children: [
              _bagCard(
                td,
                bag,
                transfusionBagStatusColor(bag, skin, fallback: td.brandColor),
              ),
              if (cancelEvent != null) ...[
                const SizedBox(height: 8),
                _noticeCard(
                  td,
                  cancelReason.isEmpty
                      ? cancelTitle
                      : '$cancelTitle：$cancelReason',
                ),
              ],
              const SizedBox(height: 8),
              _sectionTitle(td, '流程执行'),
              _card(td, [
                if (steps.isEmpty)
                  _muted(td, '流程配置为空或已停用')
                else
                  for (var i = 0; i < steps.length; i++)
                    _stepNode(
                      td,
                      detail,
                      bag,
                      steps[i],
                      _findEvent(events, _s(steps[i]['action'])),
                      currentAction,
                      first: i == 0,
                      last: i == steps.length - 1,
                    ),
              ]),
              const SizedBox(height: 8),
              _sectionTitle(td, '核对记录'),
              _card(td, [
                if (checks.isEmpty)
                  _muted(td, '暂无核对记录')
                else
                  for (var i = 0; i < checks.length; i++)
                    _checkRow(td, checks[i], first: i == 0),
              ]),
              if (entries.isNotEmpty) ...[
                const SizedBox(height: 8),
                _sectionTitle(td, '独立入口'),
                _card(td, [
                  for (var i = 0; i < entries.length; i++)
                    _entryRow(
                      td,
                      detail,
                      bag,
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

  Map<String, dynamic>? _findBag(Map<String, dynamic> detail) {
    for (final e in _listOfMaps(detail['bags'])) {
      if (_s(e['id']) == widget.bagId) return e;
    }
    return null;
  }

  List<Map<String, dynamic>> _bagItems(Object? raw, String bagId) =>
      _listOfMaps(raw).where((e) => _s(e['bagId']) == bagId).toList();

  Map<String, dynamic>? _findEvent(
    List<Map<String, dynamic>> events,
    String action,
  ) {
    for (final e in events) {
      if (_s(e['action']).toUpperCase() == action.toUpperCase()) return e;
    }
    return null;
  }

  Widget _bagCard(TThemeData td, Map<String, dynamic> bag, Color statusColor) {
    final bloodType = [
      _s(bag['abo']),
      _s(bag['rh']),
    ].where((e) => e.isNotEmpty).join(' ');
    final detail = [
      _s(bag['productName']),
      bloodType,
      _s(bag['volumeText']),
    ].where((e) => e.isNotEmpty).join(' · ');
    return _card(td, [
      Row(
        children: [
          Expanded(
            child: TText(
              _s(bag['bagNo']).isEmpty ? '—' : _s(bag['bagNo']),
              font: td.fontTitleSmall,
              style: TextStyle(
                fontWeight: FontWeight.w600,
                color: td.textColorPrimary,
              ),
            ),
          ),
          _chip(
            td,
            transfusionBagStatusLabel(bag),
            statusColor,
          ),
        ],
      ),
      if (detail.isNotEmpty) ...[const SizedBox(height: 6), _muted(td, detail)],
      const SizedBox(height: 6),
      _kv(
        td,
        '病人',
        '${_s(bag['bedNo']).isEmpty ? '' : '${_s(bag['bedNo'])}床 '}${_s(bag['patientName'])}',
      ),
      _kv(td, '发血时间', formatDateTime(_s(bag['issueTime']))),
      if (_s(bag['planTime']).isNotEmpty)
        _kv(td, '计划输血', formatDateTime(_s(bag['planTime']))),
      if (_s(bag['receivedAt']).isNotEmpty)
        _kv(td, '核收时间', formatDateTime(_s(bag['receivedAt']))),
      if (_s(bag['startedAt']).isNotEmpty)
        _kv(td, '开始时间', formatDateTime(_s(bag['startedAt']))),
      if (_s(bag['endedAt']).isNotEmpty)
        _kv(td, '结束时间', formatDateTime(_s(bag['endedAt']))),
      if (_s(bag['returnedAt']).isNotEmpty)
        _kv(td, '回收时间', formatDateTime(_s(bag['returnedAt']))),
    ]);
  }

  /// 单个流程节点：左侧时间轴（连线 + 节点），右侧步骤信息。
  Widget _stepNode(
    TThemeData td,
    Map<String, dynamic> detail,
    Map<String, dynamic> bag,
    Map<String, dynamic> step,
    Map<String, dynamic>? event,
    String currentAction, {
    required bool first,
    required bool last,
  }) {
    final code = _s(step['action']);
    final done = event != null;
    final pending = !done && code.toUpperCase() == currentAction;
    final payload = (event?['payload'] as Map?)?.cast<String, dynamic>();
    final aborted =
        done && _s(payload?['terminationType']).toUpperCase() == 'ABORTED';
    final voided =
        aborted && _s(payload?['cancelStage']).toUpperCase() == 'IN_PROGRESS';
    final abortReason = _s(payload?['abortReason']);
    final label = done
        ? (voided ? '执行中作废' : (aborted ? '已中止' : '已完成'))
        : (pending ? '待执行' : '未开始');
    final color = done
        ? (aborted ? td.errorColor : td.successColor)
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
      if (done && _s(event['operName']).isNotEmpty)
        '执行 ${_s(event['operName'])}',
      if (done && _s(event['otherName']).isNotEmpty)
        '复核 ${_s(event['otherName'])}',
      if (aborted)
        '${voided ? '作废' : '中止'}${abortReason.isEmpty ? '' : '：$abortReason'}',
      if (done) _outboundLabel(_s(event['outboundStatus'])),
    ].where((e) => e.isNotEmpty).join(' · ');
    final sheetCode = _s((step['uiOptions'] as Map?)?['sheetCode']);
    final recordId = done ? _s((event['payload'] as Map?)?['recordId']) : '';
    final canViewSheet =
        done &&
        _s(step['stepType']).toUpperCase() == 'RECORD' &&
        recordId.isNotEmpty &&
        sheetCode.isNotEmpty;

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
                          _s(step['actionName']).isEmpty
                              ? code
                              : _s(step['actionName']),
                          font: td.fontBodyMedium,
                          style: TextStyle(
                            color: done || pending
                                ? td.textColorPrimary
                                : td.textColorSecondary,
                            fontWeight: done || pending
                                ? FontWeight.w600
                                : FontWeight.w400,
                          ),
                        ),
                      ),
                      TText(
                        label,
                        font: td.fontBodySmall,
                        style: TextStyle(color: color),
                      ),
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
                        onPressed: () =>
                            _openSheet(detail, bag, step, sheetCode, recordId),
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

  /// 独立入口：不参与主流程时间轴，统一放在页面最下面展示执行情况。
  Widget _entryRow(
    TThemeData td,
    Map<String, dynamic> detail,
    Map<String, dynamic> bag,
    Map<String, dynamic> step,
    Map<String, dynamic>? event, {
    required bool first,
  }) {
    final code = _s(step['action']);
    final done = event != null;
    final label = done ? '已执行' : '未执行';
    final color = done ? td.successColor : td.textColorSecondary;
    final payload = (event?['payload'] as Map?)?.cast<String, dynamic>();
    final cancelReason = _s(payload?['cancelReason']);
    final meta = [
      if (done) formatDateTime(_s(event['eventAt'])),
      if (done && _s(event['operName']).isNotEmpty)
        '执行 ${_s(event['operName'])}',
      if (done && _s(event['otherName']).isNotEmpty)
        '复核 ${_s(event['otherName'])}',
      if (done &&
          _s(event['action']).toUpperCase() == 'CANCEL' &&
          cancelReason.isNotEmpty)
        '原因：$cancelReason',
      if (done) _outboundLabel(_s(event['outboundStatus'])),
    ].where((e) => e.isNotEmpty).join(' · ');
    final uiSheetCode = _s((step['uiOptions'] as Map?)?['sheetCode']);
    final sheetCode = uiSheetCode.isNotEmpty
        ? uiSheetCode
        : _s(payload?['sheetCode']);
    final recordId = _s(payload?['recordId']);
    final canViewSheet = done && recordId.isNotEmpty && sheetCode.isNotEmpty;

    return Container(
      padding: const EdgeInsets.symmetric(vertical: 8),
      decoration: BoxDecoration(
        border: first
            ? null
            : Border(top: BorderSide(color: td.componentStroke, width: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: TText(
                  _s(step['actionName']).isEmpty
                      ? code
                      : _s(step['actionName']),
                  font: td.fontBodyMedium,
                  style: TextStyle(color: td.textColorPrimary),
                ),
              ),
              _chip(td, label, color),
            ],
          ),
          const SizedBox(height: 2),
          _muted(td, '独立入口 · $code'),
          if (meta.isNotEmpty) ...[const SizedBox(height: 2), _muted(td, meta)],
          if (canViewSheet)
            Align(
              alignment: Alignment.centerRight,
              child: TButton(
                size: TButtonSize.small,
                variant: TButtonVariant.text,
                colorPreset: TButtonColorPreset.primary,
                onPressed: () =>
                    _openSheet(detail, bag, step, sheetCode, recordId),
                child: const Text('查看文书'),
              ),
            ),
        ],
      ),
    );
  }

  Widget _noticeCard(TThemeData td, String text) => Container(
    width: double.infinity,
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
    decoration: BoxDecoration(
      color: td.errorColor.withValues(alpha: 0.08),
      borderRadius: BorderRadius.circular(8),
      border: Border.all(
        color: td.errorColor.withValues(alpha: 0.3),
        width: 0.5,
      ),
    ),
    child: TText(
      text,
      font: td.fontBodySmall,
      style: TextStyle(color: td.errorColor),
    ),
  );

  Widget _checkRow(
    TThemeData td,
    Map<String, dynamic> check, {
    required bool first,
  }) {
    final type = switch (_s(check['checkType']).toUpperCase()) {
      'ISSUE' => '发血核对',
      'BEDSIDE' => '床旁双人核对',
      _ => _s(check['checkType']),
    };
    final status = transfusionCheckStatusLabel(check['status']);
    final by =
        [
          _s(check['checkName']),
          _s(check['checkBy']),
        ].where((e) => e.isNotEmpty).firstOrNull ??
        '';
    final other =
        [
          _s(check['otherName']),
          _s(check['otherBy']),
        ].where((e) => e.isNotEmpty).firstOrNull ??
        '';
    return Container(
      padding: const EdgeInsets.symmetric(vertical: 8),
      decoration: BoxDecoration(
        border: first
            ? null
            : Border(top: BorderSide(color: td.componentStroke, width: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: TText(type, font: td.fontBodyMedium)),
              _chip(
                td,
                status,
                transfusionCheckStatusCode(check['status']) == WorkStatus.done
                    ? td.successColor
                    : td.textColorSecondary,
              ),
            ],
          ),
          const SizedBox(height: 2),
          _muted(
            td,
            [
              if (_s(check['checkTime']).isNotEmpty)
                formatDateTime(_s(check['checkTime'])),
              if (by.isNotEmpty) '核对 $by',
              if (other.isNotEmpty) '复核 $other',
            ].where((e) => e.isNotEmpty).join(' · '),
          ),
        ],
      ),
    );
  }

  Future<void> _openSheet(
    Map<String, dynamic> detail,
    Map<String, dynamic> bag,
    Map<String, dynamic> step,
    String sheetCode,
    String recordId,
  ) async {
    final cureNo = _s(bag['cureNo']);
    if (cureNo.isEmpty) return;
    final transfusion = (detail['transfusion'] as Map?)
        ?.cast<String, dynamic>();
    final wardCode = _s(transfusion?['wardCode']);
    await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: _s(step['actionName']),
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
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: children,
    ),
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
    child: TText(
      text,
      font: td.fontBodySmall,
      style: TextStyle(color: color),
    ),
  );

  String _outboundLabel(String raw) => switch (raw.toUpperCase()) {
    'SUCCESS' => '已回写 HIS',
    'LOCAL' => '本地留痕',
    _ => '',
  };

  /// 汇总独立入口：按 action 去重后按 sortNo 排序。
  List<Map<String, dynamic>> _entrySteps(
    Map<String, dynamic> detail,
    Map<String, dynamic> bag,
    String bagId,
  ) {
    final merged = <String, Map<String, dynamic>>{};
    void add(Map<String, dynamic> e) {
      final code = _s(e['action']).toUpperCase();
      if (code.isEmpty || merged.containsKey(code)) return;
      merged[code] = e;
    }

    _listOfMaps(detail['entries']).forEach(add);
    _listOfMaps(bag['entries']).forEach(add);
    return visibleTransfusionDetailSteps(
      steps: merged.values,
      caseEvents: _listOfMaps(detail['events']),
      bagId: bagId,
    );
  }

  List<Map<String, dynamic>> _listOfMaps(Object? raw) {
    if (raw is! List) return <Map<String, dynamic>>[];
    return raw.whereType<Map>().map((e) => e.cast<String, dynamic>()).toList();
  }

  String _s(Object? raw) => '${raw ?? ''}'.trim();

}
