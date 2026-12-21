import 'package:flutter/material.dart';
import 'package:flutter_svg/flutter_svg.dart';

/// Health Icons 本地按需资源（仅入库用到的几枚，不整包）。
/// 来源：https://healthicons.org/ （CC0）
abstract final class HealthIcons {
  static const hospitalized = 'assets/icons/health/hospitalized.svg';
  static const pda = 'assets/icons/health/mobile.svg';
  static const patientBand = 'assets/icons/health/patient-band.svg';
  static const healthShield = 'assets/icons/health/health-shield.svg';
  static const clinicalDoc = 'assets/icons/health/clinical-f.svg';
  static const clinicalRecord = 'assets/icons/health/clinical-fe.svg';
  static const task = 'assets/icons/health/health-worker.svg';
  static const thermometer = 'assets/icons/health/thermometer-digital.svg';
  static const heartbeat = 'assets/icons/health/heartbeat.svg';
  static const alert = 'assets/icons/health/alert-triangle.svg';
  static const alertCircle = 'assets/icons/health/alert-circle.svg';
  static const nurse = 'assets/icons/health/nurse.svg';
  static const handover = 'assets/icons/health/group-discussion.svg';
  static const people = 'assets/icons/health/groups.svg';
  static const book = 'assets/icons/health/book.svg';
  static const settings = 'assets/icons/health/ui-settings.svg';
  static const note = 'assets/icons/health/i-note-action.svg';
  static const docAccepted = 'assets/icons/health/i-documents-accepted.svg';
}

class HealthIcon extends StatelessWidget {
  const HealthIcon(
    this.asset, {
    super.key,
    this.size = 20,
    this.color,
  });

  final String asset;
  final double size;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final c = color ?? IconTheme.of(context).color ?? DefaultTextStyle.of(context).style.color;
    return SvgPicture.asset(
      asset,
      width: size,
      height: size,
      colorFilter: c == null ? null : ColorFilter.mode(c, BlendMode.srcIn),
    );
  }
}
