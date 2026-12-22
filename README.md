# Dernier Métro · GetMeHome 1.5.1

Android 7 et plus, versionCode 7, getmehome.needaname.fr. Les versions web et iOS restent les maquettes de la première version, identifiées comme démo.

## Sur Android

Toucher le départ ou la destination dans le bandeau pour changer de station. Utiliser « Enregistrer la destination » pour créer un favori local, par exemple Maison ou Bureau. Choisir une autre destination conserve les favoris. La station maison de la version précédente devient le favori Maison.

« Prochain trajet » recherche une arrivée au plus tôt en tenant compte de la marche. « Dernier trajet » calcule le dernier départ ferroviaire ou en tram. Les flèches permettent de consulter un départ antérieur ou ultérieur pendant le même service. Le rappel reste lié au dernier trajet vers la destination active. Le widget alterne entre le prochain trajet et le dernier départ.

 Le bouton de localisation cherche la station de métro, RER, Transilien ou tramway la plus proche à vol d’oiseau dans un rayon de 5 km. La précision dépend du signal et des permissions Android. Corriger le temps de marche et d’accès au quai si nécessaire. L’estimation initiale utilise une minute par 60 mètres et trois minutes pour le quai. La marge de sécurité s’ajoute à cette durée.

L’actualisation dans l’application redemande une position si le départ vient du GPS. Avec un départ manuel, elle conserve ce choix. Le bouton ↻ du widget fait de même : si le départ vient du GPS, il ouvre une fenêtre invisible le temps d’obtenir une position (15 s au plus), choisit la station la plus proche puis met le widget à jour. Avec un départ manuel, il actualise seulement les horaires, sauf si l’option « ↻ reprend toujours ma position » est activée dans la section Widget. L’application ne demande pas la localisation en arrière-plan : les mises à jour automatiques du widget gardent la station enregistrée. Toucher le titre du widget pour rouvrir l’application. Une station peut être supprimée en ouvrant sa fiche puis en choisissant « Effacer cette station ».

## Alerte et prévisions Android

Sans GPS, choisir la station de départ. Le widget et l’alarme utilisent cette station jusqu’à sa modification. Après un changement de package, choisir à nouveau les stations. Android installe cette version séparément.

Activer « Me prévenir » pour le service sélectionné. Accorder l’autorisation des notifications et, si Android le demande, l’accès « Alarmes et rappels », puis réactiver le bouton au retour. Vérifier la mention « Rappel activé ». Le rappel est ponctuel et s’affiche à la minute du premier embarquement prévu moins le temps de marche et la marge réglable (10 minutes par défaut). Le retrait d’une station annule le rappel. Changer les stations ou les temps recalcule l’heure. Les annonces de retard ne repoussent pas cette heure. Les notifications peuvent être bloquées par les réglages du téléphone, une extinction ou un arrêt forcé.

Le menu Informations contient la politique de confidentialité, les conditions d’utilisation et les liens vers les données et leur licence. L’application consulte le serveur installé sur https://needaname.fr/getmehome/. Voir [le guide Ubuntu](server/README.md) pour l’installation, la gestion des quotas et les essais avant diffusion.

Le direct est facultatif. Pour l’activer, toucher « Activer le direct ». L’app envoie les identifiants des stations de départ et de correspondance au serveur sans la position GPS. La clé PRIM reste sur le serveur. L’ancienne clé locale chiffrée est retirée à l’ouverture. Aucun appel de l’app n’utilise une clé personnelle.

L’app filtre les estimations vieilles de plus de deux minutes. L’association au trajet exige une ligne et une direction concordantes et une heure théorique à 30 secondes près, sans ambiguïté. Seules les prévisions associées aux étapes du trajet sont affichées. Sans correspondance fiable, les horaires restent prévisionnels. Le calcul du risque reporte le retard au départ sur l’arrivée théorique et compare celle-ci au délai minimal de correspondance. Cela reste une estimation. L’itinéraire théorique ne fait pas l’objet d’un recalcul dynamique.

Avec le direct activé, l’app récupère aussi l’info trafic officielle d’IDFM (route serveur v1/traffic, copie commune rafraîchie toutes les 2 minutes, sans envoi de trajet). Elle la rattache au trajet affiché : ligne, stations parcourues, sens des tronçons publiés et créneau. Une perturbation de ligne reste « possible ». Le trajet n’est « interrompu » que si une perturbation bloquante couvre une station de montée ou de descente, ou une section réellement parcourue. Les adaptations d’offre de plusieurs semaines sur toute une ligne sont affichées comme information, car elles figurent en principe dans les horaires prévus. Pour le dernier trajet interrompu, l’app cherche un autre trajet avec les horaires prévus en évitant la section seulement pendant la période annoncée, ou indique qu’aucune alternative fiable n’existe. Une info trafic de plus de 15 minutes est signalée comme ancienne et n’est pas utilisée pour un détour. Sans info trafic, rien n’est présenté comme normal. Avec un rappel actif, une notification signale une interruption ou une perturbation du dernier retour, une seule fois par destination, incident et niveau, même pendant la consultation d’un autre départ. En arrière-plan, l’info trafic n’est relue qu’à la mise à jour horaire et au contrôle 20 minutes avant le rappel.

