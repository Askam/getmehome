import 'dart:async';
import 'dart:convert';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter/foundation.dart';
import 'plan.dart';
part 'live.dart';
part 'legal.dart';

const ink = Color(0xff111a35),
    lime = Color(0xffdbff79),
    paper = Color(0xfff3f4f8),
    muted = Color(0xff60697f);
void main() => runApp(const Metro());

class Metro extends StatelessWidget {
  const Metro({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'Dernier Métro',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      useMaterial3: true,
      colorScheme: ColorScheme.fromSeed(seedColor: ink),
      scaffoldBackgroundColor: paper,
      fontFamily: 'Roboto',
    ),
    home: !kIsWeb && defaultTargetPlatform == TargetPlatform.android
        ? const LiveHome()
        : const Home(),
  );
}

class Home extends StatefulWidget {
  const Home({super.key});
  @override
  State<Home> createState() => _HomeState();
}

class _HomeState extends State<Home> {
  int origin = 0, home = 0, margin = 5, now = 1410, stamp = 1410;
  bool disrupted = false, near = false, alarm = false, playing = false;
  Timer? timer;
  Plan get p => Plan(origin, home, margin, disrupted);
  static const channel = MethodChannel('fr.retours/demo');
  @override
  void initState() {
    super.initState();
    sync();
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  Future<void> sync() async {
    if (kIsWeb) return;
    final frames = [
      for (int t = now; t <= 1560; t += 5)
        {
          'time': hm(t),
          'title': p.headline(t),
          'route': t > p.leave
              ? 'Bus de nuit · ${hm(p.night(t))}'
              : '${p.path}  ·  Départ conseillé ${hm(p.safe)}',
          'station': origins[origin],
          'home': homes[home],
          'next': p.next(t).isEmpty ? 'Service terminé' : p.next(t),
          'last': 'M${lines[origin]}  ·  Dernier passage ${hm(p.first.last)}',
        },
    ];
    try {
      await channel.invokeMethod('save', jsonEncode(frames));
    } on MissingPluginException {
      debugPrint('Widget natif indisponible');
    } on PlatformException catch (e) {
      debugPrint(e.message);
    }
  }

  void change(VoidCallback action) {
    final before = p.safe - now;
    setState(() {
      action();
      stamp = now;
      if (now >= 1560) {
        timer?.cancel();
        playing = false;
      }
    });
    if (alarm) {
      for (final n in [30, 15, 5, 0]) {
        if (before > n && p.safe - now <= n) {
          ScaffoldMessenger.of(context)
            ..clearSnackBars()
            ..showSnackBar(
              SnackBar(
                content: Text(
                  now > p.leave
                      ? 'Dernier trajet manqué'
                      : n == 0
                      ? 'Il est temps de partir !'
                      : 'Départ conseillé dans ${p.safe - now} min',
                ),
              ),
            );
          break;
        }
      }
    }
    sync();
  }

  void advance([int minutes = 5]) =>
      change(() => now = math.min(now + minutes, 1560));
  void play() {
    if (playing) {
      timer?.cancel();
      setState(() => playing = false);
      return;
    }
    if (now == 1560) change(() => now = 1410);
    setState(() => playing = true);
    timer = Timer.periodic(const Duration(seconds: 2), (_) => advance(1));
  }

  Widget caption(String s) => Text(
    s,
    style: const TextStyle(
      fontSize: 13,
      color: muted,
      fontWeight: FontWeight.w500,
    ),
  );
  Widget tag(String s, Color c) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
    decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(9)),
    child: Text(
      s,
      style: const TextStyle(
        fontSize: 13,
        fontWeight: FontWeight.w900,
        color: ink,
      ),
    ),
  );
  Widget panel(List<Widget> children) => Container(
    padding: const EdgeInsets.all(18),
    decoration: BoxDecoration(
      color: Colors.white,
      borderRadius: BorderRadius.circular(22),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: children,
    ),
  );
  Widget step(String time, String title, String subtitle, Widget icon) =>
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 9),
        child: Row(
          children: [
            SizedBox(
              width: 54,
              child: Text(
                time,
                style: const TextStyle(
                  fontWeight: FontWeight.w700,
                  fontSize: 15,
                  color: ink,
                ),
              ),
            ),
            SizedBox(width: 46, child: Center(child: icon)),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(
                      fontWeight: FontWeight.w700,
                      fontSize: 15,
                      color: ink,
                    ),
                  ),
                  caption(subtitle),
                ],
              ),
            ),
          ],
        ),
      );
  Widget setting(
    String name,
    List<String> items,
    int idx,
    ValueChanged<int> update,
  ) => Row(
    children: [
      caption(name),
      const SizedBox(width: 12),
      Expanded(
        child: DropdownButtonHideUnderline(
          child: DropdownButton<int>(
            isExpanded: true,
            alignment: Alignment.centerRight,
            value: idx,
            items: [
              for (int i = 0; i < items.length; i++)
                DropdownMenuItem(
                  value: i,
                  alignment: Alignment.centerRight,
                  child: Text(
                    items[i],
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: ink,
                      fontWeight: FontWeight.w600,
                      fontSize: 14,
                    ),
                  ),
                ),
            ],
            onChanged: (v) => change(() => update(v!)),
          ),
        ),
      ),
    ],
  );
  @override
  Widget build(BuildContext context) {
    final missed = now > p.leave, urgent = now >= p.safe - 10;
    final tone = near
        ? const Color(0xffb5caff)
        : urgent
        ? const Color(0xffffb398)
        : lime;
    final night = p.night(now);
    final sub = near
        ? 'M${lines[origin]}  ·  Direction ${p.firstDirection}'
        : missed
        ? 'Prochain bus de nuit à ${hm(night)}'
        : 'Départ conseillé à ${hm(p.safe)}   ·   Arrivée ${hm(p.arrival)}';
    final headline = near
        ? (p.next(now).isEmpty ? 'Service terminé' : p.next(now))
        : p.headline(now);
    return Scaffold(
      body: SafeArea(
        child: Align(
          alignment: Alignment.topCenter,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 510),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 36),
              children: [
                Row(
                  children: [
                    const Icon(
                      Icons.directions_subway_rounded,
                      size: 29,
                      color: ink,
                    ),
                    const SizedBox(width: 7),
                    const Expanded(
                      child: Text(
                        'Dernier Métro',
                        style: TextStyle(
                          fontSize: 21,
                          fontWeight: FontWeight.w900,
                          letterSpacing: -.8,
                          color: ink,
                        ),
                      ),
                    ),
                    tag('DÉMO  ${hm(now)}', const Color(0xffe0e5f4)),
                  ],
                ),
                const SizedBox(height: 18),
                Container(
                  clipBehavior: Clip.antiAlias,
                  decoration: BoxDecoration(
                    color: ink,
                    borderRadius: BorderRadius.circular(26),
                  ),
                  child: Stack(
                    children: [
                      const Positioned.fill(child: CustomPaint(painter: Sky())),
                      Padding(
                        padding: const EdgeInsets.fromLTRB(20, 14, 14, 12),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              children: [
                                Icon(
                                  near
                                      ? Icons.location_on_outlined
                                      : Icons.home_outlined,
                                  color: tone,
                                  size: 20,
                                ),
                                const SizedBox(width: 7),
                                Expanded(
                                  child: Text(
                                    near ? origins[origin] : homes[home],
                                    style: const TextStyle(
                                      color: Colors.white,
                                      fontWeight: FontWeight.w600,
                                      fontSize: 16,
                                    ),
                                  ),
                                ),
                                IconButton.filledTonal(
                                  style: IconButton.styleFrom(
                                    backgroundColor: Colors.white12,
                                    foregroundColor: Colors.white,
                                  ),
                                  tooltip: 'Actualiser (+5 min en démo)',
                                  onPressed: () => advance(),
                                  icon: const Icon(Icons.refresh_rounded),
                                ),
                              ],
                            ),
                            const SizedBox(height: 14),
                            SizedBox(
                              width: double.infinity,
                              height: 48,
                              child: FittedBox(
                                alignment: Alignment.centerLeft,
                                fit: BoxFit.scaleDown,
                                child: Text(
                                  headline,
                                  style: TextStyle(
                                    color: tone,
                                    fontWeight: FontWeight.w800,
                                    fontSize: 40,
                                    letterSpacing: -1.6,
                                  ),
                                ),
                              ),
                            ),
                            Text(
                              sub,
                              style: const TextStyle(
                                fontSize: 14,
                                color: Colors.white,
                              ),
                            ),
                            const SizedBox(height: 72),
                            Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    near
                                        ? 'Dernier passage à ${hm(p.first.last)}'
                                        : '${origins[origin]}  ·  ${missed ? 'Bus' : p.path}',
                                    style: const TextStyle(
                                      color: Colors.white,
                                      fontWeight: FontWeight.w600,
                                    ),
                                  ),
                                ),
                                Text(
                                  'Maj ${hm(stamp)}',
                                  style: const TextStyle(
                                    color: Color(0xffc7cfdf),
                                    fontSize: 12,
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 7),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 10),
                Row(
                  children: [
                    for (final option in [false, true])
                      Expanded(
                        child: TextButton.icon(
                          style: TextButton.styleFrom(
                            backgroundColor: near == option
                                ? ink
                                : Colors.white,
                            foregroundColor: near == option
                                ? Colors.white
                                : ink,
                          ),
                          onPressed: () => setState(() => near = option),
                          icon: Icon(
                            option
                                ? Icons.subway_outlined
                                : Icons.home_outlined,
                            size: 19,
                          ),
                          label: Text(option ? 'À proximité' : 'Retour'),
                        ),
                      ),
                    const SizedBox(width: 4),
                    IconButton.filledTonal(
                      tooltip: 'Alertes de démo',
                      onPressed: () => setState(() => alarm = !alarm),
                      icon: Icon(
                        alarm
                            ? Icons.notifications_active
                            : Icons.notifications_none,
                      ),
                    ),
                  ],
                ),
                if (alarm)
                  caption(
                    'Alertes dans la démo à 30, 15 et 5 min, puis au départ.',
                  ),
                const SizedBox(height: 10),
                panel([
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          near
                              ? 'Passages à quai'
                              : missed
                              ? 'Alternative de nuit'
                              : 'Dernier trajet possible',
                          style: const TextStyle(
                            fontWeight: FontWeight.w800,
                            color: ink,
                            fontSize: 17,
                          ),
                        ),
                      ),
                      if (!near && !missed)
                        tag('+$margin min', const Color(0xffedf5d9)),
                    ],
                  ),
                  if (disrupted)
                    const Text(
                      'Ligne 4 · fin de service avancée de 16 min',
                      style: TextStyle(color: Color(0xff9f400a)),
                    ),
                  const SizedBox(height: 6),
                  if (near) ...[
                    caption('${origins[origin]} vers ${p.firstDirection}'),
                    for (final t in p.first.where((e) => e >= now).take(3))
                      step(
                        hm(t),
                        t == now ? 'À quai' : 'Dans ${t - now} min',
                        t > p.board
                            ? 'Trop tard pour ce retour'
                            : 'Trajet possible depuis le quai',
                        tag(lines[origin], lime),
                      ),
                    if (now > p.first.last)
                      const Text('Plus de métro dans ce sens ce soir.'),
                  ] else if (missed) ...[
                    step(
                      hm(night - p.walk - margin),
                      'Départ conseillé',
                      '${p.walk} min à pied + marge',
                      const Icon(Icons.directions_walk),
                    ),
                    step(
                      hm(night),
                      'Bus de nuit fictif',
                      'Vers ${homes[home]}',
                      const Icon(Icons.nightlight_outlined),
                    ),
                    step(
                      hm(night + 45),
                      'Arrivée estimée',
                      'Trajet simulé de 45 min',
                      const Icon(Icons.home_outlined),
                    ),
                  ] else ...[
                    step(
                      hm(math.max(now, p.safe)),
                      'Départ à pied',
                      '${p.walk} min de marche · ${math.min(margin, p.leave - now)} min de marge',
                      const Icon(Icons.directions_walk, color: muted),
                    ),
                    step(
                      hm(p.board),
                      origins[origin],
                      'Vers ${p.firstDirection}',
                      tag(
                        lines[origin],
                        p.direct ? const Color(0xffe6bcff) : lime,
                      ),
                    ),
                    if (!p.direct) ...[
                      step(
                        hm(p.board + p.firstRide),
                        'Correspondance',
                        '${p.transfer} min à pied · ${p.connect - p.board - p.firstRide - p.transfer} min d’attente',
                        const Icon(Icons.swap_horiz, color: muted),
                      ),
                      step(
                        hm(p.connect),
                        changes[origin],
                        'Vers ${p.direction}',
                        tag('4', const Color(0xffe6bcff)),
                      ),
                    ],
                    step(
                      hm(p.arrival),
                      homes[home],
                      'Domicile · 3 min à pied incluses',
                      const Icon(Icons.home_outlined, color: muted),
                    ),
                    if (p.first.last > p.board) ...[
                      const Divider(),
                      caption(
                        'Le dernier passage à ${hm(p.first.last)} ne permet plus de prendre la ligne 4.',
                      ),
                    ],
                  ],
                ]),
                const SizedBox(height: 12),
                panel([
                  Row(
                    children: [
                      const Expanded(
                        child: Text(
                          'Simuler la soirée',
                          style: TextStyle(
                            fontWeight: FontWeight.w800,
                            fontSize: 17,
                          ),
                        ),
                      ),
                      IconButton(
                        tooltip: 'Recommencer',
                        onPressed: () {
                          timer?.cancel();
                          change(() {
                            playing = false;
                            now = 1410;
                            disrupted = false;
                          });
                        },
                        icon: const Icon(Icons.replay),
                      ),
                      IconButton.filled(
                        tooltip: 'Lecture ou pause',
                        onPressed: play,
                        icon: Icon(playing ? Icons.pause : Icons.play_arrow),
                      ),
                    ],
                  ),
                  caption(
                    'Actualiser avance de 5 min. Lecture : 1 min toutes les 2 s.',
                  ),
                  Slider(
                    value: now.toDouble(),
                    min: 1380,
                    max: 1560,
                    divisions: 180,
                    onChanged: (v) => change(() => now = v.round()),
                  ),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      caption('23:00'),
                      Text(
                        hm(now),
                        style: const TextStyle(fontWeight: FontWeight.w800),
                      ),
                      caption('02:00'),
                    ],
                  ),
                  setting('Position', origins, origin, (i) => origin = i),
                  setting('Domicile', homes, home, (i) => home = i),
                  setting(
                    'Marge',
                    ['0 min', '5 min', '10 min', '15 min'],
                    margin ~/ 5,
                    (i) => margin = i * 5,
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text(
                      'Perturbation ligne 4',
                      style: TextStyle(fontSize: 15),
                    ),
                    value: disrupted,
                    onChanged: (v) => change(() => disrupted = v),
                  ),
                  caption(
                    'Simulation hors ligne · Horaires et positions fictifs. Ne pas utiliser pour voyager.',
                  ),
                ]),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class Sky extends CustomPainter {
  const Sky();
  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width, h = size.height;
    final fill = Paint()..color = const Color(0xff223354);
    final line = Paint()
      ..color = const Color(0xff92a8de)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.6;
    final y = h - 51;
    for (int i = 0; i < w; i += 16) {
      final top = y - 8 - (i * 17 % 29);
      canvas.drawRect(Rect.fromLTRB(i.toDouble(), top, i + 15, y + 6), fill);
      canvas.drawRect(
        Rect.fromLTWH(i + 4, top + 4, 2, 3),
        Paint()..color = const Color(0xff899dbc),
      );
    }
    canvas.drawCircle(
      Offset(w * .82, y - 43),
      14,
      Paint()..color = const Color(0xffffe796),
    );
    canvas.drawCircle(Offset(w * .82 + 6, y - 48), 13, Paint()..color = ink);
    final path = Path()
      ..moveTo(0, y)
      ..lineTo(w * .29, y)
      ..lineTo(w * .37, y - 22)
      ..lineTo(w * .64, y - 22)
      ..lineTo(w * .71, y)
      ..lineTo(w, y);
    canvas.drawPath(path, line);
    for (final a in [.1, .29, .45, .64, .89]) {
      canvas.drawCircle(
        Offset(w * a, a > .3 && a < .7 ? y - 22 : y),
        4,
        Paint()..color = lime,
      );
    }
  }

  @override
  bool shouldRepaint(Sky old) => false;
}
