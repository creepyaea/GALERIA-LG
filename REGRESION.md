## v45 restaurada

- Abrir en Android 16 y 13; retroceso, permisos, borrar/mover como v43.
- No afirmar corregido antes de prueba en teléfono.

# Regresión — Galería

Lista de problemas reportados por Tadeo con la ruta exacta que los dispara.
Un punto solo se marca cerrado cuando Tadeo lo confirma en su teléfono;
que compile no lo cierra. Recheck de toda la lista antes de cada entrega.

Estado al entregar v34 (2026-12-28): Tadeo pidió contorno amarillo
brilloso muy mini en las letras azules; revisar si de veras se
elimina permanente porque aún encontró `.trashed`; revisar que los
álbumes creados no queden ocultos (no aparecían en sus gestores,
sí en PC); y que eliminar carpeta la elimine por completo. v34:
mini contorno amarillo brilloso #FFF200 ~0.025x; auditoría sin
papelera en el código y limpieza opcional de `.trashed` viejos en
Ajustes → LIMPIEZA (cantidad/tamaño, confirmación, permanente);
Nuevo álbum crea carpeta física Pictures/<nombre> (fotos y videos
juntos, sin .nomedia, escaneo) aunque se cancele el selector;
borrar álbum elimina también carpeta vacía y gemelos, pidiendo
«Autorizar todo» si hace falta y dejando pendiente en Ajustes si
se cancela. ABIERTO hasta su prueba en el Redmi y en PC.

Estado al entregar v33 (2026-12-28): Tadeo reportó que los elementos
movidos/copiados y luego eliminados (y los eliminados en general) se
quedan ocultos en el celular pero al conectar a la PC aparecen como
`.trashed-`, y ni en el gestor de archivos se ven; pidió que la app
elimine permanente. También mini contorno rojo en las letras azules
de álbum, porque se ven muy oscuras. v33: Borrar SIEMPRE permanente
con createDeleteRequest en cuadrícula/selección, álbumes (presión
larga y selección), visor; mover originales y SAF ya eran
permanentes; diálogo «¿Eliminar N elemento(s) permanentemente? No se
podrán recuperar.»; Ayuda actualizada; sin createTrashRequest en el
código. Los `.trashed-` anteriores NO se limpian solos (borrar desde
PC o esperar vencimiento de 30 días). Letras de álbum azul rey con
mini contorno rojo ~0.03x. Probar: borrar foto/video desde selección,
presión larga y visor; borrar un álbum; cancelar en diálogo de la app
y en el de Android (no debe borrar); conectar a PC y confirmar que lo
nuevo borrado ya no aparece como .trashed-; azul rey con mini contorno
rojo legible en portadas claras/oscuras, destino y preferidos.
ABIERTO hasta su prueba.

Estado al entregar v30 (2026-12-28): Tadeo reportó que al mover
elementos de Download a otras carpetas la app se sale con error; pidió
contorno blanco muy delgado en la letra roja, verde lateral menos
oscuro, cerrar el menú lateral tocando/deslizando dentro de él, y
Ajustes amarillo oscuro en vez de azul claro. v30: nombre seguro ante
DISPLAY_NAME nulo (String.join con nulo en el hilo de copia era una
causa probable del cierre desde Download), mover/copiar blindado con
Throwable por elemento y en callbacks/diálogos (error en diálogo en
español con excepción exacta, nunca cierre), URIs nulas/duplicadas
filtradas al eliminar originales; OutlineTextView rojo con contorno
blanco ~0.06x; cajón verde medio #1E7A4F (elegida #2E9E63), toque
dentro o deslizar a la izquierda lo cierra; Ajustes amarillo oscuro
#D9A400 completo. Probar: mover foto y video de Download a álbum
Pictures, a SECCIONES y a álbum nuevo; contorno blanco delgado;
cajón verde menos oscuro, cerrarlo tocando dentro y deslizando;
Ajustes amarillo oscuro legible. ABIERTO hasta su prueba.

