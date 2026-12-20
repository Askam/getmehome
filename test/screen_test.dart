import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:dernier_metro/main.dart';

void main() {
  testWidgets('Simulation sur petit écran', (tester) async {
    tester.view.physicalSize = const Size(320, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(const MaterialApp(home: Home()));
    expect(find.text('Pars dans 37 min'), findsOneWidget);
    await tester.tap(find.byTooltip('Actualiser (+5 min en démo)'));
    await tester.pumpAndSettle();
    expect(find.text('Pars dans 32 min'), findsOneWidget);
    await tester.tap(find.text('À proximité'));
    await tester.pumpAndSettle();
    expect(find.text('Passages à quai'), findsOneWidget);
    await tester.tap(find.text('Retour'));
    await tester.pumpAndSettle();
    for (int i = 0; i < 8; i++) {
      await tester.tap(find.byTooltip('Actualiser (+5 min en démo)'));
      await tester.pumpAndSettle();
    }
    expect(find.text('Alternative de nuit'), findsOneWidget);
  });
}
