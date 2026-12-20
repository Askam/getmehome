# GetMeHome · Reprise par Claude Code
20 décembre 2026 · [Askam/getmehome](https://github.com/Askam/getmehome)

## Mission

Implémente les perturbations officielles sur les trajets Android. Vérifie la source IDFM avant de coder. Travaille en français, par commits testés. Préserve les modifications existantes et documente les blocages. Le déploiement serveur et la publication Play restent à décider avec le propriétaire.

## Reprendre depuis Git

La branche `feature/trajets` contient déjà les favoris, la navigation et les changements du widget sur la base de la version Android 1.4.0+5. Aucun import d’archive n’est nécessaire.

Dans un clone existant, vérifie que le répertoire de travail est propre et conserve tout travail en cours avant de changer de branche.

```bash
git status --short --branch
git fetch origin
git switch feature/trajets
git pull --ff-only origin feature/trajets
git switch -c feature/perturbations
```

Si tu as déjà commencé le développement des perturbations, compare ta branche avec `origin/feature/trajets` avant d’intégrer les changements. Ne recrée pas une branche existante.

## Ce qui existe

- Flutter avec moteur natif Android, identifiant getmehome.needaname.fr. iOS et web restent des démos. Le faux incident dans lib/main.dart appartient à la démo.
- Départ GPS ponctuel ou station manuelle, destination modifiable, favoris locaux dont Maison. L’ancienne station maison est migrée. Aucun suivi GPS continu. Les trajets doivent relier uniquement le départ et la destination choisis.
- Dernier trajet ferroviaire ou tram, prochain trajet avec recherche d’arrivée au plus tôt, précédent et suivant. Le prochain peut sauter un départ plus lent. Après le dernier train, possibilité Noctilien sur horaires prévus. Widget Android dernier/prochain. Pas de liste de toutes les lignes de la station.
- Le rappel ponctuel est attaché au dernier trajet vers la destination active. Heure limite moins marche et accès au quai, moins marge réglable de 10 minutes par défaut. Naviguer entre les départs ne doit pas déplacer ce rappel. Un retard ne doit jamais le repousser.
- Direct facultatif via le serveur. L’app vérifie les passages et rapproche ligne, direction et heure théorique à 30 secondes près. Elle ignore les prévisions de plus de deux minutes. Une absence de prévision, fréquente longtemps avant le départ, ne prouve ni retard ni circulation normale. Annulation, avance et correspondance menacée sont déjà traitées. Le contrôle 20 minutes avant le rappel dépend de son activation suffisamment tôt. Pas de surveillance permanente.

## Où intervenir

- lib/live.dart gère le vrai écran Android, le canal fr.retours/metro et le choix de trajet. lib/legal.dart contient les mentions. Mettre à jour aussi les pages concernées de server/public si les données échangées évoluent.
- Sous android/app/src/main, voir kotlin/getmehome/needaname/fr/ pour MainActivity.kt (Store et MetroWidget), Traffic.kt (requêtes et cache), Reminder.kt et ScheduleJob.kt. Le rapport principal contient le dernier trajet, journey la sélection et widgetJourney le prochain trajet du widget. Ne pas mélanger leurs alertes.
- Dans java/getmehome/needaname/fr/, Network.java calcule les itinéraires et Transit.java associe les passages. Vérifier la cohérence avec server/compiler si le format des horaires change.
- server/app.py est le relais Python WSGI. Il interroge actuellement stop-monitoring. Lire server/README.md, server/refresh.py et server/deploy. Serveur Ubuntu, base publique https://needaname.fr/getmehome/ avec health, v1/stops/{id}, v1/feed et v2/feed. Conserver les anciens clients. Un précédent contrôle du service de passages a réussi. Le statut configured ne valide aucun droit supplémentaire.

## Ordre de travail proposé

1. **Données officielles.** Vérifier sur [PRIM](https://prim.iledefrance-mobilites.fr/) le service d’information trafic utilisable, sa licence, son schéma, les droits et quotas du compte. Aucun accès au flux d’incidents n’a été confirmé. Identifier les codes stables des lignes, arrêts, directions, sections et périodes. Ne pas déduire une interruption d’une absence de passages. Si l’accès manque, isoler l’adaptateur et tester avec des exemples clairement identifiés comme simulés. Signaler précisément l’abonnement ou la validation manquante.
2. **Serveur.** Ajouter une réponse versionnée, minimale et compatible avec l’existant. Prévoir cache mutualisé, limites de débit, délais, gestion des erreurs et date de fraîcheur. Différencier flux récent vide, incident actif, information périmée et service indisponible. Ne jamais présenter une absence de données comme un trafic normal. Éviter une requête amont par utilisateur et par rafraîchissement.
3. **Application et widget.** Filtrer sur les étapes du trajet, le sens, le tronçon et le créneau quand disponibles. Distinguer une perturbation de ligne potentiellement pertinente d’une interruption qui bloque réellement le trajet. Afficher source, impact, heure de mise à jour et reprise estimée seulement si fournie. Respecter le choix de direct désactivé. Préserver les suppressions de trains et les alertes existantes.
4. **Notifications.** Avertir si le dernier retour risque d’être compromis, même pendant la consultation d’un autre départ. Dédupliquer par incident et changement d’impact. Vérifier changement de destination, suppression de favori, refus de permission, écran éteint et redémarrage. Documenter les limites des contrôles en arrière-plan.
5. **Alternative puis livraison.** Après validation des alertes, rechercher un autre itinéraire en excluant les sections impraticables uniquement pendant les périodes confirmées. Respecter marche et correspondances. Si aucune alternative fiable n’existe, l’indiquer. Préparer ensuite un AAB de test si demandé. Vérifier le dernier versionCode dans Play avant de l’incrémenter, garder le package et la clé d’import existants.

## Vérification

Référence du README pour la compilation locale avec Flutter 3.35.7, JDK 21, SDK Android 36. Vérifier le lockfile avec le SDK installé. Le test précédent a utilisé le cache Flutter hors ligne avec quelques versions de dépendances différentes, sans conserver de changement de pubspec.lock. JSON_JAR doit pointer vers org.json:json:20240303.

```bash
flutter pub get
flutter analyze
flutter test
(cd server && python3 -m unittest -v)
mkdir -p build/network
javac -cp "$JSON_JAR" -d build/network android/app/src/main/java/getmehome/needaname/fr/*.java tool/*.java
java -ea -cp "build/network:$JSON_JAR" getmehome.needaname.fr.NetworkTest
java -ea -cp "build/network:$JSON_JAR" getmehome.needaname.fr.TransitTest
git diff --check
git status --short
```

Bilan avant reprise sur le code trajets. 5 tests Flutter réussis, analyse sans anomalie, compilation Java/Kotlin vérifiée, 173 itinéraires testés sur six jours, tests Transit réussis. 8 tests serveur réussis sur la version de reprise. Aucun nouveau bundle Play ni validation sur téléphone réel. Les tests de localisation utilisent un canal simulé. Les tests réseau Java dépendent du calendrier embarqué de décembre 2026 et janvier 2027.

Ajouter des tests pour incident sur une autre ligne, direction opposée, tronçon hors parcours, travaux futurs, passage de minuit, reprise, incident sans date de fin, flux vide ou trop ancien, quota épuisé, hors ligne, doublons, changement de favori et absence de détour. Mesurer aussi la latence de « Précédent » sur téléphone, vérifier la navigation de nuit et les petits écrans.

## Sécurité et retour à Codex

Le dépôt est public. Aucun secret joint. Garder les jetons PRIM sur le serveur et les clés de signature dans le stockage privé du propriétaire. Ne pas demander le contenu des fichiers privés dans le chat. Aucun besoin d’accéder aux secrets pour importer le code et tester hors ligne.

Terminer avec les commits et leur emplacement, tests effectués, limites restantes, contrat serveur et procédure de mise à jour ou de retour arrière si nécessaire. Pour chaque blocage, préciser la commande, l’erreur expurgée et l’accès requis. Indiquer comment transférer les nouveaux commits si la branche est restée locale.
