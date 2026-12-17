# Verificación de Ondara FM

## Cambios de 0.4.18

- Se verifica la solicitud de foco de audio exclusivo para la reproducción de radio.
- El control de volumen queda enlazado a `STREAM_MUSIC` y observa cambios realizados desde el equipo del coche.

## Cambios de 0.4.17

- Se revisa la integración de temas: el marco del coche y la ilustración ya no fuerzan colores morados fijos.
- Se valida la compilación con plataforma Android 36, igual que el entorno de CI.

## Cambios de 0.4.16

- El workflow de CI/release usa únicamente paquetes SDK disponibles en los runners actuales.

## Cambios de 0.4.15

- Compilación y lint del comprobador GitHub; la notificación solo se emite para una versión superior y una vez por etiqueta.
- El workflow de release queda preparado para compilar el controlador nativo, generar el APK y publicar su SHA-256.

## Cambios de 0.4.14

- Se valida que tocar cualquier opción del rail mantiene el modo coche y la orientación horizontal, mostrando la pantalla elegida dentro del dashboard.

## Cambios de 0.4.13

- Se valida que activar de nuevo el modo coche solicita horizontal tanto desde la acción de activar como tras reanudar la actividad.

## Cambios de 0.4.12

- Se valida que salir del modo coche no lo reactiva mientras la orientación sigue en horizontal.
- Se valida la pantalla completa inmersiva del modo coche y la restauración de las barras al volver a la vista normal.

## Cambios de 0.4.11

- Se valida que el título y las seis memorias rápidas quedan en una sola franja visible junto al volumen en horizontal.

## Cambios de 0.4.10

- Se comprueba que las seis memorias y el volumen quedan visibles simultáneamente en el dashboard horizontal, sin desplazamiento vertical.

## Cambios de 0.4.9

- Se incorpora la organización tipo dashboard de la referencia visual, sin inventar estados RDS que el receptor no entregue.

## Cambios de 0.4.8

- El selector de fuente queda en la cabecera horizontal, junto al nombre de la app y antes de salir.

## Cambios de 0.4.7

- Se comprueba que las seis memorias caben en la columna de coche sin scroll horizontal ni vertical.

## Cambios de 0.4.6

- Ajustes expone el selector visual de temas y el auto-scan configurable al encender.

## Cambios de 0.4.5

- Se validan las seis memorias rápidas en una fila horizontal sin scroll.

## Cambios de 0.4.4

- La vista horizontal de coche evita el scroll vertical y ajusta tamaños para pantallas apaisadas.

## Cambios de 0.4.3

- El modo coche fuerza horizontal y libera la orientación al salir, para que el panel de conducción no se muestre en vertical.

## Cambios de 0.4.2

- El modo coche es la vista inicial por defecto en instalaciones nuevas, con tema oscuro rosado y controles grandes; el usuario puede cambiarlo en Ajustes.

## Cambios de 0.4.1

- Se refuerza la composición car-first con cabecera, panel centrado y distribución adaptable a pantallas horizontales y verticales.

## Cambios de 0.4.0

- Se incorporaron fecha local, estado RDS/estéreo no inventado, escala FM rotulada, seis memorias y volumen del sistema al diseño normal y de coche.
- La compilación, lint y pruebas JVM pasan. La validación en 800x480, 1024x600, 1280x720, 200 % de fuente y una unidad de coche real sigue pendiente de esos equipos.

## Cambios de 0.3.0

- La compilación incluye la preferencia persistente de inicio en modo coche y la entrada automática al detectar orientación horizontal.
- La prueba de DataStore cubre la restauración de la preferencia `carOnStart`. La comprobación física de giro horizontal queda pendiente hasta disponer del teléfono desbloqueado.
- El catálogo contiene 53 emisoras del directorio móvil de España FM y la búsqueda local se prueba con el índice de nombres e identificadores. No se afirma que todas las señales externas estén disponibles permanentemente.

## Cambios de 0.3.1

- La pantalla online ya no abre el navegador: las 53 emisoras y el buscador son contenidos locales de Ondara FM.

## Compilación y pruebas de 0.2.0 debug

