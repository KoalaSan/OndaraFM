# Ondara FM

Radio para Android con recepción por antena como fuente inicial. El APK de desarrollo apunta a un receptor USB RTL2832U en el Vivo X300. Conecta el sintonizador y su antena mediante OTG, abre Ondara FM, pulsa el botón de encendido y acepta el diálogo USB del sistema. La pantalla Diagnóstico indica el estado de la conexión.

En Radio, elige **En línea** y selecciona una emisora para escuchar su señal HTTPS. El catálogo incluye las 53 emisoras del directorio móvil de España FM y un buscador local. La antena funciona sin internet y la app solo conecta con una emisora online tras una acción de reproducción. **Antena FM** detiene la escucha en línea. El modo coche ofrece el mismo selector y botones grandes en horizontal y vertical, se activa automáticamente al girar a horizontal y puede configurarse para abrirse siempre desde Ajustes. El acceso a [España FM](https://www.espana.fm/mobile/index.php) abre el directorio para consultar emisoras nuevas desde la pantalla normal.

El proyecto separa interfaz y almacenamiento en `app`, y acceso al receptor, RDS y audio en `radio`. El dial empieza con la región europea. Modo coche ofrece controles grandes con orientación vertical u horizontal. Los datos de DEMO solo existen en la variante debug, están marcados y el modo no emite audio.

Puedes añadir una frecuencia a favoritos desde Emisoras o Favoritos, con nombre y lista opcionales. En el menú de cada tarjeta puedes cambiar su orden o quitarla de favoritos. El teléfono conserva las emisoras, los ajustes de pantalla y la última frecuencia al cerrar la app.

## Compilación

JDK 17, Android SDK 37 y NDK r29. Configura `sdk.dir` en `local.properties` o usa `ANDROID_HOME`. Los controladores se compilan desde el código fuente incluido:

```sh
ndk="$ANDROID_HOME/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64"
CC="$ndk/bin/clang" radio/native/build.sh radio/native/upstream "$ndk/sysroot" arm64-v8a
./gradlew :app:assembleDebug :radio:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:writeRuntimeComponents
python3 tooling/make-sbom.py
```

En Buddy se usaron Clang ARM64 de Alpine y el sysroot y la biblioteca de funciones integradas de Android NDK r29. Para Gradle se usaron Java 17 y AAPT2 ARM64. El APK base está en `app/build/outputs/apk/debug/app-debug.apk`. Para emulador x86_64, ejecuta también el script nativo con `x86_64`. Las pruebas instrumentadas requieren un dispositivo o emulador y se ejecutan con `./gradlew :app:connectedDebugAndroidTest`.

Consulta [los resultados de pruebas](docs/PRUEBAS.md), [las fuentes online](docs/RADIO-EN-LINEA.md), [el inventario CycloneDX](docs/ondara-fm.cdx.json), [la compatibilidad](docs/COMPATIBILIDAD.md), [los avisos de licencia](docs/AVISOS.md) y [el registro de cambios](CHANGELOG.md).
