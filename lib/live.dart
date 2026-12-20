part of 'main.dart';

class LiveHome extends StatefulWidget {
  const LiveHome({super.key});
  @override
  State<LiveHome> createState() => _LiveHomeState();
}

String searchKey(String s) {
  var value = s.toLowerCase();
  const accents = 'àâäçéèêëîïôöùûüÿ';
  const base = 'aaaceeeeiioouuuy';
  for (int i = 0; i < accents.length; i++) {
    value = value.replaceAll(accents[i], base[i]);
  }
  return value.replaceAll('œ', 'oe').replaceAll(RegExp('[^a-z0-9]'), '');
}

class _LiveHomeState extends State<LiveHome> with WidgetsBindingObserver {
  static const bridge = MethodChannel('fr.retours/metro');
  Map m = {};
  List stations = [];
  String busy = '', error = '';
  bool near = false, active = true;
  late final Timer timer;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    load('init');
    timer = Timer.periodic(const Duration(seconds: 20), (_) {
      if (active && m.isNotEmpty) load('report', quiet: true);
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    active = state == AppLifecycleState.resumed;
    if (active && m.isNotEmpty) load('report', quiet: true);
  }

  @override
  void dispose() {
    timer.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  Future<void> load(String method, {Map? args, bool quiet = false}) async {
    if (busy.isNotEmpty) return;
    if (!quiet) {
      setState(() {
        busy = method;
        error = '';
      });
    }
    try {
      final data = await bridge.invokeMapMethod(method, args);
      if (!mounted || data == null || quiet && busy.isNotEmpty) return;
      setState(() {
        final changed = m['dataset'] != null && m['dataset'] != data['dataset'];
        if (changed && data['stations'] == null) {
          scheduleMicrotask(() {
            if (mounted) load('init');
          });
        }
        m = data;
        if (data['stations'] != null) stations = data['stations'];
      });
      if (method == 'update' && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Horaires vérifiés et enregistrés.')),
        );
      }
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.message ?? 'Indisponible');
    } finally {
      if (mounted && !quiet) setState(() => busy = '');
    }
  }

