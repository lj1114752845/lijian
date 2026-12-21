import 'dart:async';
import 'dart:io';

import 'package:tdesign_flutter/tdesign_flutter.dart';

import 'models.dart';
import 'voice_recorder.dart';
import 'voice_transcriber.dart';

enum VoiceInputPhase { ready, recording, uploading, review }

/// 打开通用语音录入弹层；确认返回非空行，取消返回 null。
Future<List<VoiceReviewRow>?> showVoiceInputSheet(
  BuildContext context, {
  required List<VoiceField> fields,
  required VoiceTranscriber transcriber,
  Map<String, String> currentValues = const {},
  String title = '语音录入',
  int maxDurationMs = 60000,
}) {
  if (fields.isEmpty) return Future.value(null);
  return showModalBottomSheet<List<VoiceReviewRow>>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    useRootNavigator: true,
    backgroundColor: Colors.transparent,
    builder: (_) => _VoiceInputSheet(
      fields: fields,
      transcriber: transcriber,
      currentValues: currentValues,
      title: title,
      maxDurationMs: maxDurationMs,
    ),
  );
}

class _VoiceInputSheet extends StatefulWidget {
  const _VoiceInputSheet({
    required this.fields,
    required this.transcriber,
    required this.currentValues,
    required this.title,
    required this.maxDurationMs,
  });

  final List<VoiceField> fields;
  final VoiceTranscriber transcriber;
  final Map<String, String> currentValues;
  final String title;
  final int maxDurationMs;

  @override
  State<_VoiceInputSheet> createState() => _VoiceInputSheetState();
}

