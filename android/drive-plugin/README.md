# Drive en Android: plugin de Google Play Services

`android/drive-plugin/` contiene `PocDriveAuth`, un plugin de Godot Android v2 que pide el
permiso `drive.file` con el cliente de autorización de Google Play Services. Es la vía que
Google recomienda para autorizar Drive en Android; `autoload/cloud_sync.gd` lo detecta como
singleton `PocDriveAuth`. Sin el plugin, Android sigue usando las cuentas del teléfono
(AccountManager) y el código de dispositivo como respaldo.

## Compilar el APK con el plugin

1. Godot 4.7 con las plantillas de exportación de Android instaladas.
2. Instalar la plantilla de compilación: menú Proyecto > Instalar plantilla de compilación de
   Android (o `godot --install-android-build-template --export-debug ...`). Queda en
   `android/build/`, que git ignora: no se versiona.
3. `python android/tools/stage_drive_plugin.py` copia el plugin, agrega la dependencia de
   `play-services-auth` y lo registra en el `AndroidManifest.xml` de la plantilla. Es
   idempotente: se puede repetir tras reinstalar la plantilla.
4. Exportar el preset "Android Tablet": con `gradle_build/use_gradle_build=true` compila el
   APK con el plugin.

La keystore no va al repositorio: la firma de release se pasa por entorno o por la línea de
comandos al exportar.

## Google Cloud Console

- Crear un cliente OAuth de tipo **Android** con el paquete `com.shinigamy19.poc` y la
  huella **SHA-1** del certificado que firma el APK. Depuración y release se firman con
  claves distintas: cada una necesita su cliente (o su huella).
- Ese cliente debe vivir en el **mismo proyecto** que los clientes de escritorio y de TV.
  Con `drive.file` la app solo ve los archivos que creó ella misma, y la identidad de la
  app es el proyecto: así la partida pasa entre PC y teléfono.
- En la pantalla de consentimiento: permiso `drive.file` y, mientras esté en modo prueba,
  la cuenta del jugador entre los usuarios de prueba.

Para obtener la huella:

```powershell
keytool -list -v -keystore <keystore> -alias <alias>
```

## Qué solo se puede probar en un teléfono

El selector de cuenta del sistema, la pantalla de consentimiento de Google, la vuelta del
resultado a la app y la sincronización real contra Drive con el token del teléfono. Las
pruebas headless cubren la lógica de reintentos y el formato del token con un puente falso.