  Future<void> link(String id) async {
    try {
      await bridge.invokeMethod('link', {'id': id});
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.message ?? 'Lien indisponible');
    }
  }

  Future<void> legal(String id) async {
    final page = legalPages[id]!;
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (ctx) => ListView(
        padding: const EdgeInsets.fromLTRB(20, 18, 20, 60),
        children: [
          Row(
            children: [
              Expanded(child: heading(page.first)),
              IconButton(
                onPressed: () => Navigator.pop(ctx),
                icon: const Icon(Icons.close),
              ),
            ],
          ),
          small('GetMeHome · 20 décembre 2026'),
          for (final paragraph in page.last.split('\n\n'))
            Padding(
              padding: const EdgeInsets.only(top: 14),
              child: paragraph.startsWith('## ')
                  ? heading(paragraph.substring(3))
                  : SelectableText(
                      paragraph,
                      style: const TextStyle(height: 1.45),
                    ),
            ),
          if (id == 'sources') ...[
            TextButton(
              onPressed: () => link('gtfs'),
              child: const Text('Horaires GTFS · Île-de-France Mobilités'),
            ),
            TextButton(
              onPressed: () => link('prim'),
              child: const Text('Prochains passages · PRIM'),
            ),
            TextButton(
              onPressed: () => link('license'),
              child: const Text('Licence Mobilités · texte intégral'),
            ),
          ],
          FilledButton(
            onPressed: () => link(id),
            child: Text(
              id == 'sources'
                  ? 'Accéder aux données et à la méthode'
                  : 'Lire en ligne',
            ),
          ),
        ],
      ),
    );
  }

  Future<void> configure() async {
    final on = m['configured'] != true;
    if (on) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('Activer le trafic PRIM ?'),
          scrollable: true,
          content: const Text(
            'Pour vérifier les passages, le téléphone transmet les identifiants du départ et des correspondances à needaname.fr. Le serveur voit ton IP. La position GPS reste sur ton téléphone. Les vérifications peuvent aussi avoir lieu depuis le widget et avant un rappel. Tu peux couper le direct ici à tout moment.',
          ),
          actions: [
            TextButton(
              onPressed: () => legal('privacy'),
              child: const Text('Confidentialité'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: const Text('Annuler'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('Activer'),
            ),
          ],
        ),
      );
      if (ok != true || !mounted) return;
    }
    await load('online', args: {'enabled': on});
  }

  Future<void> pick(String key) async {
    String query = '';
    final id = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, refresh) {
          final results = stations
              .where((s) => searchKey(s['name']).contains(query))
              .toList();
          return Padding(
            padding: EdgeInsets.fromLTRB(
              18,
              18,
              18,
              MediaQuery.viewInsetsOf(ctx).bottom,
            ),
            child: Column(
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        key == 'home' ? 'Station maison' : 'Station de départ',
                        style: const TextStyle(
                          fontSize: 20,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ),
                    IconButton(
                      onPressed: () => Navigator.pop(ctx),
                      icon: const Icon(Icons.close),
                    ),
                  ],
                ),
                TextField(
                  autofocus: true,
                  decoration: const InputDecoration(
                    prefixIcon: Icon(Icons.search),
                    hintText: 'Chercher une station',
                    border: OutlineInputBorder(),
                  ),
                  onChanged: (s) => refresh(() => query = searchKey(s)),
                ),
                if (results.isEmpty)
                  const Padding(
                    padding: EdgeInsets.all(24),
                    child: Text('Aucune station trouvée.'),
                  ),
                Expanded(
                  child: ListView.builder(
                    itemCount: results.length,
                    itemBuilder: (_, i) {
                      final s = results[i];
                      return ListTile(
                        title: Text(s['name']),
                        subtitle: Text('${s["lines"]}'),
                        trailing: m['${key}Id'] == s['id']
                            ? const Icon(Icons.check_circle)
                            : null,
                        onTap: () => Navigator.pop(ctx, s['id']),
                      );
                    },
                  ),
                ),
                if (m['${key}Id'] != '')
                  SafeArea(
                    top: false,
                    child: TextButton(
                      onPressed: () => Navigator.pop(ctx, ''),
                      child: const Text('Effacer cette station'),
                    ),
                  ),
              ],
            ),
          );
        },
      ),
    );
    if (id != null && mounted) await load('save', args: {key: id});
  }

  Future<void> update() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Actualiser les horaires ?'),
        content: const Text(
          'Vérifier sur needaname.fr si un nouveau fichier est disponible (environ 10 Mo en cas de mise à jour). Aucune station ni position GPS n’est demandée pour cette opération.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Annuler'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Vérifier'),
          ),
        ],
      ),
    );
    if (ok == true && mounted) await load('update');
  }

  Widget block(List<Widget> children) => Container(
    padding: const EdgeInsets.all(16),
    margin: const EdgeInsets.only(top: 12),
    decoration: BoxDecoration(
      color: Colors.white,
      borderRadius: BorderRadius.circular(22),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: children,
    ),
  );
  Widget small(String s) =>
      Text(s, style: const TextStyle(color: muted, fontSize: 13, height: 1.45));
  Widget heading(String s) => Text(
    s,
    style: const TextStyle(
      color: ink,
      fontWeight: FontWeight.w800,
      fontSize: 17,
    ),
  );
  bool get ready => busy.isEmpty;
  Widget setting(String key, String label, int max) {
    int v = m[key];
    return Row(
      children: [
        Expanded(child: Text(label)),
        IconButton(
          onPressed: ready && v > 0
              ? () => load('save', args: {key: v - 1})
              : null,
          icon: const Icon(Icons.remove_circle_outline),
        ),
        Text('$v min'),
        IconButton(
          onPressed: ready && v < max
              ? () => load('save', args: {key: v + 1})
              : null,
          icon: const Icon(Icons.add_circle_outline),
        ),
      ],
    );
  }

  String date(String day) =>
      '${day.substring(6)}/${day.substring(4, 6)}/${day.substring(0, 4)}';
  @override
  Widget build(BuildContext context) {
    final legs = m['legs'] as List? ?? [];
    // After the last metro, RER or tram: next way home, Noctilien included.
    final night = m['night'] as List? ?? [];
    final afterLast = night.isNotEmpty && (legs.isEmpty || m['missed'] == true);
    final deps = m['departures'] as List? ?? [];
    final origin = m['station'] ?? '', home = m['home'] ?? '';
    final valid = m['valid'] == true;
    final minutes = m['minutes'] ?? 0;
    final board = m['board'] as List? ?? [];
    final risk = m['risk'] ?? '';
    final armed = m['enabled'] == true;
    final configured = m['configured'] == true;
    final title = risk != ''
        ? 'Trajet à risque'
        : !valid
        ? 'Horaires indisponibles'
        : origin == ''
        ? 'D’où pars-tu ?'
        : home == ''
        ? 'Où rentres-tu ?'
        : home == origin
        ? 'Tu es à destination'
        : afterLast
        ? 'Bus de nuit à ${night.first["dep"]}'
        : legs.isEmpty
        ? 'Aucun trajet trouvé'
        : m['missed'] == true
        ? 'Départ limite passé'
        : minutes <= 0
        ? 'Pars maintenant'
        : minutes >= 60
        ? 'Pars dans ${minutes ~/ 60} h ${(minutes % 60).toString().padLeft(2, "0")}'
        : 'Pars dans $minutes min';
    return Scaffold(
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 10, 16, 30),
          children: [
            Row(
              children: [
                const Icon(Icons.directions_subway_filled, color: ink),
                const SizedBox(width: 8),
                Expanded(child: heading('Dernier Métro')),
                if (m.isNotEmpty) Text('${m["now"]} · Paris'),
                PopupMenuButton<String>(
                  tooltip: 'Informations',
                  onSelected: legal,
                  itemBuilder: (_) => [
                    for (final id in legalPages.keys)
                      PopupMenuItem(
                        value: id,
                        child: Text(legalPages[id]!.first),
                      ),
                  ],
                ),
                IconButton(
                  tooltip: 'Actualiser',
                  onPressed: !ready
                      ? null
                      : () => load(
                          m.isEmpty
                              ? 'init'
                              : m['distance'] >= 0
                              ? 'locate'
                              : 'report',
                        ),
                  icon: const Icon(Icons.refresh),
                ),
              ],
            ),
            if (!ready) ...[
              const LinearProgressIndicator(),
              small(
                busy == 'update'
                    ? 'Téléchargement et traitement des horaires…'
                    : busy == 'locate'
                    ? 'Recherche de ta position…'
                    : 'Lecture des horaires…',
              ),
            ],
            if (error.isNotEmpty)
              block([
                Text(error, style: const TextStyle(color: Colors.deepOrange)),
                if (m.isEmpty)
                  TextButton(
                    onPressed: () => load('init'),
                    child: const Text('Réessayer'),
                  ),
              ]),
            if (m.isNotEmpty) ...[
              Container(
                clipBehavior: Clip.antiAlias,
                decoration: BoxDecoration(
                  color: ink,
                  borderRadius: BorderRadius.circular(24),
                ),
                child: CustomPaint(
                  painter: const Sky(),
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(18, 20, 18, 95),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          home == ''
                              ? 'RETOUR À LA MAISON'
                              : 'Maison  ·  $home',
                          style: const TextStyle(
                            color: Colors.white,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                        const SizedBox(height: 12),
                        Text(
                          title,
                          style: const TextStyle(
                            color: lime,
                            fontWeight: FontWeight.w900,
                            fontSize: 28,
                            height: 1.15,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          risk != ''
                              ? '$risk · Cherche un départ plus tôt.'
                              : afterLast
                              ? 'Dernier train passé · Pars à ${m["nightLeave"]}   ·   Arrivée ${m["nightArrive"]}'
                              : legs.isNotEmpty
                              ? 'Départ conseillé ${m["safe"]}   ·   Arrivée ${legs.last["arr"]}'
                              : valid
                              ? 'Métro, RER, tram · Horaires prévus'
                              : 'Mets à jour les données ci-dessous.',
                          style: const TextStyle(color: Colors.white),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
              if (legs.isNotEmpty)
                block([
                  SwitchListTile.adaptive(
                    contentPadding: EdgeInsets.zero,
                    title: Text(
                      armed
                          ? 'Rappel activé à ${m["safe"]}'
                          : 'Me prévenir à ${m["safe"]}',
                    ),
                    secondary: Icon(
                      armed
                          ? Icons.notifications_active
                          : Icons.notifications_outlined,
                    ),
                    value: armed,
                    onChanged:
                        ready && (armed || m['missed'] != true && minutes > 0)
                        ? (on) => load('alarm', args: {'enabled': on})
                        : null,
                  ),
                  small(
                    'Pour ce trajet uniquement · ${m["walk"]} min de marche + ${m["margin"]} min de marge. Ajustable plus bas.',
                  ),
                  if (m['alarmError'] != null)
                    Text(
                      m['alarmError'],
                      style: const TextStyle(color: Colors.deepOrange),
                    ),
                  if (!armed && minutes <= 0)
                    small('L’heure du rappel est passée.'),
                  if (armed)
                    small(
                      'Ce rappel reste lié à la station affichée. Si tu te déplaces, actualise ta position.',
                    ),
                ]),
              if (m['stale'] == true || m['syncIssue'] == true)
                block([
                  heading(
                    m['stale'] == true
                        ? 'Horaires de plus de 24 h'
                        : 'Mise à jour indisponible',
                  ),
                  small(
                    'Fichier du ${m["source"]}. Vérifie les horaires auprès du transporteur avant de partir.',
                  ),
                  if (valid)
                    TextButton(
                      onPressed: ready ? update : null,
                      child: const Text('Vérifier maintenant'),
                    ),
                ]),
              if (!valid)
                FilledButton(
                  onPressed: ready ? update : null,
                  child: const Text('Mettre à jour les horaires'),
                ),
              block([
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: const Icon(Icons.home_outlined),
                  title: Text(home == '' ? 'Choisir ma station maison' : home),
                  subtitle: const Text('Maison'),
                  trailing: const Icon(Icons.edit_outlined),
                  onTap: ready ? () => pick('home') : null,
                ),
                const Divider(height: 1),
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: const Icon(Icons.trip_origin),
                  title: Text(
                    origin == '' ? 'Choisir le départ sans GPS' : origin,
                  ),
                  subtitle: const Text('Départ'),
                  trailing: const Icon(Icons.edit_outlined),
                  onTap: ready ? () => pick('from') : null,
                ),
                OutlinedButton.icon(
                  onPressed: ready ? () => load('locate') : null,
                  icon: const Icon(Icons.my_location),
                  label: const Text('Trouver la station la plus proche'),
                ),
                if (m['distance'] >= 0)
                  small(
                    'Position du ${m["located"]} · ${m["distance"]} m à vol d’oiseau · précision ±${m["accuracy"]} m. Vérifie la station et la marche.',
                  ),
                small(
                  'Sans GPS, choisis ton départ dans la liste. La dernière station sélectionnée reste enregistrée.',
                ),
              ]),
              const SizedBox(height: 12),
              block([
                heading(
                  configured
                      ? m['traffic'] ?? 'Trafic PRIM'
                      : 'Direct désactivé',
                ),
                if (!configured)
                  small(
                    'Horaires théoriques uniquement. Un retard peut faire manquer une correspondance.',
                  ),
                if (configured && legs.isNotEmpty) ...[
                  small(
                    'Départs avec prévision associée · ${m["matched"] ?? 0}/${legs.length}.',
                  ),
                  if ((m['matched'] ?? 0) < legs.length)
                    small(
                      'Trajet non confirmé en totalité. Vérifie le trafic et prévois un départ plus tôt.',
                    ),
                  if (armed)
                    small(
                      'Si le rappel est activé assez tôt, le trafic sera vérifié 20 min avant celui-ci.',
                    ),
                ],
                small('Un retard annoncé ne repousse jamais ton rappel.'),
                TextButton(
                  onPressed: ready ? configure : null,
                  child: Text(
                    configured ? 'Désactiver le direct' : 'Activer le direct',
                  ),
                ),
              ]),
              SegmentedButton<bool>(
                segments: const [
                  ButtonSegment(value: false, label: Text('Retour')),
                  ButtonSegment(value: true, label: Text('Passages')),
                ],
                selected: {near},
                onSelectionChanged: (v) => setState(() => near = v.first),
              ),
              if (near)
                block([
                  if (configured) ...[
                    heading('Prochains passages PRIM'),
                    if (board.isEmpty)
                      small('Pas de prévision récente disponible.'),
                    for (final entry in board)
                      Padding(
                        padding: const EdgeInsets.symmetric(vertical: 6),
                        child: Text(entry.toString()),
                      ),
                    const Divider(height: 24),
                  ],
                  heading('Passages prévus'),
                  if (deps.isEmpty)
                    small('Aucun passage disponible pour ce départ.'),
                  for (final d in deps) ...[
                    const Divider(height: 24),
                    Text(
                      d['dir'],
                      style: const TextStyle(fontWeight: FontWeight.bold),
                    ),
                    Text(
                      d['next'],
                      style: const TextStyle(
                        fontSize: 19,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    small('Dernier à ${d["last"]}'),
                  ],
                ])
              else ...[
                if (night.isNotEmpty)
                  block([
                    heading('Après le dernier train'),
                    const SizedBox(height: 10),
                    small(
                      'Prochain trajet possible, Noctilien compris. Départ à pied à ${m["nightLeave"]}, arrivée prévue à ${m["nightArrive"]}. Horaires prévus, sans direct.',
                    ),
                    for (int i = 0; i < night.length; i++) ...[
                      const Divider(height: 24),
                      if (i > 0) small('Correspondance à ${night[i]["from"]}'),
                      Text(
                        '${night[i]["dep"]}    ${night[i]["line"]}   ${night[i]["from"]}',
                        style: const TextStyle(
                          color: ink,
                          fontSize: 16,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      small('Direction ${night[i]["dir"]}'),
                      Text('${night[i]["arr"]}    ${night[i]["to"]}'),
                    ],
                    if (night.last['to'] != home)
                      small('Fin du trajet à pied jusqu’à $home.'),
                  ]),
                if (legs.isNotEmpty)
                  block([
                    heading('Dernier trajet théorique'),
                    const SizedBox(height: 10),
                    small(
                      'Départ à pied au plus tard à ${m["leave"]} selon la marche indiquée.',
                    ),
                    for (int i = 0; i < legs.length; i++) ...[
                      const Divider(height: 24),
                      if (i > 0) small('Correspondance à ${legs[i]["from"]}'),
                      Text(
                        '${legs[i]["dep"]}    ${legs[i]["line"]}   ${legs[i]["from"]}',
                        style: const TextStyle(
                          color: ink,
                          fontSize: 16,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      small('Direction ${legs[i]["dir"]}'),
                      if (configured)
                        Text(
                          legs[i]["estimate"] == null
                              ? 'Direct non confirmé'
                              : 'PRIM · ${legs[i]["estimate"]}',
                          style: const TextStyle(fontWeight: FontWeight.bold),
                        ),
                      Text('${legs[i]["arr"]}    ${legs[i]["to"]}'),
                    ],
                  ]),
                block([
                  heading('Temps à prévoir'),
                  setting('walk', 'Marche et accès au quai', 120),
                  setting('margin', 'Marge de sécurité', 30),
                  small(
                    'La marche est une estimation modifiable. L’arrivée correspond à la station maison.',
                  ),
                ]),
              ],
              block([
                heading('Horaires prévus'),
                small(
                  'Service du ${date(m["day"])} · heure de Paris. Le calcul utilise les horaires prévus. Les estimations PRIM, si disponibles, sont indiquées séparément.',
                ),
                const SizedBox(height: 8),
                small(
                  'Île-de-France Mobilités · GTFS du ${m["source"]} · jusqu’au ${date(m["until"])}. Licence Mobilités.',
                ),
                SwitchListTile.adaptive(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Actualisation automatique'),
                  subtitle: const Text(
                    'Sur réseau non facturé au volume, selon Android.',
                  ),
                  value: m['auto'] != false,
                  onChanged: ready
                      ? (v) => load('auto', args: {'enabled': v})
                      : null,
                ),
                TextButton.icon(
                  onPressed: ready ? update : null,
                  icon: const Icon(Icons.download),
                  label: const Text('Mettre à jour les données'),
                ),
                for (final id in ['sources', 'privacy', 'terms'])
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(legalPages[id]!.first),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => legal(id),
                  ),
              ]),
            ],
          ],
        ),
      ),
    );
  }
}
