import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

Future<void> _openSheet(WidgetTester tester, void Function(String?) onPicked) {
  return tester.pumpWidget(
    MaterialApp(
      home: Scaffold(
        body: Builder(
          builder: (context) => TextButton(
            onPressed: () async {
              onPicked(
                await pickFromScrollableSheet<String>(
                  context: context,
                  title: '选择复核人',
                  subtitle: '选定后扫其工牌',
                  options: [for (var i = 1; i <= 30; i++) ('E$i', '人员$i（E$i）')],
                ),
              );
            },
            child: const Text('open'),
          ),
        ),
      ),
    ),
  );
}

void main() {
  testWidgets('候选过多时弹层不超屏高且可滚动选择', (tester) async {
    await tester.binding.setSurfaceSize(const Size(400, 600));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    String? picked;
    await _openSheet(tester, (v) => picked = v);
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();

    expect(find.text('选择复核人'), findsOneWidget);
    final listHeight = tester.getSize(find.byType(ListView)).height;
    expect(listHeight, lessThanOrEqualTo(600 * 0.7));

    await tester.drag(find.byType(ListView), const Offset(0, -2000));
    await tester.pumpAndSettle();
    await tester.tap(find.text('人员30（E30）'));
    await tester.pumpAndSettle();

    expect(picked, 'E30');
  });

  testWidgets('点取消返回 null', (tester) async {
    await tester.binding.setSurfaceSize(const Size(400, 600));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    String? picked = 'unset';
    await _openSheet(tester, (v) => picked = v);
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('取消'));
    await tester.pumpAndSettle();

    expect(picked, isNull);
  });
}
