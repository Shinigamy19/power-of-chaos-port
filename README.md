# Power of Chaos - port a Godot

Port no oficial a Godot de la trilogía Yu-Gi-Oh! Power of Chaos (Yugi the Destiny, Kaiba
the Revenge y Joey the Passion) para escritorio y Android. Lleva el motor de duelo y la
presentación originales a Godot y lee en tiempo de ejecución los recursos de tus propias
copias de los juegos.

Este repositorio no distribuye datos de los juegos originales: ni ilustraciones de
cartas, ni voces, ni música, ni texto, ni ejecutables. Necesitas tus propias copias de los
juegos para jugar.

## Qué hay en este repositorio

| Ruta | Qué es |
| --- | --- |
| `.` (raíz) | El port principal: lanzador, motor de duelo, duelos LAN, editor de mazos, lista de cartas y pruebas sin interfaz. |
| `android/` | Port nativo de Android: aplicación Kotlin con un núcleo en C++, compilada con Gradle. Su historial comienza el 2026-10-21. |
| `web/` | Port de navegador en TypeScript. |
| `server/` | Retransmisor de salas para crossplay. |
| `godot/` | Un proyecto anterior de Godot para escritorio. |

La raíz es el proyecto jugable. Las cuatro carpetas son proyectos separados que se
conservan como referencia y evidencia de decodificación; cada una tiene su propia
compilación y su propio conjunto de herramientas (Gradle para `android/`, npm para
`web/` y `server/`, y el editor de Godot para `godot/`). No las necesitas para jugar ni
para desarrollar el port de la raíz.

## Requisitos

- Godot 4.7 o posterior (renderizador GL Compatibility).
- Tus propias copias de los juegos Power of Chaos, convertidas a una carpeta de recursos
  local (`PoC Data`). El port lee esos recursos en tiempo de ejecución; nunca forman parte
  de este repositorio.

## Ejecución

1. Coloca la carpeta `PoC Data` convertida junto a este proyecto, o indica al lanzador
   dónde encontrarla.
2. Abre `project.godot` en Godot y ejecuta el proyecto.
3. Elige un juego cuyos recursos estén disponibles.

## Exportación a Android

La compilación de Android incluye la aplicación, no los datos del juego: el lanzador
importa una vez un paquete de contenido (`.pck`) creado a partir de tus recursos
convertidos, y los ajustes y las partidas guardadas viven en el almacenamiento de la
aplicación. `export_presets.cfg` contiene los presets del lanzador de Windows y de la
tablet Android.

## Características

- Un lanzador para los tres juegos, cada uno con su propio tema.
- Duelos con las reglas y la presentación originales, además del editor de mazos, la
  lista de cartas, las repeticiones y las opciones.
- Duelos LAN entre dos instancias sobre ENet, con descubrimiento de sesiones por UDP.
- Ajustes de pantalla: relación de aspecto, límite de FPS, velocidad de simulación y
  juego rápido.
- Interfaz localizada mediante `Assets.pick`; texto de cartas en español mejorado,
  opcional.
- Sincronización opcional con Google Drive para partidas guardadas y repeticiones.
- Ratón en escritorio y controles táctiles en Android.

## Estructura del proyecto

- `autoload/` - servicios globales registrados en `project.godot`: rutas, recursos,
  audio, base de datos de cartas, datos de guardado, ajustes del lanzador, sincronización
  en la nube, flujo de juego, entrada de plataforma, herramientas de depuración y LAN.
- `core/` - pequeños auxiliares compartidos, sin estado de juego.
- `engine/` - el motor de duelo: reglas de juego y las rutinas originales portadas.
- `ui/` - todas las pantallas que ve el jugador: arranque, lanzador, títulos, duelo, LAN,
  editor de mazos y lista de cartas.
- `tests/` - comprobaciones sin interfaz.

`docs/ARCHITECTURE.md` describe las capas, el límite entre escena y motor y el protocolo
LAN.

## Pruebas

