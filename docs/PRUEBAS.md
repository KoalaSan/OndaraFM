# Verificación de Ondara FM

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

Quedan pendientes la recepción y grabación reales, la desconexión física, la denegación del permiso USB, las pruebas con proceso detenido, los cambios de zona y horario de verano, el modo avión, la escala de fuente al 200 % y la validación en horizontal, tablet y vehículo. La matriz de compatibilidad detalla las vías de recepción y las plataformas de coche.
