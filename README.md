# Ondara FM

Radio para Android con recepción por antena como fuente inicial. El APK de desarrollo apunta a un receptor USB RTL2832U en el Vivo X300. Conecta el sintonizador y su antena mediante OTG, abre Ondara FM, pulsa el botón de encendido y acepta el diálogo USB del sistema. La pantalla Diagnóstico indica el estado de la conexión.

En Radio, elige **En línea** y selecciona una emisora para escuchar su señal HTTPS. El catálogo fijo incluye las 53 emisoras del directorio móvil de España FM y un buscador local, sin enviar al usuario a la web. La antena funciona sin internet y la app solo conecta con una emisora online tras una acción de reproducción. **Antena FM** detiene la escucha en línea. El modo coche es la vista inicial predeterminada, fuerza horizontal, ofrece el mismo selector y botones grandes, se activa automáticamente al girar a horizontal y puede desactivarse desde Ajustes.

El proyecto separa interfaz y almacenamiento en `app`, y acceso al receptor, RDS y audio en `radio`. El dial empieza con la región europea y muestra su escala rotulada. El modo coche ofrece controles grandes con orientación vertical u horizontal, fecha real, seis memorias y volumen del sistema. Los datos de DEMO solo existen en la variante debug, están marcados y el modo no emite audio.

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

## Actualizaciones desde GitHub

Las releases oficiales se distribuyen en [KoalaSan/OndaraFM](https://github.com/KoalaSan/OndaraFM/releases). La app comprueba la release estable al abrir en modo normal seguro y periódicamente; si hay una versión verificable, muestra un aviso discreto que permite entrar en Ajustes o aplazar. El panel de Ajustes muestra las versiones, notas oficiales, tamaño, progreso real, cancelación y reintento. Antes de pedir confirmación al instalador de Android, verifica SHA-256, paquete, versión y firma existente. No descarga automáticamente ni interrumpe la radio.

Consulta [ACTUALIZACIONES.md](docs/ACTUALIZACIONES.md) para el flujo de firma estable, protección de la radio y migración desde APK debug anteriores. El mantenedor es Nicolás Rivas (KoalaSan); se conservan las autorías y licencias originales.

## Informes de fallos

Ondara FM registra localmente el último cierre inesperado causado por una excepción JVM/Kotlin no controlada, con tipo, versión, API Android y un máximo de ocho marcos de código filtrados. No guarda mensajes de excepción, causas, nombres de hilos, rutas, emisoras, grabaciones, Logcat ni identificadores personales. El registro queda en preferencias privadas, se ofrece durante un máximo de siete días y puede descartarse. No se envía en segundo plano.

Al volver a abrir la app con la radio detenida y fuera del modo coche, aparece un aviso discreto para revisar, aplazar o descartar el diagnóstico. En **Ajustes → Reportar un problema** puede revisarse también manualmente. El informe puede compartirse como texto o abrir un borrador editable en GitHub; la publicación es decisión del usuario y puede ser pública. La app conserva el manejador normal de Android. Los cierres nativos, ANR y finalizaciones por el sistema no se registran como excepciones de este mecanismo; no se deben confundir con un cierre inesperado confirmado.
