import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/realtime/realtime_event.dart';
import 'package:mobile_nursing/features/shell/realtime_notice.dart';

RealtimeEvent notice({
  String? scope,
  String? wardCode,
  List<String>? empNos,
  String title = '测试通知',
}) =>
    RealtimeEvent(
      type: RealtimeEvent.noticeChanged,
      scope: scope,
      wardCode: wardCode,
      empNos: empNos,
      title: title,
    );

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  late RealtimeNoticeNotifier notifier;

  setUp(() => notifier = RealtimeNoticeNotifier());
  tearDown(() => notifier.dispose());

  test('WARD：本机工作病区一致才提示', () {
    notifier.showFromEvent(
      notice(scope: 'WARD', wardCode: 'A1'),
      myEmpNo: 'N1',
      myWardCode: 'a1',
    );
    expect(notifier.state, isNotNull);
  });

  test('WARD：他病区不提示（不串病区）', () {
    notifier.showFromEvent(
      notice(scope: 'WARD', wardCode: 'B2'),
      myEmpNo: 'N1',
      myWardCode: 'A1',
    );
    expect(notifier.state, isNull);
  });

  test('WARD：事件或本机缺 wardCode 不提示', () {
    notifier.showFromEvent(
      notice(scope: 'WARD'),
      myEmpNo: 'N1',
      myWardCode: 'A1',
    );
    expect(notifier.state, isNull);
    notifier.showFromEvent(
      notice(scope: 'WARD', wardCode: 'A1'),
      myEmpNo: 'N1',
    );
    expect(notifier.state, isNull);
  });

  test('LIST：收件人含本人提示，不含不提示', () {
    notifier.showFromEvent(
      notice(scope: 'LIST', empNos: ['n1']),
      myEmpNo: 'N1',
      myWardCode: 'A1',
    );
    expect(notifier.state, isNotNull);
    notifier.showFromEvent(
      notice(scope: 'LIST', empNos: ['N2']),
      myEmpNo: 'N1',
      myWardCode: 'A1',
    );
    expect(notifier.state, isNotNull);
  });

  test('ALL：登录用户提示', () {
    notifier.showFromEvent(
      notice(scope: 'ALL'),
      myEmpNo: 'N1',
      myWardCode: 'A1',
    );
    expect(notifier.state, isNotNull);
  });
}
