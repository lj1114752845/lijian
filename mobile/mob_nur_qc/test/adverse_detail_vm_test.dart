import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/features/adverse/adverse_detail_view_model.dart';

AdverseEvent _ev({AdverseRca? rca}) => AdverseEvent(
      id: 1,
      eventNo: 'AE1',
      eventType: 'FALL',
      eventTypeLabel: '跌倒',
      severity: 'A',
      severityLabel: 'A',
      occurrenceKind: 'IN',
      occurrenceKindLabel: '院内',
      title: 't',
      description: 'd',
      status: 'ANALYZING',
      statusLabel: '分析中',
      occurredAt: '2026-01-01T00:00:00',
      reporterEmpNo: 'E1',
      reporterName: '张三',
      rca: rca,
    );

AdverseRca _rca({
  String? review,
  String? direct,
  String? root,
  Map<String, dynamic>? fishbone,
}) =>
    AdverseRca(
      id: 1,
      eventId: 1,
      reviewSummary: review,
      directCause: direct,
      rootCause: root,
      fishbone: fishbone,
      finalized: false,
    );

void main() {
  late ProviderContainer container;
  late AdverseDetailVm vm;

  setUp(() {
    container = ProviderContainer();
    vm = container.read(adverseDetailVmProvider(1).notifier);
  });

  tearDown(() => container.dispose());

  group('hydrateRca', () {
    test('已 hydrate 时非 force 保留本地输入（防旧详情灌空）', () {
      vm.hydrateRca(_ev(), null);
      vm.review.text = '本地复核';
      vm.direct.text = '本地直接';
      vm.root.text = '本地根本';
      // 模拟保存后 rebuild 仍带着「尚无 rca」的旧 AsyncData
      vm.hydrateRca(_ev(), null);
      expect(vm.review.text, '本地复核');
      expect(vm.direct.text, '本地直接');
      expect(vm.root.text, '本地根本');
    });

    test('force 用服务端覆盖；先清 rcaHydrated 再灌空是错误路径', () {
      vm.hydrateRca(_ev(), null);
      vm.review.text = '本地';
      vm.direct.text = '本地直接';
      // 错误旧路径：await 前 rcaHydrated=false + 旧空事件
      vm.rcaHydrated = false;
      vm.hydrateRca(_ev(), null);
      expect(vm.review.text, isEmpty);
      expect(vm.direct.text, isEmpty);

      // 正确：仅用新事件 force 重灌
      vm.hydrateRca(
        _ev(rca: _rca(review: '服务端复核', direct: '服务端直接', root: '服务端根本')),
        null,
        force: true,
      );
      expect(vm.review.text, '服务端复核');
      expect(vm.direct.text, '服务端直接');
      expect(vm.root.text, '服务端根本');
    });

    test('cfg 为空时仍按 rca.fishbone keys 灌入；force 不留空 map', () {
      vm.hydrateRca(
        _ev(
          rca: _rca(
            review: 'r',
            fishbone: {
              'MAN': ['疲劳'],
              'ENV': ['地面湿滑'],
            },
          ),
        ),
        null,
        force: true,
      );
      expect(vm.fishbone['MAN'], ['疲劳']);
      expect(vm.fishbone['ENV'], ['地面湿滑']);
      expect(vm.fishbone.isNotEmpty, isTrue);
    });
  });

  group('buildAddActionBody', () {
    test('正常：无子措施也带空数组与 dueDate 字段（对齐 PC / Jackson3）', () {
      final body = vm.buildAddActionBody(
        content: '加强巡视',
        ownerEmpNo: 'N01',
        ownerName: '护士',
        dueDate: null,
        pendingSubs: const [],
      );
      expect(body['content'], '加强巡视');
      expect(body['ownerEmpNo'], 'N01');
      expect(body['ownerName'], '护士');
      expect(body.containsKey('dueDate'), isTrue);
      expect(body['dueDate'], isNull);
      expect(body['evidenceReqs'], isEmpty);
      expect(body.containsKey('sheetItems'), isFalse);
    });

    test('正常：证据子措施字段形状', () {
      final body = vm.buildAddActionBody(
        content: '交证',
        ownerEmpNo: 'N01',
        ownerName: '护士',
        dueDate: '2026-10-31',
        pendingSubs: [
          {
            'kind': 'evidence',
            'name': ' 现场 ',
            'parts': ['note', 'photo'],
          },
        ],
      );
      expect(body['dueDate'], '2026-10-31');
      expect(body['evidenceReqs'], [
        {
          'name': '现场',
          'requireNote': true,
          'requirePhoto': true,
          'requireVideo': false,
          'requireFile': false,
        },
      ]);
      expect(body.containsKey('sheetItems'), isFalse);
    });
  });

  group('rcaBody', () {
    test('正常：整理文本与鱼骨并带 finalize', () {
      vm.review.text = '  回顾  ';
      vm.direct.text = '直接';
      vm.root.text = '根本';
      vm.responsibility = 'WARD';
      vm.fishbone['MAN'] = ['  a  ', '', 'b'];
      final body = vm.rcaBody(finalize: true);
      expect(body['reviewSummary'], '回顾');
      expect(body['directCause'], '直接');
      expect(body['rootCause'], '根本');
      expect(body['responsibility'], 'WARD');
      expect(body['finalize'], isTrue);
      expect(body['fishbone'], {
        'MAN': ['a', 'b'],
      });
    });
    test('异常：空鱼骨分类不写入', () {
      vm.fishbone['MAN'] = ['  ', ''];
      final body = vm.rcaBody(finalize: false);
      expect(body['finalize'], isFalse);
      expect((body['fishbone'] as Map).containsKey('MAN'), isFalse);
    });
  });

  group('validateFinalizeRca', () {
    test('正常：直接与根本原因均已填', () {
      vm.direct.text = '直接原因';
      vm.root.text = '根本原因';
      expect(vm.validateFinalizeRca(), isNull);
    });
    test('异常：缺任一原因', () {
      vm.direct.text = '';
      vm.root.text = '根本';
      expect(vm.validateFinalizeRca(), isNotNull);
      vm.direct.text = '直接';
      vm.root.text = '  ';
      expect(vm.validateFinalizeRca(), isNotNull);
    });
  });
}
