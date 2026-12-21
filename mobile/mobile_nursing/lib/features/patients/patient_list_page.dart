import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/clinical/clinical_modules.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/patients/widgets/patient_tile.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/shell/shell_tab_provider.dart';
import 'package:mobile_nursing/core/scan/hardware_scan.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class PatientListPage extends ConsumerStatefulWidget {
  const PatientListPage({super.key});

  @override
  ConsumerState<PatientListPage> createState() => _PatientListPageState();
}

class _PatientListPageState extends ConsumerState<PatientListPage> {
  String? _openCureNo;

  /// 与床位卡一致：管辖 = 当前用户是该病人的医生或责任护士。
  bool _mineOnly = false;

  /// 病人 Tab 在底栏中的分支索引。
  static const _patientsBranch = 0;

  /// 硬件扫码是否处于监听中；只在病人 Tab 活跃时开启。
  bool _scanOn = false;
  bool? _hardwareSupported;
  int _scanEpoch = 0;
  bool _opening = false;
  String? _lastRaw;
  DateTime? _lastRawAt;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _syncScanner());
  }

  @override
  void dispose() {
    _scanEpoch++;
    _scanOn = false;
    HardwareScan.stop();
    super.dispose();
  }

  /// 切到病人 Tab 才开始收码，切走立即停，避免和别的页面抢扫码通道。
  Future<void> _syncScanner() async {
    final epoch = ++_scanEpoch;
    if (ref.read(activeShellBranchProvider) != _patientsBranch) {
      if (_scanOn) {
        _scanOn = false;
        await HardwareScan.stop();
      }
      return;
    }
    // 通道可能已被其它页面（如扫码执行页）抢占停止：按实际状态判断，而非仅本地标志
    if (_scanOn && HardwareScan.isActive) return;
    final supported = _hardwareSupported ??=
        (await HardwareScan.probe()).hardware;
    if (epoch != _scanEpoch || !supported) return;
    final ok = await HardwareScan.start(_onScan);
    if (epoch != _scanEpoch) {
      if (ok) await HardwareScan.stop();
      return;
    }
    _scanOn = ok;
  }

  Future<void> _onScan(String raw) async {
    final value = raw.trim();
    if (value.isEmpty || _opening) return;
    // 详情等页面盖在列表上时不响应，避免连扫串页。
    if (!mounted || !(ModalRoute.of(context)?.isCurrent ?? false)) return;
    final now = DateTime.now();
    final last = _lastRawAt;
    if (_lastRaw == value &&
        last != null &&
        now.difference(last) < const Duration(seconds: 1)) {
      return;
    }
    _lastRaw = value;
    _lastRawAt = now;

    List<BedPatient>? patients = ref.read(patientsProvider).valueOrNull;
    if (patients == null) {
      try {
        patients = await ref.read(patientsProvider.future);
      } catch (_) {
        patients = null;
      }
    }
    if (patients == null) return;
    final hit = _matchPatient(patients, value);
    if (hit == null) {
      if (!mounted) return;
      TToast.showText('未找到病人：$value', context: context);
      return;
    }

    _opening = true;
    _scanEpoch++;
    _scanOn = false;
    await HardwareScan.stop();
    if (!mounted) {
      _opening = false;
      return;
    }
    await context.push('/patients/${Uri.encodeComponent(hit.cureNo)}');
    _opening = false;
    if (!mounted) return;
    await _syncScanner();
  }

  Future<void> _refresh() async {
    ref.invalidate(patientsProvider);
    ref.invalidate(wardsProvider);
    await ref.read(patientsProvider.future);
  }

  @override
  Widget build(BuildContext context) {
    ref.listen<int>(activeShellBranchProvider, (_, _) => _syncScanner());
    final patientsAsync = ref.watch(patientsProvider);
    final td = context.tTheme;
    final user = ref.watch(currentUserProvider);
    final canClinical = Perm.clinicalMobileModules.any(
      (c) => user?.hasPermission(c) ?? false,
    );

    final empNo = (ref.watch(currentUserProvider)?.empNo ?? '').trim();
    return Scaffold(
      appBar: NursingAppBar(
        title: '病人',
        showWard: true,
        actions: [
          AppBarDropdownButton(
            label: _mineOnly ? '我的管辖' : '全部',
            onTap: () async {
              final picked = await showAppBarDropdown<bool>(
                context: context,
                builder: (close) => ListView(
                  shrinkWrap: true,
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  children: [
                    _ScopeTile(
                      title: '我的管辖',
                      selected: _mineOnly,
                      onTap: () => close(true),
                    ),
                    _ScopeTile(
                      title: '全部',
                      selected: !_mineOnly,
                      onTap: () => close(false),
                    ),
                  ],
                ),
              );
              if (picked == null) return;
              setState(() => _mineOnly = picked);
            },
          ),
        ],
      ),
      body: patientsAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: _refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            children: [
              SizedBox(
                height: MediaQuery.sizeOf(context).height * 0.5,
                child: Center(child: TEmpty(emptyText: '$e')),
              ),
            ],
          ),
        ),
        data: (patients) {
          final shown = _mineOnly
              ? patients.where((p) => _isMyCharge(p, empNo)).toList()
              : patients;
          if (shown.isEmpty) {
            return NursingPullRefresh(
              onRefresh: _refresh,
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  SizedBox(
                    height: 240,
                    child: Center(
                      child: TEmpty(
                        emptyText: patients.isEmpty ? '当前病区暂无在床病人' : '暂无管辖病人',
                      ),
                    ),
                  ),
                ],
              ),
            );
          }
          return NursingPullRefresh(
            onRefresh: _refresh,
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: EdgeInsets.zero,
              itemCount: shown.length,
              itemBuilder: (context, i) {
                final p = shown[i];
                final open = canClinical && _openCureNo == p.cureNo;
                final id = Uri.encodeComponent(p.cureNo);
                return Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    PatientTile(
                      patient: p,
                      onBedTap: () => context.push('/patients/$id'),
                      trailing: canClinical
                          ? Icon(
                              open ? TIcons.chevron_up : TIcons.chevron_down,
                              size: 18,
                              color: td.textColorPlaceholder,
                            )
                          : null,
                      onTap: () {
                        if (!canClinical) {
                          context.push('/patients/$id');
                          return;
                        }
                        setState(() => _openCureNo = open ? null : p.cureNo);
                      },
                    ),
                    if (open) _ActionRow(cureNoEncoded: id),
                  ],
                );
              },
            ),
          );
        },
      ),
    );
  }
}

