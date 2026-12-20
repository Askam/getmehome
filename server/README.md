# GetMeHome 1.3 · installation sur Ubuntu

Le client Android appelle **https://needaname.fr/getmehome/**. Le serveur écoute uniquement sur 127.0.0.1:18473. Ce paquet n’installe ni site web, ni DNS, ni certificat. Garder l’archive et les sources hors du répertoire web. L’installateur ne modifie pas les virtual hosts.

## Import des jetons

Si tu disposes de prim.env, le transférer séparément dans ton dossier personnel, hors du site et du dépôt. Appliquer chmod 600 ~/prim.env. Pour une première installation, utiliser sudo bash install.sh ~/prim.env à la place de sudo bash install.sh à l’étape 1 et passer directement aux contrôles de l’étape 2. Pour une installation existante, depuis ce répertoire, exécuter sudo python3 -I import_config.py ~/prim.env puis sudo systemctl restart getmehome. Les fichiers de destination sont remplacés. Vérifier les plafonds en cas de configuration personnalisée.

Le fichier privé contient PRIM_API_KEY, PRIM_DATASET_TOKEN, PRIM_DAILY et PRIM_SECOND. Seule la clé des passages et les plafonds sont transmis à l’API via /etc/getmehome/prim.env. Le jeton de jeux de données est conservé séparément dans /etc/getmehome/dataset.env pour un usage ultérieur. Le GTFS public ne le demande pas. Les deux fichiers sont réservés à root. Ne jamais ajouter prim.env à cette archive.

## 1. Préparer le Kimsufi

Ubuntu 22.04 ou 24.04, Python 3.10 ou plus récent, JDK 17 ou 21, systemd, site HTTPS déjà opérationnel. Prévoir environ 1,5 Go de mémoire disponible et 2 Go de stockage libre pendant la compilation régionale. Vérifier que le compte système getmehome, le port local 18473 et les chemins /opt/getmehome, /etc/getmehome et /var/lib/getmehome sont libres ou dédiés à ce service. Aucun port public supplémentaire à ouvrir.

Après transfert de l’archive dans le dossier personnel, exécuter les commandes suivantes. Le premier téléchargement GTFS pèse environ 180 Mo. La compilation peut prendre quelques minutes.

```bash
sudo apt-get update
sudo apt-get install -y unzip curl ca-certificates python3-venv openjdk-17-jdk-headless
unzip GetMeHome-serveur-1.3.0.zip
cd server
less install.sh
sudo bash install.sh
sudo systemctl status getmehome.service getmehome-feed.timer --no-pager
curl -fsS http://127.0.0.1:18473/getmehome/health
```

Le script installe un utilisateur système dédié, un environnement Python isolé, des dépendances verrouillées par empreinte, le compilateur et deux services. Il ne modifie pas la clé existante. Une installation ultérieure remplace le code et redémarre uniquement GetMeHome. Si un dossier /opt/getmehome non identifié existe déjà, l’installation s’arrête. Garder une copie de la version précédente pour revenir en arrière. L’application continue à utiliser son extrait hors ligne tant qu’il reste valide.

## 2. Ajouter la clé uniquement sur Ubuntu

