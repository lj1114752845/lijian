import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 出入量合计写入日项目表单（不落库；调用方再点保存）。
class IoPullSum {
  const IoPullSum({
    this.intakeMl,
    this.outputMl,
    this.urineMl,
    this.drainageMl,
    this.stool,
    this.stoolConflict = false,
  });

  final double? intakeMl;
  final double? outputMl;
  final double? urineMl;
  final double? drainageMl;
  final String? stool;
  final bool stoolConflict;
}

/// 打开出入量拉取页；确认后返回合计，取消返回 null。
Future<IoPullSum?> openIoPullSheet(
  BuildContext context, {
  required String cureNo,
  required DateTime day,
}) {
  return Navigator.of(context, rootNavigator: true).push<IoPullSum>(
    MaterialPageRoute(
      fullscreenDialog: true,
      builder: (_) => _IoPullPage(cureNo: cureNo, day: day),
    ),
  );
}

String _isoLocal(DateTime d) {
  final pad = (int n) => n.toString().padLeft(2, '0');
  return '${d.year}-${pad(d.month)}-${pad(d.day)}T${pad(d.hour)}:${pad(d.minute)}:${pad(d.second)}';
}

DateTime _startOfDay(DateTime d) => DateTime(d.year, d.month, d.day);

class _IoPullPage extends ConsumerStatefulWidget {
  const _IoPullPage({required this.cureNo, required this.day});

  final String cureNo;
  final DateTime day;

  @override
  ConsumerState<_IoPullPage> createState() => _IoPullPageState();
}

class _IoPullPageState extends ConsumerState<_IoPullPage> {
  late DateTime _from;
  late DateTime _toExclusive;
  List<VitalIoLine> _lines = const [];
  final Set<String> _selected = {};
  String _sheetCode = '';
  String? _error;
  bool _loading = false;

  @override
  void initState() {
    super.initState();
    _from = _startOfDay(widget.day);
    _toExclusive = _from.add(const Duration(days: 1));
    WidgetsBinding.instance.addPostFrameCallback((_) => _load());
  }

