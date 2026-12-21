import 'package:flutter/material.dart';
import 'package:mobile_nursing/core/icons/health_icons.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';

class ClinicalModule {
  const ClinicalModule({
    required this.path,
    required this.label,
    required this.healthAsset,
    required this.color,
    required this.permission,
    this.shortLabel,
  });

  final String path;
  final String label;
  final String? shortLabel;
  final String healthAsset;
  final Color color;
  final String permission;
}

/// 移动端病人详情临床入口（不含医嘱/过敏/检验；查阅归 PC；不含输血——仅底栏）。
const clinicalModules = <ClinicalModule>[
  ClinicalModule(
    path: 'assess',
    label: '评估',
    healthAsset: HealthIcons.clinicalDoc,
    color: Color(0xFF3ECF8E),
    permission: Perm.clinicalAssess,
  ),
  ClinicalModule(
    path: 'records',
    label: '记录',
    healthAsset: HealthIcons.clinicalRecord,
    color: Color(0xFF5B8DEF),
    permission: Perm.clinicalRecords,
  ),
  ClinicalModule(
    path: 'tasks',
    label: '任务',
    healthAsset: HealthIcons.task,
    color: Color(0xFFF0B429),
    permission: Perm.clinicalTasks,
  ),
  ClinicalModule(
    path: 'bedside',
    label: '床旁执行',
    shortLabel: '床旁',
    healthAsset: HealthIcons.pda,
    color: Color(0xFF20C997),
    permission: Perm.clinicalBedside,
  ),
  ClinicalModule(
    path: 'vitals',
    label: '体温单',
    healthAsset: HealthIcons.thermometer,
    color: Color(0xFF5BC0DE),
    permission: Perm.clinicalVitals,
  ),
];
