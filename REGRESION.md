# Regresión — Galería

Lista de problemas reportados por Tadeo con la ruta exacta que los dispara.
Un punto solo se marca cerrado cuando Tadeo lo confirma en su teléfono;
que compile no lo cierra. Recheck de toda la lista antes de cada entrega.

Estado al entregar v23 (2026-12-28): Tadeo pidió agregar Renombrar al
seleccionar álbumes o fotos/videos, con fotos de los menús LG. v23:
presión larga en álbum = menú título/Compartir/Borrar/Renombrar/
Detalles; presión larga en foto/video = menú nombre sin extensión/
Compartir/Borrar/Bloquear/Renombrar/Detalles (ya no entra a selección
GENERICO; la selección múltiple sigue en barra superior y ⋮ del
álbum). Diálogo Renombrar estilo Nuevo álbum, extensión conservada,
validación y duplicados sin cerrar. Archivo por MediaStore +
consentimiento, respaldo SAF con autorización guardada. Álbum renombra
carpeta(s) gemelas vía SAF si la autorización cubre la padre, o lote
MediaStore con un consentimiento y spinner n de N; referencias
oculto/preferido al bucketId nuevo. Visor usa el mismo flujo. Probar:
renombrar foto, video, álbum normal, álbum con gemelos, álbum en
SECCIONES, álbum Download, nombre duplicado e inválido. Todo sigue
ABIERTO hasta su prueba.

Estado al entregar v22 (2026-12-28): Tadeo probó v21: «ya quedó
mejor», pero Download sigue sin funcionar y en carpetas normales el
gestor de Xiaomi pide autorizar carpeta; pidió poner su imagen
GALERIA en el recuadro de relleno afuera en álbumes y adentro. v22:
imagen de Tadeo (666×720, drawable-nodpi) llenando el relleno en
álbumes, fotos/videos y destino, sin etiqueta; autorización SAF con
«Autorizar todo» (raíz primary:, Almacenamiento interno) una sola vez
que cubre Download/SECCIONES/cualquier destino, con opción de solo la
carpeta destino; video→Download se escribe en la subcarpeta Download
del árbol autorizado. Probar: recuadro con imagen afuera/adentro,
mover video a Download autorizando todo, repetir a SECCIONES sin que
vuelva a pedir. Todo sigue ABIERTO hasta su prueba.

Estado al entregar v21 (2026-12-28): Tadeo probó v20: el primer
recuadro no sirve ni en álbumes ni como primer elemento dentro de un
álbum, y pidió rellenar ahí algo de un color; mover una foto a
SECCIONES/SECCION 5/Fotos y Videos Hechos Por Mi falló con el diálogo
de destino no permitido. v21: recuadro de relleno pizarra ▦ en la
posición 0 (álbumes, fotos/videos, destino), no tocable ni
seleccionable, fuera de conteos/Selec. todo, índices reales pos-1 en
toque/presión larga/selección/visor/borrar/ocultar/destino/pastilla;
destino exacto no permitido por MediaStore va por SAF (autorizar la
carpeta una vez, persistente; escritura exacta con DocumentsContract,
subcarpetas desde carpeta padre, dedupe, MediaScanner; cancelar =
original intacto, sin gemelos). Probar: primer álbum y primera foto
(ahora segundos tras el relleno), selección y Selec. todo sin contar
el relleno, mover foto a SECCIONES autorizando la carpeta, repetir
mover a SECCIONES sin que vuelva a pedir, cancelar la autorización.
Todo sigue ABIERTO hasta su prueba.

Estado al entregar v20 (2026-12-28): Tadeo rechazó el remapeo de la v19
(«se crea un album nuevo en movies y no quiero eso, quiero mover al
destino y ya, aunque no se pueda en downloads»). v20 = destino EXACTO:
sin remapeo ni gemelos nuevos; destino no permitido para el tipo se
intenta por MediaStore.Files con la ruta exacta y, si Android lo
rechaza, original intacto + diálogo claro en español; mixto completa
los posibles y reporta los demás por nombre. Probar: video a Download,
foto a Download, foto a álbum de videos, mixto a Download, mover a
álbum normal. Todo sigue ABIERTO hasta su prueba.

