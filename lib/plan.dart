// Horaires fictifs, minutes depuis 00:00 du jour de départ (24:18 = 1458).
const origins = ['République', 'Bastille', 'Châtelet'];
const homes = ['Mairie de Montrouge', 'Porte de Clignancourt'];
const walks = [6, 4, 5];
const changes = ['Strasbourg – Saint-Denis', 'Châtelet', ''];
const lines = ['9', '1', '4'];
const directions = ['Pont de Sèvres', 'La Défense'];
String hm(int t) =>
    '${(t ~/ 60 % 24).toString().padLeft(2, "0")}:${(t % 60).toString().padLeft(2, "0")}';

class Plan {
  final int origin, home, margin;
  final bool disruption;
  const Plan(this.origin, this.home, this.margin, this.disruption);
  int get walk => walks[origin];
  bool get direct => origin == 2;
  int get transfer => direct
      ? 0
      : origin == 0
      ? 4
      : 6;
  int get firstRide => origin == 0 ? 4 : 6;
  int get ride =>
      (home == 0 ? 22 : 15) + (origin == 0 ? (home == 0 ? 5 : -5) : 0);
  String get direction => home == 0 ? 'Bagneux – Lucie Aubrac' : homes[1];
  List<int> get second {
    final last =
        (home == 0 ? 1474 : 1468) +
        (origin == 0 ? (home == 0 ? -5 : 5) : 0) -
        (disruption ? 16 : 0);
    return [for (int i = 14; i >= 0; i--) last - i * 8];
  }

  List<int> get first => direct
      ? second
      : [for (int i = 16; i >= 0; i--) (origin == 0 ? 1479 : 1478) - i * 7];
  // La dernière rame de la première ligne peut arriver trop tard.
  int get board => direct
      ? first.last
      : first.lastWhere((t) => t + firstRide + transfer <= second.last);
  int get connect => direct
      ? board
      : second.firstWhere((t) => t >= board + firstRide + transfer);
  int get leave => board - walk;
  int get safe => leave - margin;
  int get arrival => connect + ride + 3;
  String headline(int now) => now > leave
      ? 'Dernier trajet manqué'
      : now >= safe
      ? 'Pars maintenant'
      : 'Pars dans ${safe - now} min';
  String get path => direct ? 'M4' : 'M${lines[origin]} → M4';
  String get firstDirection => direct ? direction : directions[origin];
  String next(int now) =>
      first.where((t) => t >= now).take(2).map(hm).join('  ·  ');
  int night(int now) => [
    for (int t = 1500; t <= 1710; t += 30) t,
  ].firstWhere((t) => t >= now + walk + margin, orElse: () => -1);
}
