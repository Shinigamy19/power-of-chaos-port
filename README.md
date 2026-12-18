# Power of Chaos - port a Godot

Idiomas: **Español** · [English](README.en.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [日本語](README.ja.md) · [Português (Brasil)](README.pt.md)

Port no oficial a Godot de la trilogía Yu-Gi-Oh! Power of Chaos (Yugi the Destiny, Kaiba the Revenge y Joey the Passion) para escritorio y Android. Lleva el motor de duelo y la presentación originales a Godot y lee en tiempo de ejecución los recursos de tus propias copias de los juegos.

Este repositorio no distribuye datos de los juegos originales: ni ilustraciones de cartas, ni voces, ni música, ni texto, ni ejecutables. Necesitas tus propias copias de los juegos para jugar.

## Qué hay en este repositorio

| Ruta | Qué es |
| --- | --- |
| `.` (raíz) | El port jugable: lanzador, motor de duelo, duelos LAN, editor de mazos, lista de cartas y pruebas sin interfaz. |
| `android/` | Port nativo de Android: aplicación Kotlin con un núcleo en C++, compilada con Gradle. Su historial comienza el 2026-10-21. |
| `web/` | Port de navegador en TypeScript, en desarrollo. |
| `server/` | Retransmisor de salas WebSocket que empareja dos clientes. |
| `godot/` | Un proyecto anterior de Godot para escritorio. |

La raíz es el proyecto jugable. Las cuatro carpetas son proyectos separados que se conservan como referencia y evidencia de decodificación; cada una tiene su propia compilación y su propio conjunto de herramientas (Gradle para `android/`, npm para `web/` y `server/`, y el editor de Godot para `godot/`). No las necesitas para jugar ni para desarrollar el port de la raíz.

## Requisitos

- Godot 4.7 o posterior (renderizador GL Compatibility).
- Tus propias copias de los juegos Power of Chaos, convertidas a una carpeta de recursos local (`PoC Data`). El port lee esos recursos en tiempo de ejecución; nunca forman parte de este repositorio.

## Ejecución

1. Coloca la carpeta `PoC Data` convertida junto a este proyecto, o indica al lanzador dónde encontrarla.
2. Abre `project.godot` en Godot y ejecuta el proyecto.
3. Elige un juego cuyos recursos estén disponibles.

## Exportación a Android

La compilación de Android incluye la aplicación, no los datos del juego: el lanzador importa una vez un paquete de contenido (`.pck`) creado a partir de tus recursos convertidos, y los ajustes y las partidas guardadas viven en el almacenamiento de la aplicación. `export_presets.cfg` contiene los presets del lanzador de Windows y de la tablet Android.

## Características

- Un lanzador para los tres juegos, cada uno con su propio tema.
- Duelos con las reglas y la presentación originales, además del editor de mazos, la lista de cartas, las repeticiones y las opciones.
- Duelos LAN entre dos instancias sobre ENet, con descubrimiento de sesiones por UDP; disponible desde cualquiera de los tres juegos.
- Ajustes de pantalla: relación de aspecto, límite de FPS, velocidad de simulación y juego rápido.
- Interfaz localizada mediante `Assets.pick` en siete idiomas; algunas traducciones siguen en curso. Texto de cartas en español mejorado, opcional.
- Overlays opcionales: cada pantalla (duelos, mazos, lista de cartas, resultado, tutorial, LAN) puede llevar tu propio arte si lo colocas en la carpeta de datos local; el repositorio no distribuye esas imágenes.
- Sincronización opcional con Google Drive para partidas guardadas y repeticiones.
- Ratón en escritorio y controles táctiles en Android.

## Estructura del proyecto

- `autoload/` - servicios globales registrados en `project.godot`: rutas, actualizaciones, recursos, audio, base de datos de cartas, datos de guardado, ajustes del lanzador, sincronización en la nube, traducción de cartas, flujo de juego, entrada de plataforma, depuración y LAN.
- `core/` - pequeños auxiliares compartidos, sin estado de juego.
- `engine/` - el motor de duelo: reglas de juego y las rutinas originales portadas.
- `ui/` - todas las pantallas que ve el jugador: arranque, lanzador, títulos, duelo, LAN, editor de mazos y lista de cartas.
- `tests/` - comprobaciones sin interfaz.

`docs/ARCHITECTURE.md` describe las capas, el límite entre escena y motor y el protocolo LAN.

## Pruebas

Sin interfaz, un script por comprobación, por ejemplo:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` es el oráculo determinista: juega un duelo con semilla fija y respuestas automáticas, y escribe una huella de la memoria del motor cada pocos fotogramas. Ejecútalo antes y después de un refactor y compara las dos trazas; si son iguales, el cambio preservó el comportamiento exacto.

Las pruebas del paquete de Android (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) comprueban un paquete exportado y esperan un argumento `-- --report=<path>`.

## Próximos pasos

- Traer los mods de Joey (Marik y demás personajes).
- Abrir salas para jugar online a distancia.
- Darle al modo LAN su propio estilo visual.

## Licencia

MIT. Cualquiera puede usar, copiar, modificar y distribuir este proyecto, siempre que conserve el aviso de copyright. Copyright (c) 2026 Shinigamy19. El texto completo está en [LICENSE](LICENSE).

## Aviso legal

Proyecto fan no oficial, sin afiliación ni respaldo de Konami. Yu-Gi-Oh! y Power of Chaos son marcas registradas de sus respectivos propietarios. Este repositorio no distribuye datos originales de los juegos: ni ilustraciones, ni voces, ni música, ni texto, ni ejecutables. Debes poseer los juegos para usar este port.

## Versión

0.1.0-alpha.100