Estado al entregar v19 (2026-12-28): Tadeo probó v18 moviendo un VIDEO
al álbum Download y el diálogo mostró el error exacto:
«IllegalArgumentException: Primary directory Download not allowed for
content://media/external/video/media; allowed directories are [DCIM,
Movies, Pictures] [destino: Download]». Causa: v18 permitía Download
para videos. v19: tabla de primarias permitidas por colección (fotos
DCIM/Pictures/Download; videos DCIM/Movies/Pictures), guarda final
`Ops.guardPath` en todos los inserts con remapeo conservando el nombre
del álbum (video→Download = Movies/Download; foto→Movies/X =
Pictures/X), y fusión de gemelos por nombre incluyendo Download con
Movies/Download y Pictures/Download (cuadrícula, destino y apertura).
Probar: mover/copiar video a Download (debe aparecer dentro de
Download), foto a Download, video a álbum de fotos, foto a álbum de
videos, mixto a Download, álbum nuevo. Todo sigue ABIERTO hasta su prueba.

Estado al entregar v18 (2026-12-28): v18 = base v17/v12 + primer mosaico
(hijos sin toque/foco, cajón saliente sin captura), inserción MediaStore
mínima/validada al copiar/mover, error en diálogo con excepción exacta,
círculo girando síncrono antes de MediaStore, requisito de permiso
(completo vs. parcial) y Ajustes → PERMISOS con MANAGE_MEDIA. Tadeo
confirmó en v17 que los álbumes ya abren salvo el PRIMER mosaico (posición
0, cualquier álbum) y que mover/copiar fallaba con «illegal exception» sin
verse el círculo. Todo sigue ABIERTO hasta su prueba.

Estado al entregar v17 (2026-12-28): v17 = base v12 (confirmada por Tadeo como la que sí sirve) + ajustes post-v12 (mover/copiar videos y mixtos, círculo girando, DETALLES desde selección, sin Dispositivos cercanos). Cambios v13-v16 de toque/identidad/pellizco/cajón/pastilla descartados. Todo lo siguiente sigue ABIERTO hasta
su prueba en dispositivo, salvo lo que él ya confirmó en mensajes previos.

## Confirmado por Tadeo
- [x] Selector de selección ya funciona fuera de los álbumes (v9/v10).
- [x] Interfaz general v10 «ya quedó bien» salvo los fallos listados abajo.

## Abiertos — toques / navegación
- [ ] v17: el PRIMER mosaico de álbum nunca abre, sea cual sea el álbum
  (posición 0). v18: hijos de mosaico sin toque/foco, foco bloqueado en
  descendientes, cajón saliente sin captura, mosaico de foto con toque
  directo. Probar: primer álbum, primer foto dentro de un álbum, primer
  álbum en «Seleccione el destino», tras cerrar el cajón ☰.
- [ ] v17: mover/copiar no hace nada, mensaje «illegal exception», sin
  círculo girando. v18: inserción mínima/validada, error en diálogo con
  excepción exacta, spinner síncrono, permiso completo/parcial y
  MANAGE_MEDIA en Ajustes → PERMISOS. Probar: copiar foto, mover foto,
  mover video, mixto, destino nuevo; si falla, reportar el diálogo tal cual.
- [ ] v14/v15: ningún álbum abre ni se selecciona al tocarlo (en versiones anteriores solo el primero). v16 restaura el listener de toque del mosaico como en v10 (quitado en v13) + anti-doble-toque + mensaje si abrir falla. Probar: primer álbum, cualquier álbum, presión larga, selección Borrar/Ocultar, destino Mover/Copiar.
- [ ] v14: ningún álbum abre ni se selecciona al tocarlo. Ruta: inicio
  Álbumes → tocar cualquier álbum. v15 simplifica la pila táctil
  (pellizco solo intercepta con 2 dedos, cajón sin animación de salida,
  pastilla GONE al ocultarse, sin overlays transparentes de pantalla
  completa). Probar: tocar álbum tras abrir/cerrar cajón ☰, tras bajar y
  subir la lista, tras pellizcar, y el álbum bajo la pastilla verde.