/// 扫码值命中病人：腕带（诊疗号）优先，其次床号；床号忽略前导 0。
BedPatient? _matchPatient(List<BedPatient> patients, String raw) {
  final value = raw.trim();
  if (value.isEmpty) return null;
  for (final p in patients) {
    if (p.cureNo.trim() == value) return p;
  }
  final bed = _stripLeadingZero(value);
  for (final p in patients) {
    final no = p.bedNo.trim();
    if (no.isEmpty) continue;
    if (no == value || _stripLeadingZero(no) == bed) return p;
  }
  return null;
}

String _stripLeadingZero(String v) => v.replaceFirst(RegExp(r'^0+(?=\d)'), '');

bool _isMyCharge(BedPatient patient, String empNo) {
  if (empNo.isEmpty) return false;
  return patient.doctors.any((d) => d.empNo.trim() == empNo) ||
      patient.nurses.any((n) => n.empNo.trim() == empNo);
}

class _ScopeTile extends StatelessWidget {
  const _ScopeTile({
    required this.title,
    required this.selected,
    required this.onTap,
  });

  final String title;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return InkWell(
      onTap: onTap,
      child: Container(
        color: selected ? td.brandColorLight : null,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        child: Row(
          children: [
            Expanded(
              child: TText(
                title,
                font: td.fontBodyLarge,
                style: TextStyle(
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                  color: selected ? td.brandColor : td.textColorPrimary,
                ),
              ),
            ),
            if (selected) Icon(TIcons.check, size: 18, color: td.brandColor),
          ],
        ),
      ),
    );
  }
}

class _ActionRow extends ConsumerWidget {
  const _ActionRow({required this.cureNoEncoded});

  final String cureNoEncoded;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final user = ref.watch(currentUserProvider);
    final line = Color(skin.border);
    final id = cureNoEncoded;

    final available = clinicalModules
        .where((m) => user?.hasPermission(m.permission) ?? false)
        .toList();
    if (available.isEmpty) return const SizedBox.shrink();

    return DecoratedBox(
      decoration: BoxDecoration(
        color: Color(skin.page),
        border: Border(bottom: BorderSide(color: line, width: 0.5)),
      ),
      child: SizedBox(
        height: 44,
        child: Row(
          children: [
            for (var i = 0; i < available.length; i++) ...[
              if (i > 0) VerticalDivider(width: 1, thickness: 0.5, color: line),
              _ActionCell(
                label: available[i].shortLabel ?? available[i].label,
                onTap: () => context.push('/patients/$id/${available[i].path}'),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _ActionCell extends ConsumerWidget {
  const _ActionCell({required this.label, required this.onTap});

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    return Expanded(
      child: InkWell(
        onTap: onTap,
        child: Center(
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 2),
            child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                label,
                maxLines: 1,
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  color: Color(skin.primary),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
