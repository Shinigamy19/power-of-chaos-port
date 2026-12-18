# Power of Chaos - Godot-Port

Sprachen: [Español](README.md) · [English](README.en.md) · **Deutsch** · [Français](README.fr.md) · [Italiano](README.it.md) · [日本語](README.ja.md) · [Português (Brasil)](README.pt.md)

Inoffizieller Godot-Port der Yu-Gi-Oh!-Trilogie Power of Chaos (Yugi the Destiny, Kaiba the Revenge und Joey the Passion) für Desktop und Android. Er bringt die ursprüngliche Duel-Engine und Präsentation nach Godot und liest zur Laufzeit die Ressourcen deiner eigenen Spielkopien.

Dieses Repository verteilt keine Daten der Originalspiele: weder Kartenbilder noch Stimmen, Musik, Text oder ausführbare Dateien. Du brauchst eigene Kopien der Spiele, um zu spielen.

## Was dieses Repository enthält

| Pfad | Was es ist |
| --- | --- |
| `.` (Wurzel) | Der spielbare Port: Launcher, Duel-Engine, LAN-Duelle, Deck-Editor, Kartenliste und Headless-Tests. |
| `android/` | Nativer Android-Port: Kotlin-App mit C++-Kern, gebaut mit Gradle. Seine Historie beginnt am 2026-10-21. |
| `web/` | Browser-Port in TypeScript, in Entwicklung. |
| `server/` | WebSocket-Raum-Relay, das zwei Clients paart. |
| `godot/` | Ein früheres Godot-Desktop-Projekt. |

Die Wurzel ist das spielbare Projekt. Die vier Ordner sind separate Projekte, die als Referenz und als Beleg für die Dekodierung erhalten bleiben; jedes hat seinen eigenen Build und seinen eigenen Werkzeugsatz (Gradle für `android/`, npm für `web/` und `server/`, der Godot-Editor für `godot/`). Für das Spielen oder die Entwicklung des Wurzel-Ports brauchst du sie nicht.

## Voraussetzungen

- Godot 4.7 oder neuer (GL-Compatibility-Renderer).
- Deine eigenen Kopien der Power-of-Chaos-Spiele, konvertiert in einen lokalen Ressourcenordner (`PoC Data`). Der Port liest diese Ressourcen zur Laufzeit; sie sind nie Teil dieses Repositorys.

## Ausführen

1. Lege den konvertierten Ordner `PoC Data` neben dieses Projekt oder zeige dem Launcher, wo er liegt.
2. Öffne `project.godot` in Godot und starte das Projekt.
3. Wähle ein Spiel, dessen Ressourcen verfügbar sind.

## Android-Export

Der Android-Build enthält die App, nicht die Spieldaten: Der Launcher importiert einmalig ein Inhalts-Paket (`.pck`), das aus deinen konvertierten Ressourcen erstellt wurde; Einstellungen und Spielstände liegen im App-Speicher. `export_presets.cfg` enthält die Presets für den Windows-Launcher und das Android-Tablet.

## Funktionen

- Ein Launcher für die drei Spiele, jedes mit eigenem Theme.
- Duelle mit den Originalregeln und der Originalpräsentation, dazu Deck-Editor, Kartenliste, Replays und Optionen.
- LAN-Duelle zwischen zwei Instanzen über ENet, mit UDP-Sitzungserkennung; aus jedem der drei Spiele verfügbar.
- Anzeige-Einstellungen: Seitenverhältnis, FPS-Limit, Simulationsgeschwindigkeit und Schnellspiel.
- Lokalisierte Oberfläche über `Assets.pick` in sieben Sprachen; einige Übersetzungen sind noch in Arbeit. Optional verbesserter spanischer Kartentext.
- Optionale Overlays: Jede Ansicht (Duelle, Decks, Kartenliste, Ergebnis, Tutorial, LAN) kann eigene Grafik nutzen, wenn du sie in den lokalen Datenordner legst; das Repository verteilt keine dieser Bilder.
- Optionale Google-Drive-Synchronisierung für Spielstände und Replays.
- Maus am Desktop und Touch-Steuerung unter Android.

## Projektstruktur

- `autoload/` - globale Dienste, in `project.godot` registriert: Pfade, Updates, Ressourcen, Audio, Kartendatenbank, Speicherdaten, Launcher-Einstellungen, Cloud-Sync, Kartenübersetzungen, Spielfluss, Plattform-Eingabe, Debug und LAN.
- `core/` - kleine gemeinsame Helfer ohne Spielzustand.
- `engine/` - die Duel-Engine: Spielregeln und die portierten Originalroutinen.
- `ui/` - alle Bildschirme, die der Spieler sieht: Boot, Launcher, Titel, Duel, LAN, Deck-Editor und Kartenliste.
- `tests/` - Headless-Prüfungen.

`docs/ARCHITECTURE.md` beschreibt die Schichten, die Grenze zwischen Szene und Engine und das LAN-Protokoll.

## Tests

Headless, ein Skript pro Prüfung, zum Beispiel:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` ist das deterministische Orakel: Es spielt ein Duel mit festem Seed und automatischen Antworten und schreibt alle paar Frames einen Fingerabdruck des Engine-Speichers. Führe es vor und nach einem Refactor aus und vergleiche die beiden Traces; sind sie gleich, hat die Änderung das exakte Verhalten bewahrt.

Die Tests des Android-Pakets (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) prüfen ein exportiertes Paket und erwarten ein Argument `-- --report=<path>`.

## Nächste Schritte

- Die Joey-Mods bringen (Marik und weitere Charaktere).
- Räume für Online-Spiele über die Ferne öffnen.
- Den LAN-Modus mit einem eigenen visuellen Stil gestalten.

## Lizenz

MIT. Jeder darf dieses Projekt nutzen, kopieren, verändern und weitergeben, solange der Copyright-Hinweis erhalten bleibt. Copyright (c) 2026 Shinigamy19. Der vollständige Text steht in [LICENSE](LICENSE).

## Rechtlicher Hinweis

Inoffizielles Fan-Projekt, weder mit Konami verbunden noch von Konami unterstützt. Yu-Gi-Oh! und Power of Chaos sind Marken ihrer jeweiligen Inhaber. Dieses Repository verteilt keine Originaldaten der Spiele: keine Bilder, Stimmen, Musik, Texte oder ausführbaren Dateien. Du musst die Spiele besitzen, um diesen Port zu nutzen.

## Version

0.1.0-alpha.100