- [ ] A veces tocar un álbum no lo abre ni lo selecciona (v12/v13).
- [ ] Tras bajar a los álbumes de abajo y regresar arriba, portadas
  desaparecen/tardan y no deja seleccionar (v11).
- [ ] Botón retroceso salía de la app en vez de regresar (v2). Probar
  visor→álbum→Álbumes, cajón/menú/selección abiertos, inicio sale.
- [ ] Pellizco no funcionaba (v4); debe cambiar 2–6 columnas en vivo en
  Álbumes y dentro de álbum/Videos/Favoritos, sin robar scroll de un
  dedo, tap ni presión larga, con transición.

## Abiertos — selección / pantallas en blanco
- [ ] Blanco al seleccionar álbumes/fotos/videos (v6/v7).
- [ ] Blanco al dar Mover/Copiar dentro de un álbum (v8/v9): barra
  inferior expandida colapsando la cuadrícula.
- [ ] Recuadro gris fantasma / primera foto gris al entrar a un álbum,
  se quita al salir y volver (v10/v11). Probar primera entrada a Wifi
  y a Download, no solo re-entrada.
- [ ] Download: no deja entrar, tarda mucho, error (v11). Probar primera
  entrada y scroll rápido hasta el final con la pastilla.
- [ ] Detalles desde selección dentro del álbum mostraba otro menú
  (v12); debe ser el diálogo Detalles de la captura.

## Abiertos — mover / copiar / eliminar
- [ ] Videos no se mueven a ciertas carpetas; fotos unas sí y otras no
  (v14). v15: mover = copiar al destino (colección correcta por tipo,
  bytes verificados) + eliminar originales con un consentimiento en
  lote; si la copia falla, el original no se elimina. Probar: video a
  álbum de fotos, foto a álbum de videos, selección mixta, origen
  DCIM/Download/WhatsApp, destino nuevo Álbum_1, cancelar el permiso
  (deben quedar duplicados y decirlo), círculo girando n de N.
- [ ] Mensaje de eliminar decía «mover a la papelera» y no los mueve
  ahí (v11): debe decir Eliminar/Eliminado(s), con transición.
- [ ] Ocultar álbumes en ⋮ y volver a mostrarlos (v12).
- [ ] Borrar álbumes con selección azul 60% + ✓ como Mover/Copiar (v12).

## Cambios pedidos (verificar que estén y no rompan lo demás)
- [ ] v24: botones girar izquierda/derecha y recortar en el visor.
  Probar: girar foto 90°/180°/360° y GUARDAR (debe quedar girada en la
  cuadrícula, mismo nombre); salir/cambiar de foto con rotación
  pendiente (pregunta Guardar/Descartar); recortar libre y 1:1/4:3/
  16:9/Original arrastrando esquinas (guardado sobre el original,
  resolución completa); foto vertical con EXIF; álbum en SECCIONES
  (consentimiento o SAF); cancelar consentimiento (copia _girada/
  _recortada en el mismo álbum y aviso claro); video: gira la vista y
  no aparece recortar.
- [ ] v15: «Dispositivos cercanos» eliminado del cajón (y su sección
  SERVICIO, pantalla y referencias en Ayuda). Cajón: Álbumes, Videos,
  Favoritos.
- [ ] Sin Cronología ni Recuerdos en el cajón (v3).
- [ ] Sin lápiz de editar en el visor (v7).
- [ ] Video al tocarlo pregunta reproductor por defecto (v3).
- [ ] Transición tipo hoja al deslizar en el visor (v8); PowerPoint al
  abrir pantallas; transición al pellizcar y al eliminar.
- [ ] Pastilla de scroll rápido verde ≡ arrastrable (v9).
- [ ] Pantalla «Seleccione el destino» + diálogo Nuevo álbum Álbum_1
  CANCELAR/GUARDAR (v10).
- [ ] Icono collage GALERIA barra naranja; nombre Galería; Galeria.apk.
