# Guía: emular la app y exportar APKs

Runbook operativo del port Android de *Power of Chaos* (`power-of-chaos-android/`). Todo lo que
sigue está verificado en este equipo salvo lo que se marca explícitamente como referencia.

---

## 0. Camino corto

```powershell
$env:PATH = "C:\Users\erosd\AppData\Local\Android\Sdk\platform-tools;C:\Users\erosd\AppData\Local\Android\Sdk\emulator;" + $env:PATH

# 1) emulador
emulator -avd poc35 -no-snapshot-save -no-boot-anim -gpu swiftshader_indirect

# 2) compilar e instalar
cd "C:\Users\erosd\OneDrive\Documentos\GitHub\Rea-Projects\power-of-chaos-android"
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.reaprojects.poc/.ui.GameSelectActivity

# 3) release para el teléfono
.\gradlew.bat :app:assembleRelease
```

Los packs de cartas **no viajan dentro del APK**: hay que copiarlos al dispositivo una vez (sección 5).

---

## 1. Requisitos

| Componente | Versión / valor | Dónde está declarado |
|---|---|---|
| JDK | 17 | `app/build.gradle.kts` (`sourceCompatibility` / `jvmTarget`) |
| Android SDK | platform 35, compileSdk 35 | `app/build.gradle.kts` |
| minSdk | 26 (Android 8) | `app/build.gradle.kts` |
| targetSdk | 35 | `app/build.gradle.kts` |
| NDK | 27.1.12297006 | `app/build.gradle.kts` (`ndkVersion`) |
| CMake | 3.22.1 | `app/build.gradle.kts` |
| ABIs | `arm64-v8a` + `x86_64` | `abiFilters` (el mismo APK sirve para teléfono y emulador) |
| Paquete | `com.reaprojects.poc` | `namespace` / `applicationId` |

Además, para el pipeline de assets (no para compilar): Python 3 con Pillow y numpy. `ffmpeg` solo
si vas a medir contra capturas del original.

`local.properties` ya apunta al SDK y **no se commitea**:

```properties
sdk.dir=C:\\Users\\erosd\\AppData\\Local\\Android\\Sdk
```

`gradle.properties` fija `org.gradle.jvmargs=-Xmx2560m` porque el host anda justo de RAM. Si el build
falla por memoria, cerrá el emulador antes de compilar.

---

## 2. Rutas en este equipo

| Qué | Ruta |
|---|---|
| SDK | `C:\Users\erosd\AppData\Local\Android\Sdk` |
| `adb.exe` | `...\Sdk\platform-tools\adb.exe` (no está en el PATH) |
| `emulator.exe` | `...\Sdk\emulator\emulator.exe` |
| `apksigner.bat` | `...\Sdk\build-tools\36.1.0\apksigner.bat` |
| AVD | `poc35` (API 35, `google_apis`, `x86_64`) |
| Keystore de release | `C:\Users\erosd\keystores\poc-release.jks` |

La keystore **no está en el repo** y no debe estarlo: sin ella no se pueden publicar actualizaciones
que se instalen encima de la versión ya instalada.

---

## 3. Arrancar el emulador

El AVD `poc35` existe con la imagen `android-35;google_apis;x86_64`. Se creó a mano porque el
`avdmanager` de esta instalación no lee el `package.xml` v4 de las imágenes nuevas, y las imágenes
`playstore` de API 37 entraban en crash-loop.

