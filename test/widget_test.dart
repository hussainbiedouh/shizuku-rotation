import 'package:flutter_test/flutter_test.dart';

import 'package:shizuku_rotation/main.dart';

void main() {
  testWidgets('app renders title', (WidgetTester tester) async {
    await tester.pumpWidget(const ShizukuRotationApp());
    await tester.pump();
    expect(find.text('Shizuku Rotation'), findsWidgets);
  });
}
