import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_detail_view_model.dart';

Map<String, dynamic> _step(
  String action,
  int sortNo, {
  bool enabled = true,
  bool entry = false,
}) => {
  'action': action,
  'sortNo': sortNo,
  'enabled': enabled,
  'isEntry': entry,
};

Map<String, dynamic> _event(String bagId, String action) => {
  'bagId': bagId,
  'category': 'BLOOD',
  'action': action,
};

void main() {
  test('输血停用历史步骤只按当前血袋事件保留', () {
    final steps = [
      _step('END', 40, enabled: false),
      _step('START', 20),
      _step('OBSERVE', 30, enabled: false),
      _step('RECEIVE', 10, enabled: false),
    ];

    final visible = visibleTransfusionDetailSteps(
      steps: steps,
      caseEvents: [_event('B1', 'OBSERVE'), _event('B2', 'END')],
      bagId: 'B1',
    );

    expect(visible.map((step) => step['action']), ['START', 'OBSERVE']);
  });

  test('输血停用独立入口不串到其他血袋', () {
    final entries = [
      _step('REACTION', 10, enabled: false, entry: true),
      _step('VITAL', 20, enabled: false, entry: true),
    ];

    final visible = visibleTransfusionDetailSteps(
      steps: entries,
      caseEvents: [_event('B1', 'REACTION'), _event('B2', 'VITAL')],
      bagId: 'B1',
    );

    expect(visible.map((entry) => entry['action']), ['REACTION']);
  });

  test('当前步骤停用时跳到后续首个启用主链节点', () {
    final steps = [
      _step('RECEIVE', 10),
      _step('START', 20, enabled: false),
      _step('REACTION', 30, entry: true),
      _step('OBSERVE', 40),
      _step('END', 50),
    ];

    expect(
      resolveTransfusionNextAction(
        bag: {'status': WorkStatus.pending, 'currentAction': 'start'},
        allSteps: steps,
      ),
      'OBSERVE',
    );
  });

  test('启用主链步骤保留当前待办，后续均停用时返回空', () {
    final steps = [
      _step('RECEIVE', 10),
      _step('START', 20),
      _step('END', 30, enabled: false),
    ];

    expect(
      resolveTransfusionNextAction(
        bag: {'status': WorkStatus.pending, 'currentAction': 'START'},
        allSteps: steps,
      ),
      'START',
    );
    expect(
      resolveTransfusionNextAction(
        bag: {'status': WorkStatus.pending, 'currentAction': 'END'},
        allSteps: steps,
      ),
      '',
    );
  });

  test('终态不标待执行节点', () {
    expect(
      resolveTransfusionNextAction(
        bag: {'status': WorkStatus.done, 'currentAction': 'END'},
        allSteps: [_step('END', 10)],
      ),
      '',
    );
  });
}
