# Power of Chaos - port per Godot

Lingue: [Español](README.md) · [English](README.en.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · **Italiano** · [日本語](README.ja.md) · [Português (Brasil)](README.pt.md)

Port non ufficiale su Godot della trilogia Yu-Gi-Oh! Power of Chaos (Yugi the Destiny, Kaiba the Revenge e Joey the Passion) per desktop e Android. Porta su Godot il motore di duello e la presentazione originali e legge a runtime le risorse delle tue copie dei giochi.

Questo repository non distribuisce dati dei giochi originali: né illustrazioni delle carte, né voci, musica, testo o eseguibili. Per giocare servono le tue copie dei giochi.

## Cosa contiene questo repository

| Percorso | Che cos'è |
| --- | --- |
| `.` (radice) | Il port giocabile: launcher, motore di duello, duelli LAN, editor di mazzi, elenco carte e test headless. |
| `android/` | Port Android nativo: app Kotlin con un nucleo C++, compilata con Gradle. La sua storia inizia il 2026-10-21. |
| `web/` | Port browser in TypeScript, in sviluppo. |
| `server/` | Relay di stanze WebSocket che accoppia due client. |
| `godot/` | Un precedente progetto Godot per desktop. |

La radice è il progetto giocabile. Le quattro cartelle sono progetti separati conservati come riferimento ed evidenza di decodifica; ognuna ha la propria build e il proprio insieme di strumenti (Gradle per `android/`, npm per `web/` e `server/`, l'editor di Godot per `godot/`). Non servono per giocare né per sviluppare il port della radice.

## Requisiti

- Godot 4.7 o successivo (renderer GL Compatibility).
- Le tue copie dei giochi Power of Chaos, convertite in una cartella di risorse locale (`PoC Data`). Il port legge quelle risorse a runtime; non fanno mai parte di questo repository.

## Esecuzione

1. Metti la cartella `PoC Data` convertita accanto a questo progetto, oppure indica al launcher dove si trova.
2. Apri `project.godot` in Godot ed esegui il progetto.
3. Scegli un gioco le cui risorse siano disponibili.

## Esportazione per Android

La build Android contiene l'app, non i dati del gioco: il launcher importa una volta un pacchetto di contenuti (`.pck`) creato dalle tue risorse convertite, e impostazioni e salvataggi vivono nello spazio dell'app. `export_presets.cfg` contiene i preset del launcher Windows e del tablet Android.

## Funzionalità

- Un launcher per i tre giochi, ognuno con il proprio tema.
- Duelli con le regole e la presentazione originali, più editor di mazzi, elenco carte, replay e opzioni.
- Duelli LAN tra due istanze su ENet, con scoperta delle sessioni via UDP; disponibile da ognuno dei tre giochi.
- Impostazioni video: proporzioni, limite FPS, velocità di simulazione e gioco rapido.
- Interfaccia localizzata tramite `Assets.pick` in sette lingue; alcune traduzioni sono ancora in corso. Testo delle carte in spagnolo migliorato, opzionale.
- Overlay opzionali: ogni schermata (duelli, mazzi, elenco carte, risultato, tutorial, LAN) può usare la tua grafica se la metti nella cartella dati locale; il repository non distribuisce nessuna di quelle immagini.
- Sincronizzazione opzionale con Google Drive per salvataggi e replay.
- Mouse su desktop e controlli touch su Android.

## Struttura del progetto

- `autoload/` - servizi globali registrati in `project.godot`: percorsi, aggiornamenti, risorse, audio, database carte, dati di salvataggio, impostazioni del launcher, sincronizzazione cloud, traduzioni delle carte, flusso di gioco, input di piattaforma, debug e LAN.
- `core/` - piccoli helper condivisi, senza stato di gioco.
- `engine/` - il motore di duello: regole di gioco e routine originali portate.
- `ui/` - tutte le schermate che vede il giocatore: avvio, launcher, titoli, duello, LAN, editor di mazzi ed elenco carte.
- `tests/` - controlli headless.

`docs/ARCHITECTURE.md` descrive i livelli, il confine tra scena e motore e il protocollo LAN.

## Test

Headless, uno script per controllo, ad esempio:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` è l'oracolo deterministico: gioca un duello con seed fisso e risposte automatiche, e scrive un'impronta della memoria del motore ogni pochi fotogrammi. Eseguilo prima e dopo un refactor e confronta le due tracce; se sono uguali, il cambiamento ha preservato il comportamento esatto.

I test del pacchetto Android (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) controllano un pacchetto esportato e si aspettano un argomento `-- --report=<path>`.

## Prossimi passi

- Portare i mod di Joey (Marik e altri personaggi).
- Aprire stanze per giocare online a distanza.
- Dare al modo LAN uno stile visivo proprio.

## Licenza

MIT. Chiunque può usare, copiare, modificare e distribuire questo progetto, purché mantenga l'avviso di copyright. Copyright (c) 2026 Shinigamy19. Il testo completo è in [LICENSE](LICENSE).

## Avviso legale

Progetto fan non ufficiale, senza affiliazione né approvazione da Konami. Yu-Gi-Oh! e Power of Chaos sono marchi dei rispettivi proprietari. Questo repository non distribuisce dati originali dei giochi: né illustrazioni, né voci, né musica, né testo, né eseguibili. Devi possedere i giochi per usare questo port.

## Versione

0.1.0-alpha.100