Obtenir une clé sur [PRIM – Prochains passages](https://prim.iledefrance-mobilites.fr/fr/apis/idfm-ivtr-requete_unitaire) avec le compte de l’éditeur. Ne la mettre ni dans le code, ni dans une commande, ni dans l’app. Ouvrir le fichier protégé.

```bash
sudoedit /etc/getmehome/prim.env
sudo chown root:root /etc/getmehome/prim.env
sudo chmod 600 /etc/getmehome/prim.env
sudo systemctl restart getmehome
curl -fsS http://127.0.0.1:18473/getmehome/health
```

Dans l’éditeur, écrire la clé après PRIM_API_KEY=. Les deux autres valeurs par défaut réservent au maximum 950 appels sur 24 h glissantes et 4 par seconde. Adapter aux droits accordés par IDFM et aux autres services utilisant le compte. « configured » confirme la présence de la clé, jamais sa validité. Pour tester une requête réelle sur République, exécuter la commande suivante. Un appel peut être décompté du quota.

```bash
curl -sS -w '\nHTTP %{http_code}\n' http://127.0.0.1:18473/getmehome/v1/stops/71311
```

Réponse 200 avec un objet Siri si le fournisseur répond, éventuellement sans passage disponible. 404 si la station n’est pas dans l’extrait, 429 si une limite est atteinte, 503 en l’absence de clé, de fichier de référence ou de réponse utilisable. Ne pas augmenter les plafonds pour contourner les quotas contractuels. Dimensionner le quota avant une distribution large. À une requête par minute par station non mutualisée, 950 appels représentent moins de 16 heures cumulées de consultation. Le cache ne garantit pas la disponibilité.

## 3. Raccorder le site existant

Sauvegarder le virtual host actuel. Choisir uniquement la configuration correspondant au serveur HTTPS utilisé. Aucun de ces fichiers ne doit remplacer l’ensemble du virtual host. Si le site est derrière un CDN, y désactiver la mise en cache et les journaux de ce chemin. Configurer les adresses de confiance du proxy pour obtenir l’adresse du client sans accepter d’en-têtes arbitraires. Vérifier tous les journaux, y compris les journaux d’erreur et de supervision.

### Nginx

Dans le bloc server HTTPS de needaname.fr, ajouter la ligne suivante, en évitant les conflits avec une location existante.

```nginx
include /opt/getmehome/deploy/nginx.conf;
```

```bash
sudo nginx -t && sudo systemctl reload nginx
```

### Apache 2.4

Activer les modules requis.

```bash
sudo a2enmod proxy proxy_http headers setenvif
```

Ajouter dans le VirtualHost HTTPS de needaname.fr, avant toute règle générale de proxy ou de réécriture, la directive suivante.

```apache
Include /opt/getmehome/deploy/apache.conf
```

Pour chaque directive CustomLog concernée, conserver le chemin et le format et ajouter la condition env=!skip_metro. Si une condition existe déjà, combiner les conditions avec une expression adaptée au virtual host. Vérifier qu’aucun journal global, CDN ou module de statistiques ne recopie les chemins des stations. Adapter aussi les règles de réécriture qui intercepteraient /getmehome/.

```bash
sudo apache2ctl configtest && sudo systemctl reload apache2
```

## 4. Vérifications avant publication

```bash
for path in health v1/feed v2/feed privacy terms sources licence.pdf; do
  curl -fsS -o /dev/null -w "%{http_code} $path\n" "https://needaname.fr/getmehome/$path"
done
curl -fsS https://needaname.fr/getmehome/health
curl -fsS https://needaname.fr/getmehome/v1/feed
curl -fsS https://needaname.fr/getmehome/v1/metro.gz | sha256sum
curl -fsS https://needaname.fr/getmehome/v2/feed
curl -fsS https://needaname.fr/getmehome/v2/network.gz | sha256sum
```

Vérifier le statut 200, le type des pages, feed et configured à true, puis comparer l’empreinte au champ sha256. Une page HTML renvoyée par défaut par le site peut aussi donner 200. Faire un essai du direct avec le téléphone, confirmer le fonctionnement des rappels écran éteint et après redémarrage, tester le refus de localisation et la perte de réseau.

- Politique à renseigner dans Google Play après activation du site — https://needaname.fr/getmehome/privacy
- CGU — https://needaname.fr/getmehome/terms
- Sources, copie de la licence, extrait et algorithme — https://needaname.fr/getmehome/sources

Avant diffusion, confirmer le responsable de traitement, l’hébergement effectivement choisi, le contact, les durées, les journaux techniques et les éventuels transferts. Les textes partent du site needaname.fr et de l’hébergement OVH déclaré. Les pages sont aussi embarquées dans lib/legal.dart. Modifier les deux versions ensemble. Évaluer avec IDFM la nécessité du repartage sur transport.data.gouv.fr sous le jeu initial et dans le format d’origine au titre des articles 5.6 d et 5.8. L’extrait offert ici se limite au métro. Aucune déclaration à un tiers ou publication sur ce portail n’a été effectuée.

## Exploitation et sécurité

Le service de données interroge le GTFS officiel chaque heure à la minute 10, avec un décalage aléatoire de deux minutes maximum. Il compile le dernier fichier modifié avec Feed.java en deux versions, v1 (métro seul, pour Android 1.3.0) et v2 (métro, RER, Transilien, tramway, Noctilien, pour Android 1.4.0), vérifie le calendrier, les lignes et les stations puis remplace atomiquement le manifeste. Si la compilation échoue, l’ancienne version reste servie. Contrôler la date stamp (millisecondes Unix). Configurer une alerte d’exploitation en cas de fichier de plus de 24 h. Le téléphone vérifie le manifeste au lancement et périodiquement sur réseau non facturé au volume si Android le permet. La synchronisation manuelle reste disponible.

```bash
sudo journalctl -u getmehome-feed.service -n 40 --no-pager
sudo systemctl list-timers getmehome-feed.timer
sudo systemctl start getmehome-feed.service
sudo systemctl restart getmehome.service
```

Utiliser un seul processus Gunicorn avec les huit threads prévus. Les requêtes d’une même station sont mutualisées. Les seules destinations sortantes applicatives sont les services officiels de transport. Les erreurs fournisseur ne sont pas relayées en clair. Le plafond de 30 appels API par minute par IP ou préfixe IPv6 limite les abus. Les plafonds fournisseur sont persistants dans /var/lib/getmehome/quota.db. Limiter aussi la bande passante du proxy si nécessaire. L’API est publique, donc des demandes distribuées peuvent épuiser le budget et rendre le direct indisponible. Éviter les clés client statiques. Si les abus deviennent récurrents, ajouter de l’attestation de l’application avec validation côté serveur.

Les fichiers publics et les scripts peuvent être versionnés. Garder le fichier prim.env, toutes les clés Android, les bases de quotas, journaux et sauvegardes hors de Git. Ne pas utiliser une CI déclenchée par des contributions externes avec des secrets de production. Une fuite impose la révocation immédiate de la clé, son remplacement côté serveur et le nettoyage de l’historique.

## Info trafic officielle (v1/traffic)

GET /getmehome/v1/traffic renvoie les perturbations IDFM du flux PRIM disruptions_bulk/disruptions/v2, réduites aux lignes de l’extrait v2 (métro, RER, Transilien, tram, Noctilien) et aux périodes comprises entre une heure avant et 36 heures après la mise à jour. La même clé PRIM_API_KEY est utilisée. Le fournisseur accorde 1000 appels par jour pour ce flux. Le relais fait au plus un appel toutes les 2 minutes pour tous les utilisateurs, plafonné par PRIM_TRAFFIC_DAILY (900 par défaut, compteur séparé dans quota.db). Après un refus 401, 403 ou 429, il attend 10 minutes. Le téléphone ne transmet ni trajet ni station et réutilise la copie pendant 2 minutes, avec ETag.

Contrat, version 1. status vaut ok (copie de moins de 15 minutes, liste éventuellement vide), stale (copie de 15 à 60 minutes) ou unavailable (pas de copie récente : la liste est vide et ne signifie pas un trafic normal). reason précise not_configured, quota ou provider. fetchedAt et sourceUpdatedAt sont en millisecondes Unix. Chaque perturbation contient id, severity (blocking, disrupted, information), cause (works, incident, information), title, summary, text en texte brut, updatedAt, periods ([début, fin] en millisecondes), impacts (code de ligne C0xxxx, sans stations pour la ligne entière, sinon numéros de station de l’extrait, partial si un arrêt n’a pas pu être placé) et sections orientées (line, from, to). Toute évolution incompatible passera par v2/traffic.

Les quais et zones des messages sont rattachés aux stations grâce à /var/lib/getmehome/stops.json, écrit par refresh.py depuis stops.txt à chaque compilation. Sans ce fichier, la tâche suivante recompile l’extrait pour le créer. Test réel, un appel décompté :

```bash
sudo systemctl start getmehome-feed.service   # crée stops.json si absent
curl -fsS http://127.0.0.1:18473/getmehome/v1/traffic | head -c 600
```

Retour arrière : réinstaller la version précédente du dossier server. Les anciens clients n’appellent pas v1/traffic, et l’application 1.4 affiche « Info trafic indisponible » si la route manque. stops.json peut rester en place.

Pour retirer le service, supprimer d’abord l’inclusion du proxy et recharger après un test de configuration. Puis arrêter les unités avec sudo systemctl disable --now getmehome-feed.timer getmehome.service et sudo systemctl stop getmehome-feed.service. Les données et secrets restent sur le serveur pour un éventuel retour en arrière.
