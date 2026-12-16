# Radio en línea

[España FM móvil](https://www.espana.fm/mobile/index.php) es un directorio para el navegador. Ondara enlaza al sitio desde la pantalla de radio en línea. Las ocho señales del reproductor nativo se sirven directamente desde los proveedores de emisión.

| Emisoras | Fuente |
| --- | --- |
| Radio Nacional, Radio 3, Radio 5 y Radio Clásica | [RNE Audio](https://www.rtve.es/play/radio/). Señales progresivas servidas por Rndfnk. |
| Cadena SER, LOS40 y Cadena Dial | [Cadena SER](https://cadenaser.com/), [LOS40](https://los40.com/escucha-los40-en-tus-dispositivos/) y [Cadena Dial](https://www.cadenadial.com/). Señales progresivas servidas por StreamTheWorld. |
| Kiss FM | [Kiss FM](https://www.kissfm.es/). Señal servida por su distribuidor Cires21. |

Se verificó que las ocho direcciones HTTPS entregaban `audio/mpeg` y datos del flujo el 16 de diciembre de 2026. Las direcciones utilizadas están en `OnlineRadio.kt`. El modo en línea conserva la última emisora y se limita a la escucha. El escaneo, la grabación y los favoritos FM funcionan con los datos del sintonizador.