Lorsque le direct et le rappel sont activés assez tôt, un contrôle supplémentaire est programmé 20 minutes avant le rappel. Un risque identifié ou des informations incomplètes peuvent déclencher une notification anticipée. Il n’y a pas de surveillance permanente en arrière-plan. Un incident survenu après la vérification peut être manqué. Prévoir un train antérieur dès qu’une correspondance est critique.

## Données

[Île-de-France Mobilités, horaires GTFS](https://transport.data.gouv.fr/datasets/reseau-urbain-et-interurbain-dile-de-france-mobilites), [Licence Mobilités](https://wiki.lafabriquedesmobilites.fr/wiki/Licence_Mobilités). Extrait des lignes de métro, RER, Transilien, tramway et Noctilien du [fichier officiel](https://eu.ftp.opendatasoft.com/stif/GTFS/IDFM-gtfs.zip) du 20 décembre 2026 à 16 h 23, heure de Paris. Calendrier fourni jusqu’au 16 janvier 2027, exceptions comprises. Par défaut, Android vérifie le manifeste au lancement puis périodiquement sur réseau non facturé au volume. Le système peut décaler ces tâches. Une nouvelle version de l’extrait (environ 17 Mo, servie sur v2/network.gz ; v1/metro.gz reste le fichier métro de la 1.3.0) est validée avant remplacement. La vérification manuelle est aussi accessible. Si le téléchargement échoue, l’ancien fichier reste en place. L’application masque les horaires hors calendrier.

Les horaires sont prévisionnels. Le direct est conditionné à la couverture et à la disponibilité de PRIM. Pas d’autres bus, de TER ou de navigation à pied. Le moteur recherche le dernier départ en métro, RER, Transilien ou tramway depuis la station sélectionnée jusqu’à la station maison, avec au plus cinq changements. Il applique les durées de correspondance GTFS, y compris entre stations distinctes (Châtelet et Châtelet - Les Halles), sinon cinq minutes entre quais ou une minute sur le même quai, et autorise la marche entre stations à moins de 250 m (2 min + 1 s par mètre). Les stations de même nom à moins de 400 m sont fusionnées. Une fois le dernier départ passé, une recherche vers l’avant donne le prochain trajet possible, Noctilien compris, avec une marche jusqu’à 500 m vers ou depuis un arrêt Noctilien. Les Noctilien déposés par certains exploitants sur le jour suivant avant 6 h sont rattachés à la nuit en cours. Le service précédent reste sélectionné jusqu’à 04 h. Les changements d’heure restent à vérifier sur appareil.

Les coordonnées ne sont ni stockées ni envoyées au serveur. Les identifiants des stations, la distance, la précision, la date de localisation, les durées et les préférences du widget sont enregistrés localement. Le serveur reçoit l’adresse IP réseau au téléchargement. Avec le direct activé, il reçoit aussi les identifiants des stations interrogées. Les clés de signature ne sont pas incluses.

## Développement

Flutter 3.35.7, JDK 21, Android SDK 36. Utiliser flutter pub get puis flutter run sur Android. Pour un bundle Gradle signé, définir GETMEHOME_KEYSTORE avec le chemin absolu du fichier PKCS12 et GETMEHOME_STORE_PASSWORD via un gestionnaire de secrets avant flutter build appbundle --release. Alias upload. Sans clé, la tâche release produit un artefact non signé. Le bundle fourni a été assemblé avec les compilateurs Dart AOT, Java, Kotlin, les outils Android et bundletool, puis signé avec la clé d’import de la version 1.0.0.

Les tests Flutter utilisent un canal de localisation simulé. Le test Java utilise les véritables données embarquées et les dates du fichier de décembre 2026.

```sh
flutter test
mkdir -p build/network
# JSON_JAR pointe vers org.json:json:20240303 pour le test sur JVM.
javac -cp "$JSON_JAR" -d build/network android/app/src/main/java/getmehome/needaname/fr/*.java tool/*.java
java -ea -cp "build/network:$JSON_JAR" getmehome.needaname.fr.NetworkTest
java -ea -cp "build/network:$JSON_JAR" getmehome.needaname.fr.TransitTest
```

Les tests SIRI sont synthétiques. Avant diffusion publique, tester une clé PRIM active, les notifications écran éteint et après redémarrage, puis vérifier sur un téléphone les autorisations, le refus et le choix manuel, la reprise après fermeture, la mise à jour des données, le widget et le passage de minuit.
