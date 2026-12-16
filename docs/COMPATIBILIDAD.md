# Compatibilidad de Ondara FM

| Vía | Evidencia y estado |
| --- | --- |
| FM interna en Vivo X300 | Vivo declara USB OTG y ausencia de FM en su [ficha oficial](https://www.vivo.com/en/products/param/x300). |
| USB RTL2832U | Implementación ARM64 compila en Android API 28 y superiores. Detecta un conjunto limitado de VID/PID y solicita acceso con USB Host. La recepción, desconexión física, sensibilidad, identificación por RDS y latencia necesitan pruebas con un receptor. FC2580 queda fuera de esta compilación. |
| Otros receptores OEM | El adaptador solo ofrece diagnóstico hasta contar con una API documentada, permisos legítimos y un equipo para probarlos. La app LineageOS consultada incluye una lista de permisos privilegiados. |
| Root | Adaptador desactivado. Haría falta un equipo con root preexistente, consentimiento explícito y una ruta de audio documentada antes de validar recepción. |
| Radio en línea | Ocho señales MP3 sobre HTTPS. La disponibilidad depende de los proveedores y de la conexión del teléfono. Se inicia por elección del usuario. |
| Modo coche | Interfaz dentro de Ondara FM, adaptable a pantalla horizontal y vertical, con selector de antena y conexión en línea. Audio por la sesión multimedia del teléfono. |
| Android Auto, Automotive OS y unidades OEM | Sin integración ni compatibilidad verificadas. Android distingue estas plataformas y sus requisitos. Consulta la [guía de Android para coches](https://developer.android.com/training/cars) y la [guía multimedia](https://developer.android.com/training/cars/media). |

## Referencias

Los seis archivos fuente se descargaron con el equivalente en Python de `descargar-referencias.ps1` porque PowerShell no estaba instalado. `references/revisions.json` contiene commits y SHA-256. Los submódulos no se heredan ni se incorporan.

- RFM Radio incluye rutas nativas Qualcomm y referencias a submódulos de codecs en `.gitmodules`. GPL-3.0 como licencia de repositorio.
- RevampedFMRadio tiene ramas específicas por familia y una lista de permisos privilegiados en el commit consultado. Hay cabeceras a revisar por archivo antes de reutilizar.
- LineageOS FMRadio usa JNI para el receptor e incorpora una lista de permisos privilegiados. El detector de GitHub no asigna una licencia global a la referencia.
- dvb-fm-android demuestra una ruta RTL2832U en espacio de usuario y documenta sus librerías. Su licencia declarada es GPL-2.0.
- Now in Android y Compose Samples sirven de referencia de arquitectura y diseño. Licencia Apache-2.0.

Las cuatro aplicaciones de FM y los ejemplos de Android se inspeccionaron como referencias. Los controladores incluidos proceden de los árboles de fuentes identificados en [avisos de licencia](AVISOS.md).
