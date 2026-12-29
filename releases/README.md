# APK v44

El conector de GitHub de Muse solo sube archivos de texto y no
permite crear Releases con binarios, así que el APK va codificado
en base64: [`Galeria-v44.apk.b64`](Galeria-v44.apk.b64)

Descarga directa del archivo codificado:
https://raw.githubusercontent.com/creepyaea/GALERIA-LG/main/releases/Galeria-v44.apk.b64

Para obtener el APK instalable:

```sh
base64 -d Galeria-v44.apk.b64 > Galeria.apk
```

- Tamaño: 908638 bytes
- SHA-256: `7948009984937d854a1244342ed0872fbf75b070e453d3d8cdd5235596b460a2`
- Compatibilidad: Android 10 (API 29) a Android 16 (API 36);
  Android 17+ sin garantía hasta probarlo.
