# Power of Chaos - port Godot

Langues : [Español](README.md) · [English](README.en.md) · [Deutsch](README.de.md) · **Français** · [Italiano](README.it.md) · [日本語](README.ja.md) · [Português (Brasil)](README.pt.md)

Port non officiel sur Godot de la trilogie Yu-Gi-Oh! Power of Chaos (Yugi the Destiny, Kaiba the Revenge et Joey the Passion) pour ordinateur de bureau et Android. Il porte le moteur de duel et la présentation d'origine vers Godot et lit à l'exécution les ressources de tes propres copies des jeux.

Ce dépôt ne distribue aucune donnée des jeux d'origine : ni illustrations de cartes, ni voix, ni musique, ni texte, ni exécutables. Tu as besoin de tes propres copies des jeux pour jouer.

## Contenu de ce dépôt

| Chemin | Ce que c'est |
| --- | --- |
| `.` (racine) | Le port jouable : lanceur, moteur de duel, duels LAN, éditeur de decks, liste des cartes et tests sans interface. |
| `android/` | Port Android natif : application Kotlin avec un cœur C++, compilée avec Gradle. Son historique commence le 2026-10-21. |
| `web/` | Port navigateur en TypeScript, en développement. |
| `server/` | Relais de salles WebSocket qui apparie deux clients. |
| `godot/` | Un ancien projet Godot pour bureau. |

La racine est le projet jouable. Les quatre dossiers sont des projets séparés, conservés comme référence et comme preuve de décodage ; chacun a sa propre compilation et sa propre chaîne d'outils (Gradle pour `android/`, npm pour `web/` et `server/`, l'éditeur Godot pour `godot/`). Tu n'en as pas besoin pour jouer ni pour développer le port racine.

## Prérequis

- Godot 4.7 ou plus récent (moteur de rendu GL Compatibility).
- Tes propres copies des jeux Power of Chaos, converties en dossier de ressources local (`PoC Data`). Le port lit ces ressources à l'exécution ; elles ne font jamais partie de ce dépôt.

## Exécution

1. Place le dossier `PoC Data` converti à côté de ce projet, ou indique au lanceur où le trouver.
2. Ouvre `project.godot` dans Godot et lance le projet.
3. Choisis un jeu dont les ressources sont disponibles.

## Export Android

La compilation Android contient l'application, pas les données du jeu : le lanceur importe une fois un paquet de contenu (`.pck`) créé à partir de tes ressources converties, et les réglages et sauvegardes vivent dans le stockage de l'application. `export_presets.cfg` contient les presets du lanceur Windows et de la tablette Android.

## Fonctionnalités

- Un lanceur pour les trois jeux, chacun avec son propre thème.
- Des duels avec les règles et la présentation d'origine, plus l'éditeur de decks, la liste des cartes, les replays et les options.
- Des duels LAN entre deux instances via ENet, avec découverte de sessions en UDP ; disponible depuis chacun des trois jeux.
- Réglages d'affichage : format d'image, limite de FPS, vitesse de simulation et jeu rapide.
- Interface localisée via `Assets.pick` en sept langues ; certaines traductions sont encore en cours. Texte de cartes en espagnol amélioré, en option.
- Overlays optionnels : chaque écran (duels, decks, liste des cartes, résultat, tutoriel, LAN) peut utiliser ta propre illustration placée dans le dossier de données local ; le dépôt ne distribue aucune de ces images.
- Synchronisation Google Drive facultative des sauvegardes et des replays.
- Souris sur ordinateur de bureau et commandes tactiles sur Android.

## Structure du projet

- `autoload/` - services globaux enregistrés dans `project.godot` : chemins, mises à jour, ressources, audio, base de cartes, données de sauvegarde, réglages du lanceur, synchronisation cloud, traductions des cartes, déroulement du jeu, entrée de plateforme, débogage et LAN.
- `core/` - petits utilitaires partagés, sans état de jeu.
- `engine/` - le moteur de duel : règles du jeu et routines d'origine portées.
- `ui/` - tous les écrans que voit le joueur : démarrage, lanceur, titres, duel, LAN, éditeur de decks et liste des cartes.
- `tests/` - vérifications sans interface.

`docs/ARCHITECTURE.md` décrit les couches, la frontière entre scène et moteur et le protocole LAN.

## Tests

Sans interface, un script par vérification, par exemple :

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` est l'oracle déterministe : il joue un duel avec une graine fixe et des réponses automatiques, et écrit une empreinte de la mémoire du moteur toutes les quelques images. Lance-le avant et après un refactor et compare les deux traces ; si elles sont identiques, le changement a préservé le comportement exact.

Les tests du paquet Android (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) vérifient un paquet exporté et attendent un argument `-- --report=<path>`.

## Prochaines étapes

- Amener les mods de Joey (Marik et d'autres personnages).
- Ouvrir des salles pour jouer en ligne à distance.
- Donner au mode LAN son propre style visuel.

## Licence

MIT. Tout le monde peut utiliser, copier, modifier et distribuer ce projet, à condition de conserver la mention de copyright. Copyright (c) 2026 Shinigamy19. Le texte complet se trouve dans [LICENSE](LICENSE).

## Avis légal

Projet de fan non officiel, sans affiliation ni approbation de Konami. Yu-Gi-Oh! et Power of Chaos sont des marques de leurs propriétaires respectifs. Ce dépôt ne distribue aucune donnée d'origine des jeux : ni illustrations, ni voix, ni musique, ni texte, ni exécutables. Tu dois posséder les jeux pour utiliser ce port.

## Version

0.1.0-alpha.100