  IoPullSum get _sum {
    var intake = 0.0;
    var output = 0.0;
    var urine = 0.0;
    var drainage = 0.0;
    var hasIn = false;
    var hasOut = false;
    var hasUrine = false;
    var hasDrain = false;
    final stools = <String>[];
    for (final l in _lines) {
      if (!_selected.contains(l.recordId)) continue;
      if (l.intakeMl != null) {
        intake += l.intakeMl!;
        hasIn = true;
      }
      if (l.outputMl != null) {
        output += l.outputMl!;
        hasOut = true;
      }
      if (l.urineMl != null) {
        urine += l.urineMl!;
        hasUrine = true;
      }
      if (l.drainageMl != null) {
        drainage += l.drainageMl!;
        hasDrain = true;
      }
      final s = (l.stool ?? '').trim();
      if (s.isNotEmpty) stools.add(s);
    }
    final uniq = stools.toSet().toList();
    return IoPullSum(
      intakeMl: hasIn ? intake : null,
      outputMl: hasOut ? output : null,
      urineMl: hasUrine ? urine : null,
      drainageMl: hasDrain ? drainage : null,
      stool: uniq.isEmpty ? null : uniq.last,
      stoolConflict: uniq.length > 1,
    );
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await ref.read(nursingRepositoryProvider).fetchIoFromSheet(
            cureNo: widget.cureNo,
            from: _isoLocal(_from),
            to: _isoLocal(_toExclusive),
          );
      if (!mounted) return;
      setState(() {
        _sheetCode = list.sheetCode;
        _lines = list.lines;
        _selected
          ..clear()
          ..addAll(list.lines.where((e) => e.defaultSelected).map((e) => e.recordId));
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _lines = const [];
        _selected.clear();
        _error = e.message;
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _lines = const [];
        _selected.clear();
        _error = '$e';
        _loading = false;
      });
    }
  }

  Future<void> _pickRange() async {
    final pickedDt = await pickDateTimePopup(
      context: context,
      title: '查询日期',
      initial: _from,
      mode: DateTimePickerMode(dateMode: DateMode.date),
    );
    if (pickedDt == null || !mounted) return;
    final picked = DateTime(pickedDt.year, pickedDt.month, pickedDt.day);
    setState(() {
      _from = _startOfDay(picked);
      _toExclusive = _from.add(const Duration(days: 1));
    });
    await _load();
  }

  Future<void> _confirm() async {
    if (_selected.isEmpty) {
      TToast.showText('请至少勾选一条', context: context);
      return;
    }
    final sum = _sum;
    if (sum.stoolConflict) {
      final ok = await TDialog.show<bool>(
        context,
        dialog: const TDialog(
          title: Text('大便不一致'),
          content: Text('勾选记录的大便文案不同，将采用最后一条。仍继续？'),
          actions: [
            TDialogAction(child: Text('返回勾选'), result: false),
            TDialogAction(
              child: Text('继续写入'),
              role: TDialogActionRole.primary,
              result: true,
            ),
          ],
        ),
      );
      if (ok != true || !mounted) return;
    }
    Navigator.of(context).pop(sum);
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final sum = _sum;
    final dayLabel =
        '${_from.year}-${_from.month.toString().padLeft(2, '0')}-${_from.day.toString().padLeft(2, '0')}';
    return Scaffold(
      appBar: const TNavBar(
        useSafeArea: true,
        title: Text('从出入量文书拉取'),
        useDefaultBack: true,
        centerTitle: false,
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
            child: Row(
              children: [
                Expanded(
                  child: TButton(
                    size: TButtonSize.medium,
                    variant: TButtonVariant.outline,
                    onPressed: _loading ? null : _pickRange,
                    child: Text('日期 $dayLabel'),
                  ),
                ),
                const SizedBox(width: 8),
                TButton(
                  size: TButtonSize.medium,
                  variant: TButtonVariant.fill,
                  colorPreset: TButtonColorPreset.primary,
                  onPressed: _loading ? null : _load,
                  child: Text(_loading ? '查询中…' : '查询'),
                ),
              ],
            ),
          ),
          if (_sheetCode.isNotEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Align(
                alignment: Alignment.centerLeft,
                child: TText(
                  '文书 $_sheetCode · 仅列出有总入/总出/尿量/大便/引流的记录',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorSecondary),
                ),
              ),
            ),
          if (sum.stoolConflict)
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 6, 12, 0),
              child: TText(
                '勾选记录的大便文案不同，确认时采用最后一条',
                font: td.fontBodySmall,
                style: TextStyle(color: td.warningColor),
              ),
            ),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 6, 12, 0),
              child: TText(
                _error!,
                font: td.fontBodySmall,
                style: TextStyle(color: td.errorColor),
              ),
            ),
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 4, 4, 0),
            child: Row(
              children: [
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.text,
                  onPressed: () => setState(
                    () => _selected
                      ..clear()
                      ..addAll(_lines.map((e) => e.recordId)),
                  ),
                  child: const Text('全选'),
                ),
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.text,
                  onPressed: () => setState(_selected.clear),
                  child: const Text('清空'),
                ),
              ],
            ),
          ),
          Expanded(
            child: _loading && _lines.isEmpty
                ? const Center(child: TLoading(size: 28))
                : _lines.isEmpty
                    ? const Center(child: TEmpty(emptyText: '该区间无合计记录'))
                    : ListView.separated(
                        padding: const EdgeInsets.fromLTRB(8, 0, 8, 8),
                        itemCount: _lines.length,
                        separatorBuilder: (_, __) => const SizedBox(height: 6),
                        itemBuilder: (context, i) {
                          final l = _lines[i];
                          final on = _selected.contains(l.recordId);
                          return DecoratedBox(
                            decoration: BoxDecoration(
                              color: td.bgColorContainer,
                              borderRadius: BorderRadius.circular(td.radiusLarge),
                              border: Border.all(color: td.componentStroke, width: 0.5),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                TCheckbox(
                                  title:
                                      '${formatDateTime(l.bizTime)} · ${l.createName?.trim().isNotEmpty == true ? l.createName! : '—'}',
                                  value: on,
                                  showDivider: false,
                                  onChanged: (v) {
                                    setState(() {
                                      if (v == true) {
                                        _selected.add(l.recordId);
                                      } else {
                                        _selected.remove(l.recordId);
                                      }
                                    });
                                  },
                                ),
                                Padding(
                                  padding: const EdgeInsets.fromLTRB(44, 0, 12, 10),
                                  child: TText(
                                    '入 ${l.intakeMl ?? '—'} · 出 ${l.outputMl ?? '—'} · 尿 ${l.urineMl ?? '—'} · 大便 ${l.stool?.trim().isNotEmpty == true ? l.stool! : '—'} · 引流 ${l.drainageMl ?? '—'}',
                                    font: td.fontBodySmall,
                                    style: TextStyle(color: td.textColorSecondary),
                                  ),
                                ),
                              ],
                            ),
                          );
                        },
                      ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  TText(
                    '勾选合计：入 ${sum.intakeMl ?? '—'} · 出 ${sum.outputMl ?? '—'} · 尿 ${sum.urineMl ?? '—'} · 大便 ${sum.stool ?? '—'} · 引流 ${sum.drainageMl ?? '—'}（${_selected.length} 条）',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorPrimary),
                  ),
                  const SizedBox(height: 8),
                  TButton(
                    size: TButtonSize.large,
                    variant: TButtonVariant.fill,
                    colorPreset: TButtonColorPreset.primary,
                    onPressed: _selected.isEmpty ? null : _confirm,
                    child: const Text('确认写入'),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}