- Gradle completó el APK, las seis pruebas unitarias, el APK de pruebas instrumentadas y lint con cero errores y ocho advertencias.
- Las ocho direcciones del catálogo entregaron datos `audio/mpeg` por HTTPS. La lista se documenta en [Radio en línea](RADIO-EN-LINEA.md).
- Pasaron las seis pruebas instrumentadas en el Vivo X300. Se verificaron la política de red cifrada, el arranque en reposo, el controlador ARM64, el orden del catálogo online y la restauración de emisoras y ajustes.
- En el móvil, Antena FM quedó seleccionada al abrir. Al elegir En línea, Radio Nacional permaneció en espera. Tras pulsar Reproducir pasó de «Conectando» a «En directo por internet».
- Con los auriculares USB-C conectados, Diagnóstico siguió mostrando que faltaba el sintonizador RTL-SDR. La ficha oficial del Vivo X300 indica que el teléfono carece de receptor FM interno.

El SHA-256 de `ondara-fm-0.2.0-debug.apk` es `46ce84515523d2e2ab37cc463fda0f479de5b6e91e560bc38693996f0e6be20f`. Se comprobaron la firma y el alineamiento ZIP de 16 KiB.

## Compilación y pruebas de 0.1.3 debug

- Gradle completó `:app:assembleDebug`, `:radio:testDebugUnitTest`, `:app:lintDebug` y `:app:assembleDebugAndroidTest`. Pasaron las seis pruebas unitarias. Lint dio cero errores y ocho advertencias.
- En el Vivo X300 pasaron las cinco pruebas instrumentadas con AndroidJUnitRunner. Se comprobó el arranque, la carga del controlador ARM64, el manifiesto sin permiso de internet, la reapertura de Room con favoritos reordenados y la reapertura de DataStore con región, tema, reloj, pantalla encendida y frecuencia guardados.
- Desde Favoritos guardé una frecuencia de prueba con un nombre y una lista. Tras sintonizarla, elegir el reloj de 24 horas, detener el proceso y volver a abrir la app, seguían presentes el favorito, el nombre, la lista, la frecuencia y el formato horario.

El SHA-256 de `ondara-fm-0.1.3-debug.apk` es `a2aa254ac7cc757c85651d3009c54520d3662c60e727507ba6fd8d4a4b1b46e7`. Se verificaron la firma y el alineamiento ZIP de 16 KiB.

## Compilación de 0.1.2 debug

- `:app:assembleDebug` generó el APK local. Se verificaron la firma, el alineamiento ZIP de 16 KiB y la ausencia del permiso `android.permission.INTERNET` en el manifiesto compilado.
- `:radio:testDebugUnitTest` pasó las seis pruebas sobre RDS incompleto, CRC, estabilidad del nombre RDS, prioridad de nombres, pasos regionales y demodulación de un tono FM sintético.
- `:app:lintDebug` terminó con cero errores y ocho advertencias. El informe está en `app/build/reports/lint-results-debug.html`.
- `:app:assembleDebugAndroidTest` generó el APK de pruebas instrumentadas. El entorno de compilación carecía de un dispositivo conectado a ADB para ejecutar `:app:connectedDebugAndroidTest`.

El SHA-256 de `ondara-fm-0.1.2-debug.apk` es `cc9e8f86d686830b5127706d1ac06b8cff5f79a9db835185d341c837ab003a50`.

## Comprobaciones manuales en Vivo X300, Android 17

- La app arrancó en español y abrió el diagnóstico sin sintonizador USB. En el modo coche vertical mostró el reloj y recorrió los extremos del dial europeo en ambos sentidos, de 87,5 a 108,0 MHz y de vuelta a 87,5 MHz.
- La demostración mostró su aviso, metadatos RDS simulados y el estado de búsqueda. Durante DEMO, el diagnóstico siguió indicando que faltaba el USB y la alarma quedó condicionada al receptor real.
- En 0.1.2 se verificaron el arranque y la presentación del icono vectorial de encendido en el equipo.
- En 0.1.2 se giró la pantalla virtual del Vivo a horizontal con el modo coche abierto. El reloj y la frecuencia quedaron a la izquierda y los controles a la derecha. Se comprobó el salto de 87,5 a 108,0 MHz y el regreso a 87,5 MHz con los botones del dial. El modo coche siguió activo al volver a vertical.

Quedan pendientes la recepción y grabación reales, la desconexión física, la denegación del permiso USB, los cambios de zona y horario de verano, el modo avión, la escala de fuente al 200 % y la validación en tablet y vehículo. La matriz de compatibilidad detalla las vías de recepción y las plataformas de coche.
