# Registro de cambios

## 0.4.22

- Ajustes Material 3: identidad, versión, mantenedor y acceso a los avisos originales.
- Aviso de nueva versión al abrir en modo normal y seguro, con opción de aplazar.
- Panel OTA: versión instalada/disponible, notas oficiales, tamaño, progreso en bytes y porcentaje real; cancelar, reintentar y verificar antes de solicitar instalación.
- Conserva las restricciones durante uso de radio, grabación, conexiones, operaciones y modo coche; descarga e instalación siempre voluntarias. No cambia el motor FM ni los datos existentes.

## 0.4.21

- Captura local de cierres inesperados JVM/Kotlin con datos técnicos filtrados y retención máxima de siete días.
- Aviso al volver a abrir la app fuera del modo coche y con la radio detenida; permite revisar, aplazar o descartar el diagnóstico.
- En Ajustes se puede revisar un informe, compartirlo o abrir un borrador de GitHub. No se envían datos automáticamente.
- Se mantiene la configuración de radio, los permisos, el identificador de instalación y el sistema de actualizaciones.
- Verificación automatizada: pruebas unitarias y de recuperación de informes en un emulador Android 15 (API 35).

## 0.4.18 debug

- El modo radio solicita foco de audio exclusivo para evitar que la música de otras aplicaciones se mezcle durante la escucha.
- El control de volumen observa el volumen multimedia del sistema para reflejar los mandos físicos del equipo del coche.

## 0.4.17 debug

- El fondo del modo coche y la ilustración de señal usan los colores del tema activo, incluidos colores dinámicos y alto contraste.
- CI y releases usan Android API 36, disponible en los runners de GitHub, manteniendo `targetSdk 36`.

## 0.4.16 debug

- Corregido el workflow de GitHub Actions para usar `platform-tools` y evitar el paquete SDK obsoleto `tools`.

## 0.4.15 debug

- Añadido comprobador de releases de `KoalaSan/OndaraFM`, notificación diaria no duplicada y acceso manual desde Ajustes.
- GitHub Actions publica automáticamente el APK y su SHA-256 al crear una etiqueta `vX.Y.Z`.

## 0.4.14 debug

- El rail de opciones del modo coche ya no abandona el modo horizontal: Favoritos, Emisoras, Ajustes, Diagnóstico y Grabaciones se abren dentro del mismo marco de coche.

## 0.4.13 debug

- Reforzada la entrada al modo coche para solicitar horizontal inmediatamente y repetir la petición tras volver del fondo.

## 0.4.12 debug

- Corregida la salida del modo coche al permanecer momentáneamente en horizontal; ahora el botón de salida no se reactiva solo.
- El modo coche oculta las barras del sistema y queda en pantalla completa, mostrando las barras temporalmente si se desliza desde el borde.

## 0.4.11 debug

- Las memorias rápidas compactas comparten línea con su título para asegurar que las seis tarjetas se mantengan visibles en el dashboard del coche.

## 0.4.10 debug

- El dashboard horizontal agrupa las seis memorias y el volumen en una franja inferior visible, evitando que queden fuera de pantalla.

## 0.4.9 debug

- El modo coche adopta una composición de dashboard: rail lateral navegable, cabecera de fuente, panel central, controles agrupados y memorias rápidas.

## 0.4.8 debug

- Antena FM y En línea suben a la cabecera del modo coche horizontal para aprovechar mejor la altura disponible.

## 0.4.7 debug

- Las memorias rápidas usan tarjetas compactas en horizontal para que las seis sean visibles sin desplazamiento.

## 0.4.6 debug

- Ajustes muestra los temas con muestras de color y añade el auto-scan opcional al encender la radio; se ejecuta una sola vez por activación.

## 0.4.5 debug

- Las seis memorias rápidas se muestran en una única fila en horizontal para evitar cualquier desplazamiento adicional.

## 0.4.4 debug

- En horizontal, el modo coche usa una composición compacta sin desplazamiento vertical: panel, controles y seis memorias quedan visibles en la misma pantalla.

## 0.4.3 debug

- El modo coche bloquea la actividad en orientación horizontal mientras está activo; al salir, el móvil recupera la orientación normal.

## 0.4.2 debug

- El coche pasa a ser la experiencia predeterminada: arranca con controles grandes, se mantiene la activación automática al girar y la opción se puede desactivar desde Ajustes.
- La identidad visual principal usa negro y rosa para mejorar lectura nocturna sin distraer durante la conducción; la vista móvil conserva el contenido como versión secundaria.

## 0.4.1 debug

- El modo coche prioriza una composición oscura y legible: cabecera de fuente, reloj y fecha centrados, estado agrupado, escala FM visible y controles grandes en horizontal o vertical.

## 0.4.0 debug

- El diseño de radio y coche incorpora fecha real junto al reloj, estado RDS/estéreo cuando el receptor lo entrega y escala FM rotulada con marcador exacto.
- El modo coche muestra seis memorias persistentes y un control de volumen del sistema, además de silencio y búsqueda anterior/siguiente.

## 0.3.1 debug

- El catálogo online queda completamente dentro de la aplicación: se elimina el enlace que llevaba al navegador y se mantiene el buscador local.

## 0.3.0 debug

- El modo coche se activa automáticamente al girar la app a horizontal.
- Ajuste persistente **Abrir siempre en modo coche** para iniciar cada sesión con controles grandes, también en vertical.
- El catálogo en línea incorpora las 53 emisoras publicadas por España FM en su directorio móvil y permite filtrarlas con un buscador local.

## 0.2.0 debug

- Fuente **En línea** con ocho emisoras españolas por HTTPS y un enlace al directorio móvil de España FM. Antena FM sigue siendo la fuente inicial.
- Selector de fuente, reloj, nombre de la emisora y controles grandes comunes a las dos fuentes en modo coche. El navegador se abre desde la vista normal.
- La última emisora online se conserva por separado de la frecuencia de FM. El servicio multimedia usa una sola fuente de audio a la vez.

## 0.1.3 debug

- Emisoras y Favoritos permiten guardar una frecuencia directamente con nombre y lista opcionales, incluso con la radio apagada.
- Las tarjetas de emisoras priorizan nombre, frecuencia y sintonización. Ajustes reúne las opciones del dial, pantalla, apagado y exportación en grupos.
- La aplicación termina de restaurar la región y última frecuencia antes de aceptar cambios de sintonización o iniciar el receptor.

## 0.1.2 debug

- El botón de encendido y apagado usa iconos vectoriales visibles en el Vivo X300.

## 0.1.1 debug

- El diagnóstico y la disponibilidad de alarmas se basan en el receptor USB real también durante la demostración.

## 0.1.0 debug

- Pantallas de radio, emisoras, historial, favoritos, ajustes, diagnóstico y grabaciones en español e inglés.
- Receptor USB RTL2832U experimental, demodulación WBFM, PCM con deénfasis regional y decodificación RDS.
- Modo coche con reloj y controles grandes. Integración con sesión multimedia y rutas de audio del sistema.
- Favoritos, listas y nombres manuales persistentes. Exportación JSON, CSV y WAV mediante el selector del sistema.
- Temporizador, alarma condicionada al receptor USB y al permiso de alarmas exactas, y widget de reloj.
- Modo DEMO de desarrollo y pruebas automatizadas.
