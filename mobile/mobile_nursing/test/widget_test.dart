import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:mobile_nursing/app.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    FlutterSecureStorage.setMockInitialValues({});
    await AppPrefs.init();
  });

  testWidgets('app boots to login', (tester) async {
    await tester.pumpWidget(const ProviderScope(child: NursingApp()));
    // 等待会话恢复完成并 redirect 到登录页
    await tester.pumpAndSettle(const Duration(seconds: 2));
    expect(find.textContaining('移动护理'), findsWidgets);
  });
}
