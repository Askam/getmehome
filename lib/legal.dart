part of 'main.dart';

const legalPages = <String, List<String>>{
  'privacy': [
    'Confidentialité',
    r'''GetMeHome (Dernier Métro) fonctionne sans compte. needaname est responsable des traitements décrits ici. Pour toute question ou demande concernant tes données, écris à contact@needaname.fr.

## Sur ton téléphone

Le trajet est calculé localement. Les stations et les noms de favoris choisis, les durées, l’état du widget, les choix de synchronisation et de direct restent dans le stockage privé de l’application. Les détails d’un rappel sont conservés jusqu’à son déclenchement ou son annulation. Le widget et les notifications peuvent montrer tes stations à une personne qui voit ton écran.

En choisissant la localisation, tu autorises la recherche ponctuelle de la station la plus proche. La position GPS reste en mémoire le temps du calcul. L’application ne conserve pas les coordonnées et ne demande pas de localisation en arrière-plan. Elle mémorise la station trouvée, la distance, la précision et la date jusqu’au prochain choix. Tu peux choisir un départ manuel, retirer la permission dans Android et effacer chaque station dans son sélecteur. Effacer les données de l’app supprime les réglages locaux.

## Ce qui circule sur le réseau

Pour actualiser les horaires, l’app contacte needaname.fr en HTTPS sans indiquer tes stations. La synchronisation automatique utilise les réseaux non facturés au volume selon Android et se désactive dans l’app. Tu peux aussi déclencher une vérification manuelle.

Le direct est facultatif et désactivé au départ. Si tu l’actives, l’app peut envoyer séparément à needaname.fr les identifiants des stations de départ et de correspondance lors des actualisations, y compris depuis le widget et lors du contrôle avant un rappel. Ces requêtes peuvent révéler une partie de ton déplacement. La station maison n’est pas envoyée comme destination. Couper le direct arrête les nouvelles consultations. Le serveur interroge Île-de-France Mobilités avec sa propre clé et son adresse réseau, sans transmettre ton adresse IP.

## Finalités et conservation

Les fonctions demandées et la fourniture des horaires reposent sur l’exécution du service. La localisation et les consultations facultatives du direct reposent sur ton choix et ton consentement, révocables pour l’avenir. La prévention des abus repose sur notre intérêt légitime à protéger le service. Aucun identifiant publicitaire, outil de mesure d’audience ou profil commercial n’est utilisé par GetMeHome.

Le serveur reçoit l’adresse IP nécessaire à la connexion. Le service utilise une empreinte temporaire de l’adresse pour limiter le débit par minute, sans journaliser les trajets. Les compteurs sont retirés après expiration au prochain nettoyage. Le cache de passages est commun par station, valable au plus 55 secondes. Les compteurs du quota fournisseur ne contiennent ni adresse IP ni station. Les données de trafic du téléphone sont temporaires. L’info trafic officielle est une copie commune à tous les utilisateurs, rafraîchie au plus toutes les 2 minutes. Le téléphone la demande sans transmettre ni trajet ni station. Aucune adresse précise de domicile n’est demandée.

L’hébergement est assuré par OVH pour needaname. Les accès techniques sont réservés aux personnes chargées du fonctionnement et de la sécurité. Les pages externes, dont celles de PRIM, appliquent leurs propres politiques lorsque tu les ouvres.

## Tes droits

Tu peux demander accès, rectification, effacement, limitation ou portabilité selon les conditions applicables, et t’opposer aux traitements fondés sur l’intérêt légitime. Contacte contact@needaname.fr. Les données conservées uniquement sur le téléphone ne sont pas accessibles à needaname. Tu peux également adresser une réclamation à la CNIL sur www.cnil.fr.''',
  ],
  'terms': [
    'Conditions d’utilisation',
    r'''GetMeHome, affiché sous le nom Dernier Métro, est un service indépendant de needaname pour préparer un retour en métro en Île-de-France. Il n’est ni édité ni garanti par Île-de-France Mobilités ou la RATP. L’accès à l’application ne nécessite pas de compte. Les frais éventuels de connexion dépendent de ton opérateur.

## Ce que le calcul couvre

Choisis une station de départ et une destination. Le calcul recherche le dernier trajet théorique en métro, RER, Transilien ou tramway entre ces deux stations, avec au plus cinq changements, y compris à pied entre stations voisines. Une fois ce départ passé, il propose le prochain trajet possible, bus de nuit Noctilien compris, avec au besoin une fin à pied jusqu’à 500 m. Il ne couvre ni les autres bus, ni les TER, ni la navigation à pied. Après minuit, le service de la veille reste sélectionné jusqu’à 4 h, heure de Paris.

Vérifie le départ affiché si tu as changé de lieu. Le temps de marche est une estimation modifiable qui ne tient pas compte de tous les obstacles, accès fermés ou besoins d’accessibilité. Une marge de dix minutes est proposée par défaut.

## Horaires, trafic et rappels

Les horaires prévus peuvent changer. Le direct ne couvre pas tous les passages. Quand une prévision peut être associée à un départ, elle complète l’horaire prévu. Une correspondance signalée à risque mérite un départ plus tôt. Quand une perturbation officielle bloque le trajet, un autre trajet peut être proposé avec les horaires prévus, sans garantie qu’il soit praticable. En cas d’incertitude, vérifie les informations du transporteur.

Le rappel est ponctuel. Son fonctionnement dépend notamment des autorisations, de l’heure du téléphone et des restrictions Android. Si le direct est activé suffisamment tôt, une vérification peut avoir lieu vingt minutes avant le rappel. Aucun suivi continu ni aucune arrivée à domicile ne sont garantis. Le service peut être indisponible pour maintenance ou faute de données ou de quota.

## Utilisation et droits

L’usage du service doit rester licite. Les tentatives de contourner les limites de requêtes ou de compromettre le service sont interdites. Les données de mobilité conservent leur licence propre. Ces conditions ne restreignent ni les droits accordés par cette licence, ni les droits impératifs des utilisateurs. Les évolutions importantes des présentes conditions seront indiquées dans l’application. Le droit français s’applique sous réserve des protections impératives applicables.

Pour signaler une erreur, indique la date, la ligne et la station à contact@needaname.fr. Évite de transmettre des coordonnées GPS ou des informations personnelles inutiles.''',
  ],
  'sources': [
    'Sources et licences',
    r'''GetMeHome contient des informations issues des horaires prévus GTFS et des prochains passages et des perturbations d’Île-de-France Mobilités, sous Licence Mobilités de février 2021. Les données demeurent la propriété de leurs producteurs. Cette application est indépendante.

## Horaires prévus

L’extrait porte sur le métro, le RER, le Transilien, le tramway et les bus de nuit Noctilien franciliens. Le serveur sélectionne ces lignes, les courses, les arrêts, les correspondances et les jours de circulation dans le fichier régional. La date de publication du fichier utilisé figure dans l’application. L’extrait et la méthode de transformation sont accessibles gratuitement ci-dessous sous Licence Mobilités.

## Info trafic

Les perturbations officielles d’Île-de-France Mobilités sont rattachées au trajet sur l’appareil : ligne, stations, sens et horaire. Un trajet est signalé interrompu seulement si une perturbation bloquante couvre une station ou une section utilisée pendant le créneau. Sans info trafic récente, rien n’est présenté comme normal.

## Prochains passages

Les informations PRIM, lorsqu’elles sont disponibles, sont filtrées par ligne et associées au trajet sur l’appareil. Les écarts, l’heure conseillée, le risque de correspondance et les temps de marche sont calculés par GetMeHome. Ils ne constituent pas une consigne du transporteur.

Pour signaler une anomalie, écris à contact@needaname.fr avec la station, la ligne, le sens et l’heure concernés.''',
  ],
};
