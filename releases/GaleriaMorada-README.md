# Galería Morada v64

Variante con icono morado (verde/dorado) de Galería (Android 13 a 16,
minSdk 33 / targetSdk 36), paquete `com.creepyaea.lggallery`.

Novedades de esta línea:

- Duración de videos de más de una hora como h:mm:ss (1:37:09 en vez
  de 97:09), también en el detalle, y franja de duración verde oscuro
  en vez de negra.
- Sin mensaje de columnas al pellizcar la cuadrícula.
- Favoritos como segunda opción del menú, sin el encabezado "MI ÁLBUM".
- Zoom de fotos hasta 8x, doble toque a 3x.
- Vista previa más clara (2240px) sin tardar mucho en cargar.
- GIF de la cara de sorpresa en los recuadros que tardan en cargar al
  dar scroll.
- Cuadrito de imagen animado en el primer cuadro al inicio de la
  interfaz y GIF nuevo en el primer cuadro dentro de los álbumes.
- Sin refresco automático: los archivos nuevos aparecen al salir y
  volver a la app.

El APK va codificado en base64: [`GaleriaMorada-v64.apk.b64`](GaleriaMorada-v64.apk.b64)

Descarga directa del archivo codificado:
https://raw.githubusercontent.com/creepyaea/GALERIA-LG/main/releases/GaleriaMorada-v64.apk.b64

```sh
base64 -d GaleriaMorada-v64.apk.b64 > GaleriaMorada.apk
```

- Tamaño: 1056178 bytes
- SHA-256: `7a8d99b42e7ab238a1820a69c6381eb7daf54b981557b5485e08cd3eafb21804`
- Compatibilidad: Android 13 (API 33) a Android 16 (API 36).

Ambas variantes (morada y original) comparten el mismo paquete, así que
solo puede estar instalada una a la vez; la segunda reemplaza a la
primera.
