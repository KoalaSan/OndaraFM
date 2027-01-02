# Actualizaciones seguras de Ondara FM

La versión propuesta en esta rama es **0.4.22 (versionCode 31)**; usa el identificador independiente `es.koalasan.ondarafm`; el paquete de prueba es `es.koalasan.ondarafm.debug`. El paquete legacy `com.buddyapps.ondarafm` queda intacto. Los dos APK públicos anteriores son de depuración: 0.4.17/código 26 y 0.4.18/código 27. Se comprobó su SHA-256 contra los assets de GitHub, su package y firma con `aapt` y `apksigner`: certificados **diferentes** entre versiones. No se puede asumir compatibilidad de actualización entre esas instalaciones. No existe `update.json` en las Releases antiguas.

## Uso

- La comprobación automática consulta exclusivamente `KoalaSan/OndaraFM` en GitHub con HTTPS, sin token. La notificación abre los ajustes internos; nunca un enlace de descarga externo. No descarga APK ni abre el instalador automáticamente.
- Ajustes → Actualizaciones muestra la versión instalada y la disponible, notas de la release, tamaño, progreso de bytes/porcentaje medido, cancelación y reintento. Los avisos de inicio son discretos, sólo en modo normal seguro y con opción de aplazar. La descarga y la instalación se inician voluntariamente. Se exige una Release estable con etiqueta `vX.Y.Z`, `update.json` exacto y APK publicado en la misma release. Se comprueba tamaño, SHA-256, paquete, versión creciente, APK no debuggable y coincidencia de certificados de la instalación actual y el APK. Android confirma la instalación.
- Se bloquea la comprobación, descarga e instalación mientras haya una sesión FM/online (incluso pausada), conexión, escaneo, grabación, servicio activo o modo coche. Una operación interrumpida por cualquiera de esos estados cancela la descarga o cierra el diálogo. Nunca se apaga la radio ni se detiene una grabación para actualizar. La confirmación del instalador es externa: no inicies una nueva sesión de radio mientras esté abierta.
- Si faltan metadatos compatibles, se informa; no se instala un APK legacy ni se cambia a otro servidor. Si la firma difiere, se rechaza la instalación. No se desinstala nada automáticamente.

## Primera versión estable y migración

La publicación anterior se automatizaba con `assembleDebug` en runners desechables. Como sus certificados verificados difieren, se ha elegido una instalación estable independiente que puede coexistir con la antigua. **No desinstalar ni borrar datos**: la versión antigua conserva sus estaciones, grabaciones y preferencias en su almacenamiento privado; la versión nueva empieza con sus propios datos. Desde la antigua se puede exportar emisoras/favoritos en Ajustes → Exportar JSON/CSV y exportar cada WAV deseado desde Grabaciones. Esos archivos son copias externas; la app actual no ofrece una restauración automática de esos formatos y las estaciones deberán reintroducirse si se quieren en la versión nueva. Tras instalar la versión estable, mantener una clave persistente exclusiva, respaldada fuera del repositorio, y versionCode ascendente en futuras versiones.

## Publicación (separada del CI de prueba)

El flujo anterior activado por tags publicaba APK debug; la rama lo sustituye por validación de candidato unsigned, manual y sin permisos de escritura. CI verifica tests, lint, APK debug, AndroidTest compilado y APK release unsigned con ambos drivers nativos. No hay publicación automática ni firma en este flujo. El propietario firma posteriormente con la identidad persistente autorizada; comprobar `apksigner verify` y generar los metadatos:

```sh
python3 tooling/make-update.py ondara-fm-0.4.19.apk \
  --aapt "$ANDROID_HOME/build-tools/36.0.0/aapt" \
  --apksigner "$ANDROID_HOME/build-tools/36.0.0/apksigner" \
  --expected-cert-sha256 "$ONDARA_CERT_SHA256" --output update.json
```

Publicar únicamente el APK de producción ya firmado y `update.json` en la etiqueta estable `v0.4.19` (o la versión realmente compilada, siempre superior). El JSON se genera de manera exacta a partir del APK; no editar manualmente el hash o nombre de asset. No publicar la compilación unsigned, ni una prueba debug. No se utiliza una clave externa ni se guardan secretos en el repositorio.