Sin interfaz, un script por comprobación, por ejemplo:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
```

`tests/duel_trace.gd` es el oráculo determinista: juega un duelo con semilla fija y
respuestas automáticas, y escribe una huella de la memoria del motor cada pocos
fotogramas. Ejecútalo antes y después de un refactor y compara las dos trazas; si son
iguales, el cambio preservó el comportamiento exacto.

Las pruebas del paquete de Android comprueban un paquete exportado y esperan un argumento
`-- --report=<path>`.

## Legal

Proyecto fan no oficial, sin afiliación ni respaldo de Konami. Yu-Gi-Oh! y Power of Chaos
son marcas registradas de sus respectivos propietarios. Este repositorio no distribuye
datos originales de los juegos: ni ilustraciones, ni voces, ni música, ni texto, ni
ejecutables. Debes poseer los juegos para usar este port.

## Versión

0.1.0-alpha.84

---

# Power of Chaos - Godot port

Unofficial Godot port of the Yu-Gi-Oh! Power of Chaos trilogy (Yugi the Destiny, Kaiba
the Revenge and Joey the Passion) for desktop and Android. It ports the original duel
engine and presentation to Godot and reads the resources of your own copies of the games
at runtime.

This repository distributes no data from the original games: no card artwork, voices,
music, text or executables. You need your own copies of the games to play.

## What is in this repository

| Path | What it is |
| --- | --- |
| `.` (root) | The main port: launcher, duel engine, LAN duels, deck editor, card list and headless tests. |
| `android/` | Native Android port: Kotlin app with a C++ core, built with Gradle. Its history starts on 2026-10-21. |
| `web/` | TypeScript browser port. |
| `server/` | Room relay for crossplay. |
| `godot/` | An earlier Godot desktop project. |

The root is the playable project. The four folders are separate projects kept as
reference and decoding evidence, each with its own build and toolchain (Gradle for
`android/`, npm for `web/` and `server/`, and the Godot editor for `godot/`); you do not
need them to play or develop the root port.

## Requirements

- Godot 4.7 or newer (GL Compatibility renderer).
- Your own copies of the Power of Chaos games, converted to a local resource folder
  (`PoC Data`). The port reads those resources at runtime; they are never part of this
  repository.

## Running

1. Put the converted `PoC Data` folder next to this project, or point the launcher to it.
2. Open `project.godot` in Godot and run the project.
3. Pick a game whose resources are available.

## Android export

The Android build ships the app, not the game data: the launcher imports a content pack
(`.pck`) built from your converted resources once, and settings and saves live in the
app storage. `export_presets.cfg` contains the Windows launcher and Android tablet
presets.

## Features

- One launcher for the three games, each with its own theme.
- Duels with the original rules and presentation, plus the deck editor, card list,
  replays and options.
- LAN duels between two instances over ENet, with UDP session discovery.
- Display settings: aspect, FPS cap, simulation speed and fast play.
- Localized UI through `Assets.pick`; optional improved Spanish card text.
- Optional Google Drive sync for saves and replays.
- Mouse on desktop and touch controls on Android.

## Project layout

- `autoload/` - global services registered in `project.godot`: paths, assets, audio,
  card database, save data, launcher settings, cloud sync, game flow, platform input,
  debug tools and LAN.
- `core/` - small shared helpers with no game state.
- `engine/` - the duel engine: game rules and the ported original routines.
- `ui/` - every screen the player sees: boot, launcher, titles, duel, LAN, deck editor
  and card list.
- `tests/` - headless checks.

`docs/ARCHITECTURE.md` describes the layers, the scene/engine boundary and the LAN
protocol.

## Tests

Headless, one script per check, for example:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
```

`tests/duel_trace.gd` is the deterministic oracle: it plays a seeded duel with
automatic answers and writes a fingerprint of engine memory every few frames. Run it
before and after a refactor and diff the two traces; equal traces mean the change
preserved exact behavior.

The Android bundle tests check an exported package and expect a `-- --report=<path>`
argument.

## Legal

Unofficial fan project, not affiliated with or endorsed by Konami. Yu-Gi-Oh! and Power
of Chaos are trademarks of their respective owners. This repository distributes no
original game data: no artwork, voices, music, text or executables. You must own the
games to use this port.

## Version

0.1.0-alpha.84
