import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mob_nur_qc/app.dart';
import 'package:mob_nur_qc/core/storage/prefs.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    FlutterSecureStorage.setMockInitialValues({});
    await AppPrefs.init();
  });

  testWidgets('app boots to login', (tester) async {
    await tester.pumpWidget(const ProviderScope(child: QcApp()));
    await tester.pumpAndSettle(const Duration(seconds: 2));
    expect(find.textContaining('移动质控'), findsWidgets);
  });
}
