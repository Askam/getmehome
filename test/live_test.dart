import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:dernier_metro/main.dart';

Future<void> exercise(WidgetTester tester) async {
  tester.view.physicalSize = const Size(360, 780);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  const channel = MethodChannel('fr.retours/metro');
  bool armed = false, online = false;
  var home = '', origin = '';
  TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
      .setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'online') online = call.arguments['enabled'];
        if (call.method == 'alarm') armed = call.arguments['enabled'];
        if (call.method == 'save') home = call.arguments['home'];
        if (call.method == 'locate') origin = 'République';
        return {
          'enabled': armed,
          'configured': online,
          'stations': [
            {'id': 'home', 'name': 'Mairie de Montrouge', 'lines': '4'},
          ],
          'homeId': home,
          'fromId': origin,
          'home': home.isEmpty ? '' : 'Mairie de Montrouge',
          'station': origin,
          'valid': true,
          'day': '20261220',
          'until': '20270116',
          'now': '23:30',
          'source': '20/12/2026',
          'distance': origin.isEmpty ? -1 : 135,
          'walk': 5,
          'margin': 5,
          'minutes': 63,
          'safe': '00:33',
          'leave': '00:38',
          'legs': origin.isEmpty
              ? []
              : [
                  {
                    'from': origin,
                    'to': 'Mairie de Montrouge',
                    'line': 'M9',
                    'dir': 'Pont de Sèvres',
                    'dep': '00:43',
                    'arr': '01:11',
                  },
                ],
          'departures': [
            {'dir': 'M9 · Pont de Sèvres', 'next': '23:34', 'last': '00:43'},
          ],
        };
      });
  await tester.pumpWidget(const MaterialApp(home: LiveHome()));
  await tester.pumpAndSettle();
  await tester.tap(find.byTooltip('Informations'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Confidentialité').last);
  await tester.pumpAndSettle();
  expect(find.text('Sur ton téléphone'), findsOneWidget);
  await tester.tap(find.byIcon(Icons.close));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Choisir ma station maison'));
  await tester.pumpAndSettle();
  await tester.enterText(find.byType(TextField), 'montrouge');
  await tester.pumpAndSettle();
  await tester.tap(find.text('Mairie de Montrouge'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Trouver la station la plus proche'));
  await tester.pumpAndSettle();
  expect(find.text('Pars dans 1 h 03'), findsOneWidget);
  await tester.tap(find.text('Me prévenir à 00:33'));
  await tester.pumpAndSettle();
  expect(find.text('Rappel activé à 00:33'), findsOneWidget);
  await tester.scrollUntilVisible(
    find.text('Passages'),
    200,
    scrollable: find.byType(Scrollable).first,
  );
  await tester.drag(find.byType(ListView).first, const Offset(0, -180));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Passages'));
  await tester.pumpAndSettle();
  await tester.scrollUntilVisible(
    find.text('Dernier à 00:43'),
    120,
    scrollable: find.byType(Scrollable).first,
  );
  expect(find.text('Dernier à 00:43'), findsOneWidget);
  await tester.ensureVisible(find.text('Activer le direct'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Activer le direct'));
  await tester.pumpAndSettle();
  expect(online, isFalse);
  await tester.tap(find.text('Activer'));
  await tester.pumpAndSettle();
  expect(online, isTrue);
  expect(find.text('Désactiver le direct'), findsOneWidget);
  await tester.pumpWidget(const SizedBox());
}

Future<void> night(WidgetTester tester) async {
  tester.view.physicalSize = const Size(360, 780);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  const channel = MethodChannel('fr.retours/metro');
  Map<String, dynamic> leg(String line, String from, String to, String dep,
          String arr) =>
      {'from': from, 'to': to, 'line': line, 'dir': 'Test', 'dep': dep, 'arr': arr};
  TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
      .setMockMethodCallHandler(channel, (call) async => {
            'enabled': false,
            'configured': false,
            'stations': [],
            'homeId': 'home',
            'fromId': 'from',
            'home': 'Mairie de Montrouge',
            'station': 'Bastille',
            'valid': true,
            'day': '20261220',
            'until': '20270116',
            'now': '02:00',
            'source': '20/12/2026',
            'distance': -1,
            'walk': 5,
            'margin': 5,
            'minutes': -79,
            'missed': true,
            'safe': '00:36',
            'leave': '00:41',
            'legs': [leg('M1', 'Bastille', 'Châtelet', '00:46', '00:50')],
            'night': [
              leg('N11', 'Bastille', 'Hôtel de Ville', '02:11', '02:18'),
              leg('N14', 'Rambuteau', 'Gabriel Péri', '02:33', '03:02'),
            ],
            'nightLeave': '02:06',
            'nightArrive': '03:02',
            'departures': [],
          });
  await tester.pumpWidget(const MaterialApp(home: LiveHome()));
  await tester.pumpAndSettle();
  expect(find.text('Bus de nuit à 02:11'), findsOneWidget);
  await tester.scrollUntilVisible(
    find.text('Après le dernier train'),
    200,
    scrollable: find.byType(Scrollable).first,
  );
  expect(find.text('Après le dernier train'), findsOneWidget);
  await tester.scrollUntilVisible(
    find.text('Fin du trajet à pied jusqu’à Mairie de Montrouge.'),
    120,
    scrollable: find.byType(Scrollable).first,
  );
  await tester.pumpWidget(const SizedBox());
}

void main() {
  testWidgets('Station maison et localisation via le canal Android', exercise);
  testWidgets('Bus de nuit après le dernier train', night);
}