```powershell
$env:PATH = "C:\Users\erosd\AppData\Local\Android\Sdk\emulator;C:\Users\erosd\AppData\Local\Android\Sdk\platform-tools;" + $env:PATH

Start-Process -FilePath "C:\Users\erosd\AppData\Local\Android\Sdk\emulator\emulator.exe" `
  -ArgumentList "-avd","poc35","-no-snapshot-save","-no-boot-anim","-gpu","swiftshader_indirect" `
  -WindowStyle Minimized

# esperar a que termine de bootear
$deadline = (Get-Date).AddMinutes(4)
do { Start-Sleep -Seconds 4; $b = (adb -s emulator-5554 shell getprop sys.boot_completed 2>$null) } `
while ($b -ne "1" -and (Get-Date) -lt $deadline)
Write-Output "boot=$b"; adb devices
```

**GPU: usar `swiftshader_indirect`.** Con `-gpu host` el `screencap` devuelve el framebuffer tileado
(se repite el último layer compuesto) y con `angle_indirect` el compositor duplica las capas de texto.
Con `swiftshader_indirect` las capturas salen limpias: la última verificación de la pantalla de
victoria midió MAE 5.51 contra el frame real del original.

---

## 4. Compilar e instalar el APK de debug

```powershell
cd "C:\Users\erosd\OneDrive\Documentos\GitHub\Rea-Projects\power-of-chaos-android"
.\gradlew.bat :app:assembleDebug            # ~1-2 min en frío, segundos en caliente
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.reaprojects.poc/.ui.GameSelectActivity
```

`-r` reinstala conservando los datos (los packs de la sección 5 sobreviven). Si el emulador ya tiene
una instalación **firmada con otra clave**, el `install` falla con `INSTALL_FAILED_UPDATE_INCOMPATIBLE`
y hay que desinstalar, lo que **borra los packs**.

Tests unitarios de la app (JVM, sin dispositivo):

```powershell
.\gradlew.bat :app:testDebugUnitTest
# conteo: leer app\build\test-results\testDebugUnitTest\*.xml
```

Tests del núcleo C++ (fuera de Gradle):

```powershell
cmake --build core\build-vs --config Debug --target poc_core_tests
core\build-vs\Debug\poc_core_tests.exe
```

---

## 5. Cargar los packs de cartas

Sin packs la app arranca y la pantalla de selección queda vacía: **los assets de Konami nunca se
commitean ni se empaquetan** (el APK pesa ~2 MB justamente por eso).

### Qué se copia

El bundle que emite el pipeline en `assets-built\<game>\`:

```
<game>/
  manifest.json
  catalog.json
  pools.bin
  player.ydc
  cards/            (arte de cartas + back)
  decks/            (**/*.ydc)
  chrome/           (UI original)
  audio/
```

### Dónde lo lee la app

`PackRepository` prueba dos raíces, en este orden, y se queda con la primera que tenga
`catalog.json` **y** `pools.bin`:

1. `/sdcard/Android/data/com.reaprojects.poc/files/<game>`
2. `/data/user/0/com.reaprojects.poc/files/<game>`

Un juego tiene que estar completo en **una sola** raíz; no se mezclan mitades.

### Método A — almacenamiento interno con `run-as` (recomendado)

Probado con los tres juegos (105 MB yugi, 232 MB joey, 276 MB kaiba).

```powershell
adb push "assets-built\yugi" /data/local/tmp/yugi
adb shell run-as com.reaprojects.poc cp -r /data/local/tmp/yugi files/yugi
adb shell rm -rf /data/local/tmp/yugi

# verificar
adb shell run-as com.reaprojects.poc ls files/yugi
```

`run-as` ya deja el cwd en el directorio privado de la app, por eso `files/yugi` es relativo.

### Método B — almacenamiento externo de la app

También funciona en el API 35 de `poc35` (verificado con un archivo de prueba); en APIs más nuevas
el scoped storage lo bloquea con `Permission denied`.

```powershell
adb push "assets-built\yugi" /sdcard/Android/data/com.reaprojects.poc/files/yugi
```

### Verificación

```powershell
adb shell run-as com.reaprojects.poc ls files
# collection.bin  decks  joey  kaiba  yugi
```

En la app, `GameSelectActivity` debe listar los tres juegos con su arte. Si aparece vacía, el pack
está incompleto o quedó en la raíz equivocada.

> **Trampa:** `adb uninstall` borra `files/` completo. Cambiar entre build debug y release firmado
> exige desinstalar (firmas distintas), así que después hay que volver a copiar los packs.

---

## 6. Ver la app y capturar

```powershell
adb shell screencap -p /sdcard/cap.png
adb pull /sdcard/cap.png "C:\Users\erosd\AppData\Local\Temp\opencode\cap.png"
```

Mapeo de la captura al espacio de diseño 800x600 (el frame es full-bleed, sin letterbox):

```
design_x = screen_x / 3        (2400 / 800)
design_y = screen_y / 1.8      (1080 / 600)
```

Dos advertencias medidas en este AVD:

- **`screenrecord` no sirve para medir**: devuelve un buffer portrait de 1080x2400 con la app
  letterboxeada. Para secuencias en el tiempo, sacá `screencap` a tiempos fijos con un cronómetro.
- Para flujo y textos (no píxeles), `adb shell uiautomator dump` da bounds y descripciones sin
  depender del compositor.

---

## 7. Hooks de depuración (`DuelActivity`)

Las actividades `DuelActivity` y `LanLobbyActivity` son `exported` para poder abrirlas desde `adb`.
Los extras van **con su flag tipado**: `-e` string, `-ei` int, `--ez` boolean.

```powershell
adb shell am start -n com.reaprojects.poc/.ui.DuelActivity -e game yugi
```

| Extra | Tipo | Efecto |
|---|---|---|
| `game` | string | `yugi`, `kaiba` o `joey` |
| `victory_demo` | bool | salta directo a la secuencia de fin de duelo (S22) y contesta el prompt de replay |
| `demo` | bool | autoplay IA vs IA |
| `no_shuffle` | bool | no baraja: la mano inicial son los primeros 5 ids del mazo (reproducible) |
| `ai_level` | int | nivel de la IA |
| `starting_player` | int | 0 = jugador, 1 = IA (quién abre) |
| `full_deck` | bool | mazo completo |
| `lan_role` | string | `host` o `guest` |
| `replay_file` | string | archivo de repetición a reproducir |

Ejemplo: la secuencia de victoria completa, sin jugar un duelo.

```powershell
adb shell am start -n com.reaprojects.poc/.ui.DuelActivity --ez victory_demo true -e game yugi
```

---

## 8. Exportar APK de debug

```powershell
cd "C:\Users\erosd\OneDrive\Documentos\GitHub\Rea-Projects\power-of-chaos-android"
.\gradlew.bat clean :app:assembleDebug
```

Salida: `app\build\outputs\apk\debug\app-debug.apk` (~2 MB, firmada con la debug keystore).
Es la que se usa para emulador y pruebas; no se distribuye.

---

## 9. Exportar APK de release firmada

```powershell
cd "C:\Users\erosd\OneDrive\Documentos\GitHub\Rea-Projects\power-of-chaos-android"
.\gradlew.bat :app:assembleRelease
```

Salida: `app\build\outputs\apk\release\app-release-unsigned.apk`. Firmar:

```powershell
$as = "C:\Users\erosd\AppData\Local\Android\Sdk\build-tools\36.1.0\apksigner.bat"
cd app\build\outputs\apk\release
& $as sign --ks "C:\Users\erosd\keystores\poc-release.jks" `
           --ks-pass pass:$KEYSTORE_PASS --key-pass pass:$KEYSTORE_PASS `
           --out app-release-signed.apk app-release-unsigned.apk
& $as verify --print-certs app-release-signed.apk
```

Verificación esperada (la huella del certificado tiene que ser siempre la misma; si cambia, la
actualización no se instala encima):

```
Signer #1 certificate DN: CN=PoC, OU=PoC, O=PoC, L=Unknown, ST=Unknown, C=AR
Signer #1 certificate SHA-256 digest: dd2fd2c80e42ff9b65792d664d124c39bbb8ae72a3985459481be06a20322642
```

Notas:

- `release` tiene `isMinifyEnabled = false`: **el código es idéntico al de debug** (cambia la firma y
  que no es debuggable). Si se activa R8, hay que volver a verificar en dispositivo.
- `versionCode = 1` / `versionName = "0.1.0"`. Para publicar una versión nueva, subí el `versionCode`
  en `app/build.gradle.kts`; con el mismo valor `adb install -r` igual pisa la instalación previa.
- El directorio `release/` se limpia en cada `assembleRelease`: **volvé a firmar cada vez**. Si
  `apksigner` dice que el `.apk` no existe, se regeneró el unsigned y falta el paso de firma.

---

## 10. Instalar en el teléfono

Con el teléfono conectado por USB y depuración activada:

```powershell
adb install -r app\build\outputs\apk\release\app-release-signed.apk
# o, sin cable: copiar el .apk y abrirlo con "orígenes desconocidos" habilitado
```

Los packs también hay que copiarlos en el teléfono (sección 5). En un dispositivo `arm64-v8a` el
mismo APK funciona: el build incluye `x86_64` y `arm64-v8a`.

---

## 11. Problemas frecuentes

| Síntoma | Causa | Solución |
|---|---|---|
| `device 'emulator-5554' not found` | el emulador no está corriendo o está `offline` | relanzarlo y esperar `sys.boot_completed` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | firma distinta a la instalada | `adb uninstall com.reaprojects.poc` (borra packs) y reinstalar |
| La app abre sin juegos | faltan packs, o están partidos entre las dos raíces | copiar el bundle completo en una sola raíz |
| `screencap` tileado / texto duplicado | GPU del emulador | arrancar con `-gpu swiftshader_indirect` |
| `screenrecord` sale vertical | comportamiento de este AVD | usar `screencap` a tiempos fijos |
| `BUILD FAILED` por memoria | host con poca RAM + emulador | cerrar el emulador, o bajar `-Xmx` en `gradle.properties` |
| El APK pesa 2 MB y "no trae cartas" | es lo esperado | los packs se copian aparte (sección 5) |
| `apksigner` no encuentra el `.apk` | `assembleRelease` limpió `release/` | firmar de nuevo el `app-release-unsigned.apk` recién generado |
