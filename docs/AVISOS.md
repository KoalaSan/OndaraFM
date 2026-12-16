# Componentes de terceros

| Componente | Fuente y licencia |
| --- | --- |
| librtlsdr | [osmocom/rtl-sdr](https://github.com/osmocom/rtl-sdr/tree/797f8143266d983c56d8f35d2d442527529dd8a5), commit `797f8143266d983c56d8f35d2d442527529dd8a5`. El núcleo y los drivers compilados contienen cabeceras GPL-2.0-or-later. Se conserva el código correspondiente. El script aplica una apertura por descriptor autorizada por Android, tiempo límite de lectura y omite el driver FC2580. [Texto GPL 2.0](licenses/GPL-2.0.txt). |
| libusb | [libusb](https://github.com/libusb/libusb/tree/15a7ebb4d426c5ce196684347d2b7cafad862626), v1.0.29. LGPL-2.1-or-later, enlace dinámico. Se incluyen configuración Android, fuente y scripts para recompilar o reemplazar la biblioteca. [Texto LGPL 2.1](licenses/LGPL-2.1.txt). |
| AndroidX, Kotlin y kotlinx.coroutines | Dependencias resueltas en el SBOM. AndroidX, Kotlin y kotlinx.coroutines bajo Apache-2.0 según sus publicaciones. Gradle y JUnit se usan para la compilación y las pruebas. |

Los binarios del controlador se generaron a partir del código correspondiente de `radio/native/upstream` y de `radio/native`. Los textos y cabeceras originales se conservan. Antes de distribuir una release, confirmar la licencia del código nuevo y cumplir las obligaciones de la combinación con dependencias GPL y Apache-2.0. El APK debug se entrega para pruebas.