Estado al entregar v29 (2026-12-28): Tadeo pidió quitar el contorno
negro y dejar las letras solo en rojo; que el azul de Ajustes coloree
todo completo, no solo las columnas; y menú lateral izquierdo verde
oscuro. v29: OutlineTextView pinta solo relleno rojo, Fonts/tema sin
sombra y sin setShadowLayer de texto; Ajustes azul #8FB4E3 en
contenido/scroll/columna con encabezados/filas/divisores
transparentes y fillViewport; cajón verde oscuro #0B3D2E completo
(panel/scroll/menú, elegida #14532D). Probar: rojo sin contorno ni
sombra en barras/álbumes/menús/diálogos, Ajustes azul de arriba a
abajo sin franjas blancas/grises, y cajón verde oscuro legible con
Álbumes/Videos/Favoritos. ABIERTO hasta su prueba.

Estado al entregar v28 (2026-12-28): Tadeo reportó el contorno
verde de las letras muy grueso; pidió letras más grandes, contorno
muy delgado y negro en lugar de verde, sin que quede grueso. v28:
OutlineTextView trazo negro ~0.07×tamaño (antes verde 0.24×), tema
y Fonts con sombra negra fina (radio 1.5 / 0.06×), tamaños +15%
sobre v27 (tema 23sp, álbumes 23sp, barras 30sp, menús 28sp,
diálogos 32/24sp; barra de selección sigue 16sp). Probar: contorno
negro delgado legible en claro y oscuro, letra grande sin cortes en
barras/álbumes/menús/Ajustes/selección, y fondo azul de Ajustes
legible. ABIERTO hasta su prueba.

Estado al entregar v27 (2026-12-28): Tadeo reportó la letra Olde
English muy chica, pidió colorearla de rojo con frontera (contorno)
verde, que al mover/copiar una foto a un álbum ese álbum se mueve
hasta arriba, y opción de ordenar álbumes por nombre A-Z además de
recientes/antiguos. v27: tamaños +25-30%, OutlineTextView rojo con
contorno verde (tema rojo+sombra verde para sistema), Ajustes con
Nombre (A-Z)/(Z-A) persistente, preferidos primero y resto por el
orden elegido. Probar: letra grande sin cortes en barras/álbumes/
menús/Ajustes/selección, rojo con contorno verde legible en claro y
oscuro, ordenar A-Z y mover una foto a un álbum de abajo (no debe
subir), Z-A, volver a recientes, preferidos primero. ABIERTO hasta
su prueba.

Estado al entregar v26 (2026-12-28): Tadeo reportó que solo se
establece UN álbum preferido y quiere ilimitados, y pidió cambiar toda
la fuente de la app a su OldeEnglish.ttf. v26: preferidos = selección
múltiple sin límite sobre todos los álbumes (velo azul 60% + ✓,
Selec. todo, conteo, CANCELAR/GUARDAR), guardados en orden de
elección, primeros con ★, migración del preferido único v25, renombrar
actualiza la lista; fuente Olde English embebida (assets/fonts +
@font/olde_english) aplicada por tema y ayudante Fonts a barras,
álbumes, menús, diálogos, Ajustes/Ayuda, selección, visor y recorte.
Probar: elegir varios preferidos y guardar (primeros con ★ en orden),
desmarcar algunos, Selec. todo, cancelar, preferido oculto, y revisar
que todo el texto se vea con la fuente nueva sin cortarse. Todo sigue
ABIERTO hasta su prueba.

Estado al entregar v25 (2026-12-28): Tadeo reportó que al mover un
video salía un mensaje falso de mover a la papelera (al dar sí, sí lo
movía); pidió quitar de Ajustes «Permitir administrar medios» (no
funciona, mejor autorizar manual) y lo de eliminar sin papelera, y que
Establecer álbum preferido muestre todos los álbumes con la selección
de flecha/velo azul como al borrar. v25: originales al mover se
eliminan con createDeleteRequest (diálogo de Android de eliminar, no
papelera; explicación previa una vez; cuadrícula/visor/SAF pasan por
Ops.moveItems) y Borrar normal sigue a la papelera; fuera
MANAGE_MEDIA del manifiesto y su opción de Ajustes (autorización
manual + SAF «Autorizar todo»); fuera «Eliminar permanentemente» y su
preferencia vieja se limpia al abrir; preferido = cuadrícula de TODOS
los álbumes (también ocultos) con velo azul 60% + ✓, selección única
con el actual marcado, CANCELAR/GUARDAR, sin selección = sin
preferido, elegido oculto deja de estarlo y queda primero con ★.
Probar: mover video y foto (diálogo debe decir eliminar originales,
no papelera; cancelar deja duplicados y lo dice), mover a SECCIONES
(SAF), Borrar foto/álbum/visor (papelera), Ajustes sin esas dos
opciones, preferido tocando varios álbumes (solo uno marcado),
guardar, cancelar, desmarcar y guardar sin preferido, preferido
oculto. Todo sigue ABIERTO hasta su prueba.

Estado al entregar v24 (2026-12-28): girar izquierda/derecha y
recortar en el visor (ver lista abajo). Tadeo dijo «al parecer ya
quedó completa» y el código v24 se subió a proyecto-Lg. Sigue ABIERTO
hasta su prueba detallada de girar/recortar.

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
- [ ] v25: mover sin mensaje de papelera (eliminar originales),
  Ajustes sin administrar medios ni eliminar permanentemente,
  preferido con selección azul única sobre todos los álbumes.
  Probar rutas del estado v25 arriba.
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
## v31 (2026-12-28) — para probar en teléfono
- [ ] Deslizar desde el borde izquierdo abre el cajón siguiendo el dedo; soltar corto regresa, soltar lejos lo deja abierto.
- [ ] Con cajón abierto, deslizar a la izquierda lo cierra siguiendo el dedo; toque dentro y retroceso también.
- [ ] Scroll vertical de álbumes, pellizco y toque en primer álbum sin que el gesto de borde los rompa.
- [ ] Letra negra más grande legible en álbumes/barra/cajón verde/Ajustes amarillo; rojo solo en menús y diálogos blancos (Detalles, Renombrar, Nuevo álbum).

## v32 (2026-12-28) — para probar en teléfono
- [ ] Nombre y conteo de cada álbum en azul rey sin contorno (ya no se ve blanco), legible sobre portadas oscuras y claras, 2 y 6 columnas.
- [ ] Mismo azul rey en mosaicos de «Seleccione el destino» y álbumes preferidos.
- [ ] Resto sin cambio v31: letra negra con contorno blanco delgado, rojo solo en menús/diálogos blancos, cajón por gesto, Ajustes amarillo.

## v33 (2026-12-28) — para probar en teléfono
- [ ] Borrar foto/video (selección, presión larga, visor) dice «permanentemente» y al conectar a la PC ya no aparece como .trashed-.
- [ ] Borrar álbum completo y varios álbumes: permanente, con aviso de no recuperable.
- [ ] Cancelar en el diálogo de la app o en el de Android no borra nada y los mosaicos regresan.
- [ ] Nombre/conteo de álbum azul rey con mini contorno rojo, ya no se ve oscuro; igual en destino/preferidos.
- [ ] Los .trashed- viejos siguen ahí (la app no los limpia): borrarlos desde la PC si quiere.

## v34 (2026-12-28) — para probar en teléfono
- [ ] Nombre/conteo de álbum azul rey con mini contorno amarillo brilloso, muy delgado; igual en destino/preferidos.
- [ ] Ajustes → LIMPIEZA → Limpiar archivos .trashed viejos: muestra cantidad/tamaño o «sin archivos»; al eliminar y conectar a PC ya no aparecen esos .trashed-.
- [ ] Borrar foto/video nuevo y conectar a PC: no aparece .trashed- nuevo.
- [ ] Nuevo álbum: la carpeta Pictures/<nombre> aparece en el gestor de archivos aunque canceles el selector; con fotos y videos juntos en esa carpeta.
- [ ] Borrar un álbum (presión larga y selección): elementos y carpeta eliminados por completo, incluidos gemelos Pictures/Movies/Download; si pide Autorizar todo, conceder y verificar en gestor y PC.
- [ ] Cancelar la autorización de carpeta: queda pendiente en Ajustes → LIMPIEZA y desde ahí se puede completar.

## v35 (2026-12-29) — para probar en teléfono
- [ ] Foto grande: al abrir se ve rápido y enseguida nítida; zoom con pellizco y doble toque a detalle fino sin borrosidad (comparar con galería Xiaomi).
- [ ] Doble toque acerca con transición suave y doble toque aleja igual, sin saltos.
- [ ] Deslizar entre fotos rápido en ambas direcciones, sin esperar la hoja; vecinos ya precargados.
- [ ] Detalles de video/archivo >1 GB muestra GB; foto muestra MB; Detalles de álbum grande muestra total en GB.
- [ ] Rutas confirmadas: girar/recortar foto, borrar permanente, mover/copiar, cajón por gesto, preferidos/ocultos.

## v36 (2026-12-29) — para probar en teléfono (repeticiones de v35)
- [ ] Doble toque acerca con transición suave y doble toque aleja igual (repetición: en v35 no acercaba, el ACTION_DOWN cancelaba la animación).
- [ ] Foto grande nítida al zoom tras deslizar ida y vuelta entre vecinos (repetición: en v35 la precarga sobrescribía la completa con la vista previa borrosa).
- [ ] Cambio de foto deslizando rápido en ambas direcciones con deslizar+fundido, sin hoja 3D ni trabas.
- [ ] Rutas confirmadas: pellizco/paneo, toque esconde barras, girar/recortar, borrar permanente, mover/copiar.

## v37 (2026-12-29) — para probar en teléfono (repetición borroso)
- [ ] Foto grande nítida al zoom (repetición): completa y vista previa en paralelo, hilo único con prioridad a la actual, inScaled=false en la completa, respaldo recortado ya no se marca como completa, y región visible a resolución original (BitmapRegionDecoder) al zoom >1.2x.
- [ ] Pasar páginas muy rápido: nuevo deslizamiento cancela la animación y salta al destino acumulado, sin trabarse; vecinos solo tras asentarse.
- [ ] Visor: título más grande, iconos de arriba amarillos, de abajo verdes, barras naranja 70% alpha.
- [ ] Rutas confirmadas: doble toque zoom, pellizco/paneo, toque esconde barras, girar/recortar, borrar permanente, mover/copiar.

## v38 (2026-12-29) — para probar en teléfono
- [ ] Vistas previas de afuera nítidas: portadas de álbumes y cuadrícula de fotos a 2, 3 y 6 columnas sin borrosidad; pellizcar para cambiar columnas recarga al nuevo tamaño.
- [ ] Cambio de foto básico: deslizar sigue al dedo y al soltar pasado el umbral cambia al instante, sin fundido, sin trabarse ni regresarse; deslizar muy rápido en ambas direcciones.
- [ ] Rutas confirmadas: foto nítida al zoom dentro del visor, doble toque, pellizco/paneo, título grande e iconos amarillos/verdes con barras naranja, girar/recortar, borrar permanente, mover/copiar.

## v39 (2026-12-29) — para probar en teléfono
- [ ] Tocar un video en la cuadrícula: la pantalla gira 3D comprimiéndose a una franja sobre negro (~300 ms) y aparece el reproductor, como el video que mandó.
- [ ] Tocar ▶ en el visor sobre un video: mismo giro 3D al abrir el reproductor.
- [ ] Volver del reproductor (cuadrícula y visor): pantalla normal, sin giro ni negro residual; tocar otro video repite el giro.
- [ ] Rutas confirmadas: vistas previas nítidas, cambio de foto básico inmediato, zoom nítido/doble toque, girar/recortar, borrar permanente, mover/copiar.

## v40 (2026-12-29) — para probar en teléfono
- [ ] Tocar un video en la cuadrícula y ▶ en el visor: la pantalla se desliza en horizontal a la izquierda (~220 ms) y aparece el reproductor; ya no el giro 3D de v39 que se veía trabado.
- [ ] Volver del reproductor: pantalla normal, sin desplazamiento residual; repetir con otro video.
- [ ] Vistas previas de afuera cargan rápido como antes de v38 (miniatura MediaStore 360px, aunque se vean borrosas); al entrar a la foto se ve en calidad original al zoom.
- [ ] Visor: título en dos líneas «1 / 141» y debajo el nombre completo, sin contorno blanco solo ahí; la estrella ya no tapa la flecha de regreso.
- [ ] Rutas confirmadas: cambio de foto básico inmediato, zoom nítido/doble toque, iconos amarillos/verdes con barras naranja, girar/recortar, borrar permanente, mover/copiar.

## v41 (2026-12-29) — para probar en teléfono
- [ ] Deslizar entre fotos: la actual y la vecina se ven lado a lado y se deslizan juntas siguiendo el dedo, como el video que mandó; soltar a mitad pasado el umbral completa el cambio, soltar corto regresa suave.
- [ ] Pasar páginas MUY rápido en ambas direcciones, agarrando a mitad de la animación: sin trabarse, sin regresarse, sin saltar de dos en dos.
- [ ] Acercar con pellizco y doble toque, panear con zoom hasta la orilla: nunca cambia de página con zoom; pellizcar a mitad de un arrastre cancela el cambio y acerca; soltar un dedo del pellizco no cambia de página ni salta el paneo.
- [ ] Deslizar vertical a 1x no cambia de foto; toque esconde/muestra barras; primera y última foto con resistencia en la orilla.
- [ ] Al asentarse la foto se ve en calidad original al zoom (vecinas en vista previa durante el paso).
- [ ] Visor: flecha de regreso azul rey, papelera roja, demás iconos arriba amarillos y abajo verdes, barras naranja 70% alpha, título en dos líneas sin contorno blanco.
- [ ] Rutas confirmadas: abrir video con deslizamiento horizontal y volver, girar/recortar, borrar permanente, mover/copiar, presentación.

## v42 (2026-12-29) — para probar en teléfono
- [ ] Abrir videos y fotos (también panorámicas) en vertical y horizontal: fondo NEGRO alrededor, nunca blanco.
- [ ] Reproducir un video desde la cuadrícula y desde ▶ del visor con el Reproductor LG v38: al terminar sigue el SIGUIENTE video del álbum; adelantar más allá del final también salta al siguiente.
- [ ] Visor: girar morado, recortar rosa, compartir verde oscuro, tres puntos azul, flecha azul rey, papelera roja.
- [ ] Entrar y salir de fotos varias veces: los mosaicos del CENTRO responden al toque siempre; abrir/cerrar el cajón lateral y tocar el centro.
- [ ] Rutas confirmadas: paginador lado a lado rápido, zoom/doble toque/paneo sin falsos gestos, calidad original, borrar permanente, mover/copiar.

## v43 (2026-12-29) — para probar en teléfono
- [ ] Dentro de un álbum: regreso verde, cámara roja, compartir naranja, papelera cian, tres puntos morado.
- [ ] Principal: ☰ morado, cámara roja, ⋮ verde; menú ⋮ fondo rosa claro con letras rojas.
- [ ] Ayuda: fondo rojo oscuro, texto blanco legible de arriba a abajo.
- [ ] Video de un álbum GRANDE (y de nombre largo) reproduce; al terminar sigue el siguiente del álbum; ▶ en el visor igual.
- [ ] Tocar video: transición giratoria y entra el reproductor; volver sin giro residual; repetir con otro.
- [ ] Rutas confirmadas v42: fondo negro visor, paginador rápido, zoom sin falsos gestos, toques del centro, borrar permanente, mover/copiar.

## v44 — compatibilidad Android 10+ (2026-12-29)
- [ ] Android 13 y 16 (los de Tadeo): todo igual que la versión
      confirmada; instala como actualización conservando ajustes.
- [ ] Android 10-12 (sin dispositivo para probar): permiso de
      almacenamiento, lista/álbumes, abrir, borrar permanente
      (en 10 puede pedir consentimiento por elemento), retroceso
      pantalla por pantalla, barras sin tapar controles.
- [ ] Android 17+: sin garantía hasta que exista y se pruebe;
      targetSdk 36.

## v46 (2026-12-29) — Favoritos compartidos con el Reproductor
- FavoritesProvider exportado (autoridad
  com.creepyaea.lggallery.favoritos): solo acepta llamadas de
  Galería y Reproductor (paquete verificado); lee/escribe el
  mismo conjunto "favs". URI canónica content://media/external/…
  para que volumen real del Reproductor y "external" coincidan.
- [ ] ★ en el Reproductor v50 → el video aparece en Favoritos;
      quitarlo allá lo quita aquí, y viceversa con ★ del visor.
- [ ] Favoritos viejos de la Galería se siguen viendo igual.
- [ ] Confirmadas v43/v45: colores, menú rosa, Ayuda rojo oscuro,
      video de álbum grande + siguiente, transición giratoria,
      fondo negro, paginador, borrar permanente, mover/copiar.
- Sin subir a GitHub (pedido de Tadeo).

## v47
- [ ] Papelera negra principal funcional en Álbumes/Videos/Favoritos.
- [ ] Video ★ en reproductor aparece en Favoritos Galería.

## v48
- [ ] ★ marcado en Reproductor v52 aparece en Favoritos; quitarlo lo quita.
- [ ] Papelera negra principal funcional; favoritos viejos visibles.

## v49
- [ ] Carpeta PC en Pictures con 2 subcarpetas: abrir, esperar
  segundos, álbumes/videos visibles y reproducibles.
- [ ] Favoritos del reproductor visibles; papelera negra principal.
