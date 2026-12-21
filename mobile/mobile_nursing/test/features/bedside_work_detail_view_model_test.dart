import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/features/bedside/bedside_work_detail_view_model.dart';

Map<String, dynamic> _step(String action, int sortNo, {bool enabled = true}) =>
    {'action': action, 'sortNo': sortNo, 'enabled': enabled};

Map<String, dynamic> _event(String action) => {'action': action};

void main() {
  test('停用步骤仅在已有执行事件时保留', () {
    final steps = [
      _step('END', 30, enabled: false),
      _step('START', 10),
      _step('TOUR', 20, enabled: false),
    ];

    final visible = visibleBedsideDetailSteps(
      steps: steps,
      events: [_event(' tour ')],
    );

    expect(visible.map((step) => step['action']), ['START', 'TOUR']);
  });

  test('独立入口沿用同一历史显示规则', () {
    final entries = [
      _step('ASSESS', 10, enabled: false),
      _step('NOTE', 20, enabled: false),
      _step('VITAL', 30),
    ];

    final visible = visibleBedsideDetailSteps(
      steps: entries,
      events: [_event('ASSESS')],
    );

    expect(visible.map((entry) => entry['action']), ['ASSESS', 'VITAL']);
  });
}
