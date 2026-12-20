import 'package:flutter_test/flutter_test.dart';
import 'package:dernier_metro/plan.dart';

void main() {
  test('Le dernier train local ne garantit pas la correspondance', () {
    const p = Plan(0, 0, 5, false);
    expect(hm(p.board), '00:18');
    expect(hm(p.safe), '00:07');
    expect(hm(p.connect), '00:29');
    expect(p.headline(p.leave + 1), 'Dernier trajet manqué');
    expect(p.first.last, greaterThan(p.board));
  });
  test('Toutes les combinaisons de la démo', () {
    for (var o = 0; o < 3; o++) {
      for (var h = 0; h < 2; h++) {
        for (final m in [0, 5, 10, 15]) {
          for (final d in [true, false]) {
            final p = Plan(o, h, m, d);
            expect(p.safe + m + p.walk, p.board);
            if (!p.direct) {
              expect(p.connect >= p.board + p.firstRide + p.transfer, true);
              expect(
                p.first.where(
                  (t) =>
                      t > p.board &&
                      t + p.firstRide + p.transfer <= p.second.last,
                ),
                isEmpty,
              );
            }
            expect(p.arrival > p.board, true);
            expect(p.night(1560), greaterThan(1560));
            if (d) expect(p.safe, lessThan(Plan(o, h, m, false).safe));
          }
        }
      }
    }
  });
}