class _VoiceInputSheetState extends State<_VoiceInputSheet> {
  final VoiceRecorder _recorder = VoiceRecorder();
  final Map<String, TextEditingController> _controllers = {};
  VoiceInputPhase _phase = VoiceInputPhase.ready;
  List<VoiceReviewRow> _rows = const [];
  String _rawText = '';
  int _elapsedMs = 0;
  Timer? _ticker;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    for (final field in widget.fields) {
      _controllers[field.code] = TextEditingController(
        text: widget.currentValues[field.code] ?? '',
      );
    }
  }

  @override
  void dispose() {
    _ticker?.cancel();
    unawaited(_recorder.dispose());
    for (final c in _controllers.values) {
      c.dispose();
    }
    super.dispose();
  }

  void _close([List<VoiceReviewRow>? result]) {
    _ticker?.cancel();
    unawaited(_recorder.cancel());
    Navigator.of(context).pop(result);
  }

  Future<void> _deleteTemp(String path) async {
    try {
      await File(path).delete();
    } catch (_) {
      // 临时文件清理失败不影响录入结果
    }
  }

  Future<void> _start() async {
    if (_busy || _phase == VoiceInputPhase.recording) return;
    setState(() => _busy = true);
    try {
      await _recorder.start();
      if (!mounted) {
        await _recorder.cancel();
        return;
      }
      _elapsedMs = 0;
      _ticker?.cancel();
      _ticker = Timer.periodic(const Duration(milliseconds: 100), (_) {
        if (!mounted) return;
        setState(() => _elapsedMs += 100);
        if (_elapsedMs >= widget.maxDurationMs) {
          _ticker?.cancel();
          unawaited(_stopAndTranscribe());
        }
      });
      setState(() => _phase = VoiceInputPhase.recording);
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _stopAndTranscribe() async {
    if (_busy || _phase != VoiceInputPhase.recording) return;
    _ticker?.cancel();
    setState(() => _busy = true);
    VoiceRecording? recording;
    try {
      recording = await _recorder.stop();
      if (!mounted) return;
      if (recording == null || recording.durationMs < 600) {
        TToast.showText('录音太短，请重新录制', context: context);
        setState(() => _phase = VoiceInputPhase.ready);
        return;
      }
      setState(() => _phase = VoiceInputPhase.uploading);
      final result = await widget.transcriber.transcribe(
        fields: widget.fields,
        audioPath: recording.path,
      );
      if (!mounted) return;
      final previous = {
        for (final field in widget.fields)
          field.code: (_controllers[field.code]?.text ?? '').trim(),
      };
      final rows = mergeVoiceRows(widget.fields, result, previous);
      final text = result.text.trim();
      for (final row in rows) {
        _controllers[row.code]?.text = row.value;
      }
      setState(() {
        _rows = rows;
        _rawText = text.isEmpty
            ? _rawText
            : [_rawText, text].where((e) => e.isNotEmpty).join('\n');
        _phase = VoiceInputPhase.review;
      });
    } catch (e) {
      if (mounted) {
        TToast.showText(
          e is VoiceRecorderException ? e.message : '$e',
          context: context,
        );
        setState(() => _phase = VoiceInputPhase.ready);
      }
    } finally {
      if (recording != null) unawaited(_deleteTemp(recording.path));
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _reRecord() async {
    if (_phase != VoiceInputPhase.review || _busy) return;
    await _start();
  }

  void _confirm() {
    final rows = [
      for (final field in widget.fields)
        VoiceReviewRow(
          field: field,
          value: (_controllers[field.code]?.text ?? '').trim(),
          missing: false,
          outOfRange: _rows
              .where((row) => row.code == field.code)
              .any((row) => row.outOfRange),
        ),
    ].where((row) => row.value.isNotEmpty).toList();
    if (rows.isEmpty) {
      TToast.showText('请至少填写一项', context: context);
      return;
    }
    _close(rows);
  }

  String _durationText(int ms) {
    final total = (ms / 1000).round();
    final minutes = total ~/ 60;
    final seconds = total % 60;
    return '${minutes.toString().padLeft(2, '0')}:${seconds.toString().padLeft(2, '0')}';
  }

  bool get _hasValue => widget.fields.any(
    (field) => (_controllers[field.code]?.text ?? '').trim().isNotEmpty,
  );

  @override
  Widget build(BuildContext context) {
    final inset = MediaQuery.viewInsetsOf(context).bottom;
    final height = (MediaQuery.sizeOf(context).height - inset) * 0.88;
    return Padding(
      padding: EdgeInsets.only(bottom: inset),
      child: SizedBox(
        height: height,
        child: Material(
          color: Theme.of(context).colorScheme.surface,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(12)),
          clipBehavior: Clip.antiAlias,
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 12, 12, 8),
                child: Row(
                  children: [
                    Expanded(
                      child: Text(
                        '${widget.title} · 语音录入',
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.text,
                      onPressed: () => _close(),
                      child: const Text('关闭'),
                    ),
                  ],
                ),
              ),
              const Divider(height: 1),
              Expanded(child: _body(context)),
              SafeArea(
                top: false,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
                  child: _footer(context),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _body(BuildContext context) {
    if (_phase == VoiceInputPhase.uploading) {
      return const Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [TLoading(size: 32), SizedBox(height: 12), Text('正在识别…')],
        ),
      );
    }
    if (_phase == VoiceInputPhase.review) return _reviewBody(context);
    return _readyBody(context);
  }

  Widget _readyBody(BuildContext context) {
    final recording = _phase == VoiceInputPhase.recording;
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
      children: [
        Center(
          child: Container(
            width: 72,
            height: 72,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: Theme.of(context).colorScheme.primaryContainer,
            ),
            child: Icon(
              recording ? Icons.graphic_eq : Icons.mic,
              size: 34,
              color: Theme.of(context).colorScheme.primary,
            ),
          ),
        ),
        const SizedBox(height: 8),
        Center(
          child: Text(
            recording ? _durationText(_elapsedMs) : '点击开始录音',
            style: Theme.of(context).textTheme.titleMedium,
          ),
        ),
        const SizedBox(height: 4),
        Center(
          child: Text(
            '请说出指标和数值，例如：体温37.2，脉搏80，疼痛8分。最长 ${widget.maxDurationMs ~/ 1000} 秒。',
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ),
        const SizedBox(height: 16),
        Text('可语音录入项', style: Theme.of(context).textTheme.titleSmall),
        const SizedBox(height: 8),
        for (final field in widget.fields) _fieldCard(context, field),
        const SizedBox(height: 8),
        Text(
          '数字项自动抽数值，文本项自动带入关键词后的内容；确认前均可修改。',
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    );
  }

  Widget _fieldCard(BuildContext context, VoiceField field) {
    final value = (_controllers[field.code]?.text ?? '').trim();
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        border: Border.all(color: Theme.of(context).dividerColor),
        borderRadius: BorderRadius.circular(8),
      ),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(field.caption),
                const SizedBox(height: 2),
                Text(
                  '关键词：${field.key}${value.isEmpty ? '' : ' · 当前：$value'}',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
            ),
          ),
          TTag(
            field.type == VoiceFieldType.number ? '数字' : '文本',
            colorPreset: field.type == VoiceFieldType.number
                ? TTagColorPreset.primary
                : TTagColorPreset.defaultTheme,
            variant: TTagVariant.light,
            size: TTagSize.small,
          ),
        ],
      ),
    );
  }

  Widget _reviewBody(BuildContext context) {
    final numberFields = widget.fields.where(
      (f) => f.type == VoiceFieldType.number,
    );
    final textFields = widget.fields.where(
      (f) => f.type == VoiceFieldType.text,
    );
    final missing = _rows
        .where((r) => r.missing)
        .map((r) => r.field.caption)
        .toList();
    final outOfRange = _rows
        .where((r) => r.outOfRange)
        .map((r) => r.field.caption)
        .toList();
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
      children: [
        if (missing.isNotEmpty || outOfRange.isNotEmpty)
          Wrap(
            spacing: 8,
            runSpacing: 6,
            children: [
              if (missing.isNotEmpty)
                TTag(
                  '未识别：${missing.join('、')}',
                  colorPreset: TTagColorPreset.warning,
                ),
              if (outOfRange.isNotEmpty)
                TTag(
                  '超出范围：${outOfRange.join('、')}',
                  colorPreset: TTagColorPreset.danger,
                ),
            ],
          ),
        if (_rawText.isNotEmpty) ...[
          const SizedBox(height: 12),
          Text('识别原文', style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 4),
          Container(
            constraints: const BoxConstraints(maxHeight: 96),
            padding: const EdgeInsets.all(8),
            decoration: BoxDecoration(
              color: Theme.of(context).colorScheme.surfaceContainerHighest,
              borderRadius: BorderRadius.circular(6),
            ),
            child: SingleChildScrollView(child: Text(_rawText)),
          ),
        ],
        const SizedBox(height: 12),
        for (final field in numberFields) _reviewField(context, field),
        for (final field in textFields)
          _reviewField(context, field, text: true),
        const SizedBox(height: 4),
        Text(
          '可继续录音补充未识别项，已有值会保留；确认后只回填非空项。',
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    );
  }

  void _clearRowFlags(String code) {
    final index = _rows.indexWhere((row) => row.code == code);
    if (index < 0) return;
    final row = _rows[index];
    if (!row.missing && !row.outOfRange) return;
    setState(() {
      final next = List<VoiceReviewRow>.from(_rows);
      next[index] = VoiceReviewRow(field: row.field, value: row.value);
      _rows = next;
    });
  }

  Widget _reviewField(
    BuildContext context,
    VoiceField field, {
    bool text = false,
  }) {
    final row = _rows.where((r) => r.code == field.code).firstOrNull;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: Text(field.caption)),
              if (row?.missing == true)
                const TTag('未识别', colorPreset: TTagColorPreset.warning),
              if (row?.outOfRange == true) ...[
                const SizedBox(width: 6),
                const TTag('超出范围', colorPreset: TTagColorPreset.danger),
              ],
            ],
          ),
          const SizedBox(height: 4),
          TInput(
            controller: _controllers[field.code],
            hintText: '未识别，可手动填写',
            inputType: text
                ? TextInputType.text
                : const TextInputType.numberWithOptions(decimal: true),
            onChanged: (_) => _clearRowFlags(field.code),
          ),
        ],
      ),
    );
  }

  Widget _footer(BuildContext context) {
    if (_phase == VoiceInputPhase.review) {
      return Row(
        children: [
          Expanded(
            child: TButton(
              variant: TButtonVariant.outline,
              onPressed: _busy ? null : _reRecord,
              child: const Text('继续录音'),
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: TButton(
              colorPreset: TButtonColorPreset.primary,
              onPressed: _busy || !_hasValue ? null : _confirm,
              child: const Text('确认回填'),
            ),
          ),
        ],
      );
    }
    if (_phase == VoiceInputPhase.recording) {
      return SizedBox(
        width: double.infinity,
        child: TButton(
          colorPreset: TButtonColorPreset.primary,
          onPressed: _busy ? null : _stopAndTranscribe,
          child: const Text('停止并识别'),
        ),
      );
    }
    return SizedBox(
      width: double.infinity,
      child: TButton(
        colorPreset: TButtonColorPreset.primary,
        onPressed: _busy ? null : _start,
        child: const Text('开始录音'),
      ),
    );
  }
}
