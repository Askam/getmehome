# Dernier Métro

Prototype Flutter hors ligne. Les horaires, perturbations et parcours sont fictifs. Ne pas utiliser pour un vrai déplacement.

<img src="docs/apercu.png" width="320" alt="Retour à Mairie de Montrouge depuis République en mode démo">

## Essayer

Pour lancer la démo depuis les sources, exécuter `flutter pub get` puis `flutter run -d chrome`. Les widgets d’écran d’accueil nécessitent une installation mobile.

À 23 h 30, comparer Retour et À proximité. Le dernier M9 à 00 h 39 rate la correspondance. Pour prendre celui de 00 h 18, partir à 00 h 07 avec six minutes de marche et cinq de marge. Toucher la flèche circulaire pour avancer de cinq minutes, ou lancer la lecture accélérée. Modifier la marge, changer les stations ou simuler une perturbation. Après le dernier départ à pied possible, observer l’alternative de nuit.

La cloche déclenche une alerte dans l’application pendant la simulation. Aucune notification système, géolocalisation, requête réseau de transport ni donnée en temps réel. La station de départ est sélectionnée manuellement. Le calcul choisit les derniers passages compatibles sur un parcours prédéfini par couple de stations. Il ne cherche pas encore toutes les routes du réseau.

## Développement

Flutter 3.35.7 utilisé. Depuis le répertoire contenant pubspec.yaml, avec le SDK de la plateforme visée installé et un appareil ou simulateur disponible, exécuter

```sh
flutter pub get
dart analyze
flutter test
flutter run
```

Pour le navigateur, utiliser flutter run -d chrome. Le calcul se trouve dans lib/plan.dart, l’interface et la transmission des données dans lib/main.dart. Les tests couvrent 48 configurations et une simulation sur écran étroit.

## Widgets natifs à valider sur appareil

- Android avec Android Studio et le SDK Android. Lancer l’app puis ajouter Dernier Métro depuis le sélecteur de widgets du lanceur.
- iPhone avec macOS, Xcode et iOS 17 ou ultérieur. Ouvrir ios/Runner.xcworkspace. Pour un appareil physique, sélectionner l’équipe de signature pour Runner et MetroWidget, adapter les identifiants de bundle et enregistrer le même App Group pour les deux cibles. Remplacer group.fr.retours.dernierMetro dans Shared.entitlements, AppDelegate.swift et MetroWidget.swift si nécessaire. Lancer Runner puis ajouter le widget moyen.
- L’application envoie au widget des instantanés jusqu’à 02 h. Les boutons du widget changent de vue ou avancent localement par pas de cinq minutes, puis la séquence boucle. Une nouvelle simulation dans l’app remplace la séquence. Les actions du widget ne modifient pas l’horloge de l’app.
- Vérifier sur appareil le premier lancement, l’ajout du widget, les boutons app fermée, le changement de station et la transition vers le bus. Les cibles natives n’ont pas été compilées dans l’environnement de création.

