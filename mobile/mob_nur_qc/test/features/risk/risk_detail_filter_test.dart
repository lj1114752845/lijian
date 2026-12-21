import 'package:flutter_test/flutter_test.dart';
import 'package:mob_nur_qc/core/api/models/risk_models.dart';
import 'package:mob_nur_qc/features/risk/risk_detail_view_model.dart';

QcRiskMeasure _ledger(int status) => QcRiskMeasure.fromJson({
  'id': status,
  'caseId': 1,
  'content': '措施',
  'status': status,
});

QcRiskClinicalMeasure _clinical(int status, {required bool executed}) =>
    QcRiskClinicalMeasure.fromJson({
      'itemId': 'I$status$executed',
      'status': status,
      'executed': executed,
    });

void main() {
  test('高危加码措施默认显示未执行和已执行，已取消需显式筛选', () {
    expect(
      riskLedgerMatchesFilter(_ledger(-1), RiskMeasureFilter.pendingDone),
      isTrue,
    );
    expect(
      riskLedgerMatchesFilter(_ledger(1), RiskMeasureFilter.pendingDone),
      isTrue,
    );
    expect(
      riskLedgerMatchesFilter(_ledger(2), RiskMeasureFilter.pendingDone),
      isFalse,
    );
    expect(
      riskLedgerMatchesFilter(_ledger(2), RiskMeasureFilter.cancelled),
      isTrue,
    );
    expect(riskLedgerMatchesFilter(_ledger(2), RiskMeasureFilter.all), isTrue);
  });

  test('临床措施默认只显示生效项，停止项需切已执行或已取消', () {
    expect(
      riskClinicalMatchesFilter(
        _clinical(1, executed: false),
        RiskMeasureFilter.pendingDone,
      ),
      isTrue,
    );
    expect(
      riskClinicalMatchesFilter(
        _clinical(2, executed: true),
        RiskMeasureFilter.pendingDone,
      ),
      isFalse,
    );
    expect(
      riskClinicalMatchesFilter(
        _clinical(2, executed: true),
        RiskMeasureFilter.done,
      ),
      isTrue,
    );
    expect(
      riskClinicalMatchesFilter(
        _clinical(2, executed: false),
        RiskMeasureFilter.cancelled,
      ),
      isTrue,
    );
  });

  test('筛选文案与选项一致', () {
    expect(riskMeasureFilterLabel(RiskMeasureFilter.pendingDone), '未执行 + 已执行');
    expect(riskMeasureFilterLabel(RiskMeasureFilter.all), '全部（含已取消）');
  });
}
