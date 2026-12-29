
## v46 (2026-12-29)
Favoritos compartidos con el Reproductor v50: FavoritesProvider (com.creepyaea.lggallery.favoritos, solo Galería/Reproductor) sobre el mismo conjunto de favoritos, con URI canónica. Sin subir a GitHub.
## v45 restaurada (2026-12-29)

La v44 Android 10+ se cerraba al abrir en Android 16; v45 restaura el código v43 (minSdk 33, Android 13-16) sin la capa Compat. Pendiente prueba de Tadeo.

# Galería (recreación estilo LG para Android 10–16)

Recreación desde cero, con código Java original, de la Galería LG de la era
Android 5 (LG Leon), adaptada a **Android 16 (API 36)**, mínimo **Android 10
(API 29)**. Paquete `com.creepyaea.lggallery`.
La **v41** pone el cambio de foto como el video que mandó Tadeo:
paginador horizontal real de 3 páginas recicladas (anterior/actual/
siguiente) donde la foto actual y la vecina se ven lado a lado y se
deslizan juntas siguiendo el dedo; al soltar pasado el umbral o con
fling el índice se confirma al instante y el offset se rebasa para
que nada salte, y la animación de asentado (120–240 ms) se puede
agarrar a mitad de camino para pasar páginas muy rápido sin trabarse
ni regresarse. Causa raíz del trabado: el dx se medía en coordenadas
locales de la página, que se mueven con ella al trasladarse y se
cancelaban a sí mismas; ahora se mide en coordenadas crudas de
pantalla (`getRawX`) con `VelocityTracker`. Gestos sin falsos
detectados: fuera el `onFling` que duplicaba el cambio tras el
arrastre, bloqueo de dirección (horizontal claro = página, vertical
a 1x = nada), con zoom solo paneo (nunca página, aunque el pellizco
regrese a 1x), pellizco a mitad del arrastre cancela la página y
queda para zoom, el dedo restante tras pellizcar no cambia de página
y el doble toque suprime página en ese toque. Las vecinas van en
vista previa 1600px y la calidad original se carga al asentarse la
página, no durante el paso rápido. Visor: flecha de regreso **azul
rey** y papelera **roja**; demás iconos arriba amarillos y abajo
verdes como v37.
La **v39** agrega la transición al abrir videos del video que mandó
Tadeo: giro 3D tipo página — la pantalla actual gira sobre su eje
vertical (`rotationY` 0→90°, 300 ms acelerando) comprimiéndose hasta
una franja fina sobre fondo negro y entonces aparece el reproductor
(sin transición del sistema, para que no se encime otro efecto).
Aplica al tocar un video en la cuadrícula y al tocar ▶ en el visor;
al volver del reproductor la pantalla se restaura sin giro residual
(`resetVideoFlip` en `onResume` de ambas actividades), y si no hay
reproductor instalado el giro se revierte con el aviso de siempre.
La **v38** corrige las vistas previas de afuera y simplifica el
cambio de foto. (1) *Miniaturas nítidas*: se pedían fijas a 360px
con la miniatura baja de MediaStore y se cacheaban sin tamaño, así
que en celdas grandes se ampliaban borrosas. Ahora cada miniatura
(portadas y cuadrícula) se decodifica del archivo original al doble
del tamaño exacto de la celda, ARGB_8888, con caché por tamaño; al
pellizcar y cambiar columnas el rebind recarga al nuevo tamaño.
(2) *Cambio de foto básico*: sin transición ni fundido, la página
solo sigue al dedo y al pasar el umbral o con fling el cambio es
inmediato, sin trabarse ni regresarse.
La **v37** ataca la borrosidad repetida y el paso rápido de páginas.
Causas: la vista previa se decodificaba antes que la completa en el
mismo hilo, cada cambio lanzaba hilos sin límite que competían (la
actual llegaba tarde o el respaldo de 4096px por memoria se marcaba
como completa) y a la completa le faltaba inScaled=false. Ahora
completa y previa van en paralelo, la completa en hilo único con
prioridad y salto de tareas viejas, el respaldo recortado no se marca
completa, se verifican dimensiones, y al zoom >1.2x la región visible
se decodifica 1:1 con BitmapRegionDecoder. Pasar páginas rápido
cancela la animación y salta al destino acumulado; vecinos solo tras
asentarse. Visor: título 30sp, iconos arriba amarillos, abajo verdes,
barras naranja 70% alpha.
La **v36** corrige tres repeticiones reportadas en v35. (1) *Doble
toque*: no acercaba porque el ACTION_DOWN cancelaba la animación de
zoom que el propio GestureDetector acababa de arrancar en ese mismo
evento (onDoubleTap se dispara en el segundo ACTION_DOWN); ahora el
cancel va antes de pasar el evento y el doble toque acerca/aleja con
la transición suave de 280ms. (2) *Borrosidad*: la precarga de vecinos
guardaba la vista previa de 1600px en el mismo caché que la foto
completa y podía sobrescribirla ya cargada, dejándola borrosa para
siempre, y además limpiaba fullLoaded en cada precarga. Ahora hay
cachés separados (bmpCache solo resolución original ARGB_8888 sin
muestreo ni escalado por densidad; previewCache solo vistas previas)
y la vista previa nunca tapa a la completa. (3) *Transición*: fuera
la hoja 3D que se trababa; cambio de foto con deslizar + fundido
simple (~240ms total, sigue al dedo sin giro ni sombra).
La **v35** mejora calidad y velocidad del visor a pedido de Tadeo.
(1) *Calidad original al zoom*: antes la foto se decodificaba a
2048px con muestreo potencia de 2 (4000px quedaban en 2000px) y se
veía borrosa frente a la galería Xiaomi. Ahora se muestra una vista
previa rápida (1600px) y enseguida la foto a resolución original
(sin muestreo hasta 8192px por lado / ~36 MP, EXIF aplicado),
reemplazándola sin perder zoom ni paneo. (2) *Transición de zoom*:
doble toque acerca/aleja con animación suave de 280ms manteniendo
fijo el punto tocado. (3) *Cambio de foto más rápido*: hoja
115+150ms (antes 210+270), umbral de arrastre 12% y velocidad de
fling menor, precarga de vecinos ±1 y ±2 en vista previa.
(4) *Tamaño en MB y GB*: Detalles de elemento y de álbum (total)
muestran B/KB/MB y GB desde 1 GB (antes todo en MB).
La **v34** responde a la revisión pedida por Tadeo. (1) *Mini
contorno amarillo brilloso* (`#FFF200`, ~0.025×) en nombre/conteo de
álbum azul rey, en vez del rojo de v33. (2) *Auditoría de borrado*:
no queda ninguna llamada a la papelera en el código; Borrar
(cuadrícula, selección, álbumes, visor), originales al mover y SAF
eliminan permanentemente. Los `.trashed-` que aún aparezcan son de
antes de v33 o de otras apps: Ajustes → LIMPIEZA → «Limpiar archivos
.trashed viejos» los busca (`QUERY_ARG_MATCH_TRASHED`/`MATCH_ONLY` en
imágenes y videos), muestra cantidad/tamaño y los elimina
permanentemente con confirmación en la app y de Android; si no hay,
lo dice. (3) *Álbumes nuevos visibles en el gestor*: causa probable,
el álbum solo existía como `RELATIVE_PATH` hasta que entraba un
archivo (si se cancelaba el selector, nunca se creaba la carpeta) y
los videos iban a `Movies/<álbum>` mientras las fotos a
`Pictures/<álbum>`. Ahora Nuevo álbum crea la carpeta física
`Pictures/<nombre>` desde ya (SAF con autorización guardada, mkdir
directo o inserción temporal `IS_PENDING` que MediaProvider usa para
crear el directorio y luego se elimina sin publicarse), quita
`.nomedia` si lo hubiera, escanea la carpeta y guarda fotos y videos
juntos en `Pictures/<nombre>`; mover/copiar también asegura la
carpeta destino física. (4) *Borrar álbum borra la carpeta*: tras
eliminar permanentemente los elementos se elimina la carpeta vacía
y sus gemelos Pictures/Movies/Download (solo si está vacía o solo
tiene restos `.trashed-`/`.pending-`/`.nomedia`; nunca una raíz
primaria ni una carpeta con otros archivos). Sin autorización SAF
se pide «Autorizar todo» una vez; si se cancela, queda pendiente en
Ajustes → LIMPIEZA. Diálogos y Ayuda actualizados.
La **v33** elimina la papelera y afina las letras de álbum, a pedido
de Tadeo. (1) *Borrar siempre permanente*: lo borrado a la papelera
del sistema quedaba como archivos `.trashed-` ocultos en el teléfono
(y ni en el gestor de archivos se veían) pero visibles al conectar a
la PC; ahora Borrar en cuadrícula, selección, álbumes (presión larga
y selección de álbumes) y visor usa `createDeleteRequest`, igual que
ya hacían los originales al mover y el borrado SAF. El diálogo de la
app dice «¿Eliminar N elemento(s) permanentemente? No se podrán
recuperar.» y Ayuda lo explica. Nada va a la papelera. Ojo: los
`.trashed-` que ya existían de borrados anteriores NO los limpia la
app; siguen en el teléfono hasta que se borren desde la PC o venzan
los 30 días de la papelera del sistema. (2) *Mini contorno rojo*:
el azul rey de v32 se veía oscuro, así que nombre y conteo de álbum
llevan ahora un contorno rojo muy delgado (~0.03× el tamaño de
letra, `OutlineTextView.setOutline`) sobre el relleno azul rey.
La **v32** cambia solo las letras de los álbumes a pedido de Tadeo:
nombre y conteo en cada mosaico de álbum van en **azul rey**
(`#2E5BFF`) **sin contorno** (antes blanco con contorno blanco, se
veía muy blanco), con el degradado inferior del mosaico más fuerte
para leerse sobre portadas oscuras. El resto queda como v31: negro
con contorno blanco muy delgado en general y rojo solo en recuadros
blancos/diálogos. Aplica también a los mosaicos de «Seleccione el
destino» y de álbumes preferidos, que usan el mismo mosaico.
La **v31** agrega el gesto de cajón siguiendo el dedo y cambia el
color de la letra: deslizar a la derecha desde el borde izquierdo
abre el menú lateral siguiendo el dedo (soltar pasado ~30% lo deja
abierto; antes regresa) y deslizar a la izquierda con el cajón
abierto lo cierra igual; toque dentro/fondo y retroceso siguen
cerrando, y el scroll vertical, el pellizco y los toques en álbumes
no se interceptan (solo gestos horizontales claros; visor excluido).
La letra Olde English crece un poco más y ahora es **negra** en
general con contorno blanco muy delgado para leerse sobre fotos,
barra pizarra, verde del cajón y amarillo de Ajustes; el **rojo**
queda solo dentro de recuadros blancos (menús ⋮/presión larga,
diálogos de Ajustes/Detalles/Nuevo álbum/Renombrar y errores).
La **v30** corrige el cierre al mover elementos de Download a otras
carpetas (nombre seguro ante DISPLAY_NAME nulo y mover/copiar blindado:
cualquier fallo sale en diálogo en español con la excepción exacta,
nunca cierra la app), pone contorno **blanco muy delgado** a la letra
roja, el menú lateral en **verde medio** (`#1E7A4F`, menos oscuro) que
se cierra tocando dentro o deslizando a la izquierda, y Ajustes en
**amarillo oscuro** completo (`#D9A400`).
La **v28** afina la letra a pedido de Tadeo: el contorno verde de
v27 se veía muy grueso, así que ahora el texto sigue **rojo** pero
con contorno **negro muy delgado** (`OutlineTextView` trazo de
~1/14 del tamaño de letra, antes ~1/4; tema/botones/diálogos con
sombra negra fina de radio 1.5). Además la letra crece otro ~15%:
tema 23sp (botones 22sp), nombres de álbum 23sp (16sp con 5-6
columnas), barras 30sp, menús 28sp, diálogos 32/24sp, Ajustes
25/23sp; la barra inferior de selección se mantiene a 16sp para
que quepan los 6 botones. *Ajustes:* fondo **azul** medio
(`#8FB4E3`, antes blanco), legible con el texto rojo.
La **v27** agranda la letra, la colorea y ordena álbumes por nombre,
a pedido de Tadeo. *Letra:* tamaños de texto +25-30% en barras,
nombres/conteos de álbumes, menús, diálogos, Ajustes y selección
(tema 20sp; barra inferior de selección a 16sp para que quepan los
6 botones). *Color:* texto **rojo con contorno verde** en toda la
app — `OutlineTextView` dibuja el layout dos veces (trazo verde
grueso + relleno rojo) para los textos por código, y el tema pone
rojo con sombra verde a botones/campos/diálogos del sistema.
*Orden:* Ajustes → CLASIFICAR POR agrega **Nombre (A-Z)** y
**Nombre (Z-A)** (Collator es-MX) junto a recientes/antiguos; por
nombre, mover/copiar una foto a un álbum ya no lo sube hasta
arriba. Los preferidos siguen primero en orden de elección y el
resto sigue el orden elegido; la elección se guarda (`albumSort`,
migra desde `sortAsc`).
La **v26** hace los álbumes preferidos **ilimitados** y pone la fuente
**Olde English** de Tadeo en toda la app. *Preferidos:* «Establecer
álbumes preferidos» muestra todos los álbumes con la selección azul
60% + ✓, selección múltiple sin límite (con «Selec. todo» y conteo),
CANCELAR/GUARDAR; quedan primeros con ★ en el orden en que se
eligieron, los ocultos elegidos dejan de estarlo, y el preferido único
de v25 se migra solo a la lista. *Fuente:* `OldeEnglish.ttf` embebida
en `assets/fonts/` y como `@font/olde_english`; el tema la aplica a
barras, nombres/conteos de álbumes, menús, diálogos, Ajustes, Ayuda,
barras de selección, visor y editor de recorte (ayudante `Fonts` para
vistas por código y negritas).
La **v25** corrige el mensaje falso al mover y simplifica Ajustes y el
álbum preferido, a pedido de Tadeo. (1) *Mover ya no dice papelera*:
mover sigue siendo copiar al destino + quitar los originales, pero los
originales ahora se **eliminan** con `createDeleteRequest`, así el
diálogo de Android pide confirmar la eliminación de los originales (la
copia ya quedó en el álbum destino) en vez de «mover a la papelera».
La primera vez se explica antes en español. Aplica a todo Mover
(cuadrícula, visor y destino SAF, que pasan por `Ops.moveItems`);
**Borrar normal sigue yendo a la papelera del sistema** (30 días).
(2) *Fuera «Permitir administrar medios»* de Ajustes → PERMISOS y el
permiso `MANAGE_MEDIA` del manifiesto: no funcionaba en su teléfono y
prefiere autorizar manualmente en el diálogo de Android (y «Autorizar
todo» SAF para carpetas). (3) *Fuera «Eliminar permanentemente (sin
papelera)»* de Ajustes; si quedó activado de una versión anterior, la
preferencia se limpia al abrir y Borrar vuelve a la papelera.
(4) *Establecer álbum preferido* ya no es un diálogo de lista: muestra
**todos los álbumes** (también los ocultos) con la misma interfaz de
selección que Borrar —velo azul transparente 60% + ✓ blanco—,
selección única (el preferido actual viene marcado; tocar otro mueve
la marca; tocar el mismo lo desmarca) y barra CANCELAR/GUARDAR. Al
guardar, el elegido queda primero con ★ (si estaba oculto, deja de
estarlo); sin selección, queda sin preferido.
La **v24** agrega en el visor los botones de **girar a la izquierda
(↺), recortar y girar a la derecha (↻)** en una barra inferior negra
(iconos blancos estilo LG; la barra se esconde/muestra con el toque como
la superior). Girar una foto la rota 90° por toque con animación y
muestra **GUARDAR**; al salir o cambiar de foto con rotación pendiente
pregunta «¿Guardar la rotación?» (Guardar/Descartar/Cancelar). En video
el giro es solo de la vista y el botón de recortar se oculta.
**Recortar** abre un editor negro (CANCELAR · Recortar · GUARDAR) con
rectángulo arrastrable por esquinas/bordes/interior, cuadrícula de
tercios, oscurecido exterior y proporciones Libre / 1:1 / 4:3 / 16:9 /
Original; el recorte se aplica a resolución completa orientada por EXIF
(tope 8192 px por lado). Guardar (giro o recorte) sobrescribe el
original conservando nombre y formato (JPEG calidad 95, PNG sigue PNG,
WebP sigue WebP) y actualiza dimensiones/tamaño/fecha: escritura
directa, consentimiento `createWriteRequest` si Android lo exige, o SAF
con la autorización guardada («Autorizar todo»); si nada de eso deja,
guarda una copia en el mismo álbum con sufijo `_girada`/`_recortada` y
lo dice claramente en el aviso.
La **v23** agrega **Renombrar** como en las fotos de Tadeo: presión larga
en un álbum abre el menú con título del álbum y opciones Compartir /
Borrar / **Renombrar** / Detalles; presión larga en una foto o video
dentro del álbum abre el menú con el nombre sin extensión y opciones
Compartir / Borrar / Bloquear / **Renombrar** / Detalles (la selección
múltiple sigue en la barra superior y en el menú ⋮ del álbum). El
diálogo Renombrar es como el de Nuevo álbum (nombre actual seleccionado,
borde turquesa, CANCELAR/GUARDAR), conserva la extensión, valida
caracteres y duplicados sin cerrarse. Archivo: MediaStore con
consentimiento de Android y, si la carpeta no lo permite, SAF con la
autorización guardada («Autorizar todo»). Álbum: renombra la carpeta
(gemelos Pictures/X y Movies/X incluidos) vía SAF cuando hay
autorización que cubre la carpeta padre, o en lote por MediaStore con
un solo consentimiento y círculo girando n de N; oculto/preferido pasan
al id nuevo. El Renombrar del visor usa el mismo diálogo y flujo.
La **v22** pone la imagen que envió Tadeo (GALERIA vertical, recurso
`drawable-nodpi/placeholder_galeria.jpg`, 666×720) llenando el recuadro
de relleno en Álbumes, dentro de cada álbum y en «Seleccione el
destino», sin etiqueta encima. Y cambia la autorización SAF: en vez de
pedir carpeta por carpeta en el gestor de Xiaomi, el diálogo recomienda
**«Autorizar todo»** (Almacenamiento interno completo, raíz
`primary:`) una sola vez; esa autorización persistente cubre cualquier
destino exacto, incluido video→Download (la subcarpeta Download se
busca/crea dentro del árbol autorizado) y SECCIONES. Autorizar solo la
carpeta destino sigue disponible. Tadeo reportó que la v21 ya quedó
mejor, que Download seguía sin funcionar y que las carpetas normales
pedían autorización en su gestor Xiaomi.
La **v21** agrega, a pedido de Tadeo («rellena algo ahí de un color»),
un **recuadro de relleno** pizarra con glifo ▦ en la posición 0 de la
cuadrícula de álbumes, la de fotos/videos dentro de un álbum (también
Videos/Favoritos) y la de «Seleccione el destino»: el primer mosaico
real nunca respondía al toque, así que ahora queda en la posición 1.
El relleno no se puede tocar ni seleccionar y no cuenta en conteos ni
en «Selec. todo»; todos los índices (toque, presión larga, selección,
visor, borrar/ocultar, destino, pastilla de scroll) descuentan el
desplazamiento. Además, mover/copiar a un destino exacto cuya carpeta
primaria MediaStore no acepta para el tipo (foto/video a
`SECCIONES/...`, video a Download, foto a Movies/X) ahora va por
**SAF**: explicación en español, selector de carpeta de Android una
sola vez (autorización persistente por carpeta), escritura exacta en
esa carpeta con `DocumentsContract` (crea subcarpetas si autorizó una
carpeta padre, dedupe de nombre, escaneo para que aparezca en el
álbum) y, en Mover, eliminación del original tras copia verificada
como antes. Si cancela la autorización, el original queda intacto y
no se crea ningún álbum gemelo. Destinos permitidos (Pictures/DCIM,
Download para fotos, Movies para videos) siguen por MediaStore sin
pedir carpeta.
La **v20** cambia la política a **destino exacto** (pedido de Tadeo tras
ver que la v19 creaba un álbum nuevo en Movies): mover/copiar va solo al
álbum elegido, nunca se remapea a Pictures/<álbum> ni Movies/<álbum>
creando gemelos nuevos (la fusión de gemelos preexistentes en pantalla se
conserva). Si el destino exacto no está permitido para el tipo
(video→Download, foto→Movies/X), se intenta insertar por la colección
MediaStore.Files con la RELATIVE_PATH exacta; si Android lo rechaza, el
original queda intacto y sale el diálogo «Android no permite guardar
videos en la carpeta Download. Elige otro álbum destino», sin crear
ningún álbum alternativo. En selección mixta se completan los que sí
pueden ir al destino y se reportan por nombre los que no.
La **v19** corregía el error exacto que Tadeo reportó con foto al mover un
video al álbum Download: `IllegalArgumentException: Primary directory
Download not allowed for content://media/external/video/media; allowed
directories are [DCIM, Movies, Pictures]`. MediaStore permite por
colección: fotos → DCIM/Pictures/Download; videos → DCIM/Movies/Pictures
(no Download). La v18 trataba Download como válido para ambos. Ahora
`Ops.guardPath` valida la primaria contra la colección en TODOS los
inserts (copiar, mover, álbum nuevo, visor, copia a álbum) y remapea lo
no permitido conservando el nombre del álbum: video a Download →
`Movies/Download`, foto a Movies/X → `Pictures/X`, video a Download/X →
`Movies/X`; DCIM/X y Pictures/X se respetan para ambos tipos y
Download/X solo para fotos. La presentación fusiona gemelos por nombre
(Pictures/X + Movies/X + Download/X, y Download con Movies/Download y
Pictures/Download) en un solo álbum con conteo combinado, también en
«Seleccione el destino», y al abrirlo se ven todos. La **v18** sigue sobre la base v17/v12 y ataca lo reportado al probarla:
el primer mosaico de álbum nunca abría (sea cual sea el álbum), mover/copiar
no hacía nada con un mensaje tipo «illegal exception» y no se veía el
círculo girando. Cambios: ningún hijo de mosaico (álbum o foto) puede
quedarse con el toque ni el foco y el cajón saliente deja de capturar
toques al cerrarse; la inserción al copiar/mover en MediaStore ahora es
mínima y validada (nombre saneado, MIME válido para el tipo o omitido,
`RELATIVE_PATH` saneado sin diagonal final y carpeta primaria correcta
por tipo, sin columnas de metadatos extraídos en el insert; la fecha se
actualiza aparte y sin ser fatal); el error, si lo hay, sale en diálogo
con la clase y el mensaje exactos de la excepción; el círculo girando se
muestra sincrónicamente antes de tocar MediaStore y se queda hasta
completar o fallar; y hay requisito de permiso explícito antes de
mover/copiar/eliminar (acceso completo vs. parcial de Android 14+, con
opción de dar acceso completo) más **Ajustes → PERMISOS** con estado del
acceso y «Permitir administrar medios» (`MANAGE_MEDIA`, permiso especial
de galerías que se concede en Ajustes del sistema; con él, mover/eliminar
no pide confirmación por operación). No se pide acceso a todos los
archivos. La **v17** vuelve a la base de la **v12**, la versión que Tadeo confirmó que
sí sirve en su teléfono («usa esta version que si sirve y pon los ajustes que
faltaron»): toque de álbum/foto, identidad de álbum por `bucketId`,
`PinchGridView`, cajón y pastilla de scroll restaurados a su comportamiento
v12 exacto (verificado descompilando `GaleriaLG-v12.apk` con jadx), y se
descartan los cambios v13–v16 de esas capas (clave `pm/`, anti-doble-toque,
ripple, hijos no clicables, pellizco por intercepción, cajón sin animación,
pastilla con tap-atraviesa). Solo se agregan los ajustes pedidos después de
la v12: mover = copiar (colección correcta por tipo) + eliminar originales
con un consentimiento en lote (videos y selección mixta incluidos; si la
copia falla, el original no se toca; motivo en español), círculo girando
«Moviendo/Copiando… n de N», botón DETALLES en la selección dentro del
álbum con el diálogo exacto de la captura, y fuera «Dispositivos cercanos»
del cajón. Pictures/X y Movies/X se muestran como un solo álbum y al abrirlo
se incluyen ambos gemelos, sin cambiar la identidad `bucketId` de la v12.

El ZIP original (`LGLeonGallery.zip`) solo contenía recursos y un manifiesto
binario (`com.android.gallery3d`), sin código, por lo que no era posible
parchearlo. La **v2** rehace la interfaz según las capturas del usuario. La **v3** corrige
la navegación con botón de retroceso, reproduce videos con la app que elija
el usuario, quita Cronología/Recuerdos del cajón, agrega transiciones estilo
PowerPoint y usa el icono enviado por el usuario. La **v4** se llama solo
**Galería** (archivo `Galeria.apk`), usa el icono PNG con **fondo transparente**
enviado en `Galeria.zip`, muestra todos los álbumes del mismo tamaño y permite
**pellizcar la cuadrícula** para cambiar entre 2, 3 y 4 columnas. La **v5**
arregla el pellizco (en la v4 no funcionaba: los mosaicos clicables consumían
los toques y el detector nunca veía el segundo dedo; ahora `PinchGridView`
intercepta el gesto en `dispatchTouchEvent` y mide la distancia a mano, con
reacomodo en vivo siguiendo a los dedos, de **2 a 6 columnas** como la
galería LG original del video del usuario) y usa el nuevo icono collage
GALERIA con barra naranja. La **v6** iguala las capturas del interior de
álbum, el visor y el modo selección LG (ver abajo). La **v7** corrige el
blanco al entrar a selección (la v6 reconstruía toda la cuadrícula en cada
entrada/toque y las miniaturas nuevas quedaban esperando detrás de cargas
viejas; ahora la selección se actualiza en sitio con mosaicos reciclados),
pinta los seleccionados con **velo azul transparente al 60%** + ✓ blanco y
quita el lápiz ✎ de editar del visor. La **v8** corrige el blanco que
seguía dentro de álbumes al dar Mover/Copiar: `onResume()` recargaba y
reconstruía la cuadrícula en cada regreso (visor/cámara/compartir) y la
selección re-enlazaba todos los mosaicos con `notifyDataSetChanged()`,
volviendo a pedir miniaturas; ahora la selección se marca **en sitio**
sobre los mosaicos visibles (solo velo azul 60% + ✓, sin tocar las
miniaturas), no se recarga al reanudar salvo que el visor marque cambios,
Mover/Copiar desde el visor entra a selección sobre la cuadrícula ya
visible y `Media.thumb()` nunca borra la imagen actual mientras carga.
Además el visor gana **transición tipo hoja**: al deslizar izquierda/
derecha la foto/video sigue al dedo deslizándose con giro 3D
(`rotationY` + perspectiva), sombra y escala suave, y al soltar voltea
como hoja a la siguiente/anterior (con precarga de vecinas); con zoom
activo el arrastre sigue paneando y no cambia de hoja.
La **v9** corrige el blanco que seguía al seleccionar dentro de un álbum:
la captura del usuario mostraba la barra inferior (fondo gris `#E8ECF1`,
CANCELAR/MOVER a media pantalla) expandida a toda la pantalla y la
cuadrícula colapsada a altura cero, porque la barra era el tercer hijo de
la columna vertical (barra superior / contenido con peso / barra inferior);
ahora va **anclada al fondo** del `FrameLayout` raíz con **altura fija**
(64 dp) y el contenido recibe padding inferior cuando se muestra, así
nunca puede tapar los mosaicos. También se corrigió una recursión infinita
en `applyAlbumSelection()` y se agregó re-enlace defensivo si la
cuadrícula queda sin hijos teniendo datos. La primera miniatura ya no
queda gris: `Media.thumb()` reintenta los fallos (nunca los cachea) con
respaldos —`loadThumbnail` en tamaños menores, decodificación del flujo
con muestreo y orientación EXIF, y fotograma de video con
`MediaMetadataRetriever`—. Además, **scroll rápido estilo LG**: pastilla
verde azulado con ≡ en el borde derecho que aparece al deslizar
cuadrículas largas (álbumes y fotos/videos), se desvanece tras ~1.5 s y
al arrastrarla desplaza la lista proporcionalmente con burbuja de
posición (fecha o nombre de álbum).
La **v10** elimina el mosaico gris de la primera foto al entrar a un
álbum: era una carrera de primera carga (la portada se cacheaba a
420 px y la primera foto se pedía a 360 px, clave distinta = caché
fría); ahora hay una sola clave por elemento, cola de miniaturas con
prioridad (visibles primero) y **precarga** de la portada y las
primeras 12 fotos de cada álbum mientras se ve la pantalla Álbumes
(y 24 al abrir el álbum), así la primera foto ya está en caché.
Mover/Copiar ya no usa un diálogo de lista: muestra la pantalla
completa **«Seleccione el destino»** (captura LG) con barra pizarra,
icono de nuevo álbum 🖼+ arriba a la derecha y la cuadrícula de
álbumes; tocar un álbum ejecuta la operación y regresa con
confirmación, y retroceso vuelve a la selección. El icono abre el
diálogo **Nuevo álbum** de la captura (nombre sugerido «Álbum_1»,
«Álbum_2»… seleccionado, borde turquesa, CANCELAR/GUARDAR y teclado
abierto) y lo creado se usa como destino; el mismo diálogo lo usa
el menú ⋮ de Álbumes.

La **v11** corrige tres reportes de la v10 y agrega borrado permanente
opcional. (1) *Recuadro gris fantasma* al entrar a un álbum: la vista
reciclada conservaba el drawable anterior y el reintento de miniatura solo
ocurría si `drawable == null`, así que nunca reintentaba; además las
imágenes con transparencia dejaban ver el fondo gris del mosaico. Ahora el
mosaico es blanco, al reciclar se pone un marcador pizarra con glifo
(▦/▶, nunca gris vacío), la miniatura en caché se aplica síncrona, la
carga visible va con prioridad máxima y los fallos reintentan hasta 5
veces. (2) *Álbumes que no responden tras bajar/subir la lista*: la
pastilla de scroll rápido quedaba invisible con solo `alpha=0` pero
seguía consumiendo toques sobre el borde derecho; ahora invisible =
`GONE` y no tocable (la burbuja igual), el pellizco resetea su estado en
cada `ACTION_DOWN`/`ACTION_CANCEL` nuevo y la cuadrícula de álbumes tiene
respaldo `OnItemClick`/`OnItemLongClick`. (3) *Mover/Copiar con error*:
MediaStore rechaza fotos en `Movies/` (y puede rechazar videos en
`Pictures/`), así que la ruta destino se ajusta por tipo conservando el
nombre del álbum (`Pictures/<álbum>` fotos, `Movies/<álbum>` videos,
`DCIM/`/`Download/` se respetan); mover a la misma carpeta es no-op sin
pedir permiso; copiar limpia filas `IS_PENDING` huérfanas si falla y
verifica bytes/publicación; y todos los fallos reportan el **motivo real
en español** (incluido si el usuario no autorizó el
`createWriteRequest` que Android exige para modificar archivos que no
creó la app: sin tocar "Permitir" en ese diálogo, mover/renombrar no
puede completarse; copiar no necesita ese permiso). (4) *Eliminar*:
sigue yendo a la **papelera del sistema** (restaurable 30 días) por
defecto, con opción en Ajustes **«Eliminar permanentemente (sin
papelera)»** (`createDeleteRequest`, con confirmación del sistema y de
la app) aplicada en cuadrícula, álbumes y visor.

La **v12** corrige los reportes de la v11 y agrega ocultar álbumes.
(1) *Portadas que desaparecían al bajar/subir la lista de álbumes y no
dejaban seleccionar*: la precarga de 12 fotos por álbum inundaba la cola
de miniaturas, cada enlace encolaba duplicados para la misma uri, la
caché de 64 MB expulsaba las portadas de arriba y un retorno temprano
dejaba el marcador puesto para siempre tras reciclar la vista. Ahora las
portadas viven en una **caché fijada** propia (32 MB) y solo se precargan
portadas, la caché general sube a 128 MB con miniaturas de 360 px, las
cargas se **deduplican** por uri (las vistas esperan la misma tarea), la
pastilla de scroll deja de capturar toques en cuanto el scroll para, el
pellizco se resetea y los mosaicos visibles se re-enlazan al parar.
(2) *Download lento/con error al entrar*: la cuadrícula de fotos ahora es
**progresiva** (primer bloque de 240, más al acercarse al final), la
consulta ordena por `DATE_MODIFIED` y ya no se precargan decenas de
miniaturas por álbum; entrar a cualquier álbum muestra la cuadrícula de
inmediato. (3) *Eliminar*: los diálogos y resultados ya no dicen «mover
a la papelera», dicen **Eliminar / Eliminado(s)** (la papelera solo se
menciona en la explicación de Ajustes), y hay **transición al eliminar**:
los mosaicos seleccionados se encogen y desvanecen (~300 ms, se restauran
si se cancela en el diálogo del sistema) y en el visor la hoja se encoge
y la siguiente entra deslizándose. (4) *Ocultar álbumes*: nueva opción en
el menú ⋮ de Álbumes con la misma selección azul 60% + ✓ y barra
CANCELAR/OCULTAR; los ocultos desaparecen de la cuadrícula (solo dentro
de la app, persistente) y se muestran de nuevo con «Mostrar álbumes
ocultos» en el mismo menú o en Ajustes. (5) *Borrar álbumes* usa ahora
exactamente la interfaz de selección de Mover/Copiar: «Selec. todo»,
contador, velo azul 60% + ✓ blanco grande y barra inferior gris
CANCELAR/BORRAR (sin el ☐ de esquina ni la barra pizarra anterior).

La **v13** corrige los reportes de la v12. (1) *A veces tocar un álbum no
lo abría ni seleccionaba*: había doble manejo de toque (mosaico y
cuadrícula), hijos del mosaico que podían quedarse con el toque, el velo
del cajón capturando toques mientras salía y popups fantasma; ahora hay
**un solo camino de toque** (OnItemClick/OnItemLongClick de la
cuadrícula, mosaicos e hijos no clicables), el cajón saliente no captura
toques y la pastilla de scroll desvanecida tampoco. (2) *Mover/Copiar
solo funcionaba con fotos, los videos no cambiaban de álbum*: Android
obliga a guardar fotos en `Pictures/<álbum>` y videos en
`Movies/<álbum>` con `BUCKET_ID` distinto, así que existían dos álbumes
gemelos con el mismo nombre y el video quedaba en el de `Movies/`, no en
el que el usuario abría; ahora `Pictures/X` y `Movies/X` se agrupan como
**el mismo álbum**, la copia de video guarda duración/dimensiones y el
mover verifica que la ruta realmente cambió. (3) *Círculo girando*:
diálogo modal con spinner verde azulado y «Moviendo…/Copiando… n de N»
durante mover/copiar (fuera del hilo UI; se oculta para el diálogo de
permiso de Android y reaparece al reintentar). (4) *Detalles desde la
cuadrícula*: la selección por presión larga dentro de un álbum trae botón
**DETALLES** que abre el diálogo exacto de la captura LG (Título, Día y
hora, Tipo, Duración, Resolución, Tamaño, Ruta, OK), no el menú/detalles
del álbum.

La **v14** sale de una auditoría de código de las rutas de la v13 (sin
prueba en teléfono todavía). (1) *Cajón saliente*: `disableTouches()` no
impedía que el `ScrollView` del panel consumiera toques mientras el cajón
salía; ahora el velo devuelve `false` en `dispatchTouchEvent` al cerrar.
(2) *Pastilla de scroll*: un tap sobre el mosaico que queda bajo la
pastilla ahora lo abre/selecciona (antes se lo quedaba la pastilla), y
arrastrarla en álbumes por bloques (Download) expande los bloques hasta
la posición pedida en vez de quedarse en los primeros 240. (3) *Pellizco*:
parar el scroll ya no cancela un pellizco activo. (4) *Mover con respaldo
copiar+papelera*: se manda a la papelera solo el original cuya copia sí
se hizo (antes los primeros N), cancelar la papelera ya no cuenta doble
y el círculo de Moviendo cuenta igual que Copiando, también en el
reintento tras el permiso. (5) *Destino no primario* (p. ej.
`Android/media/.../WhatsApp Images/`): MediaStore lo rechazaba siempre;
ahora se guarda en `Pictures/<álbum>` o `Movies/<álbum>` conservando el
nombre. (6) Al volver del diálogo de permiso ya no se reconstruye
«Seleccione el destino» detrás del círculo girando.
La **v15** simplifica la pila táctil tras el reporte de que en v14 ya
ningún álbum abría: `PinchGridView` ya no sobrescribe
`dispatchTouchEvent` (un dedo pasa intacto; solo intercepta con dos
dedos), el cajón se quita sin animación de salida que capture toques,
la pastilla de scroll pasa a `GONE` de inmediato al ocultarse y no
quedan overlays transparentes de pantalla completa. Mover cambia de
estrategia: copiar al destino (colección correcta por tipo, bytes
verificados) y eliminar los originales con un solo consentimiento en
lote de Android, en vez de actualizar `RELATIVE_PATH` (que fallaba
según carpeta origen/destino: unas fotos sí, otras no, videos no).
Si la copia de un elemento falla, su original no se elimina. Se quita
«Dispositivos cercanos» del cajón (con su sección SERVICIO, pantalla y
referencias en Ayuda): el cajón queda Álbumes, Videos, Favoritos.
Lista de regresión en `REGRESION.md`.

## Interfaz (según capturas)
- Tema claro, barra superior azul pizarra (`#42577A`) con ☰, título, cámara y ⋮.
- **Inicio «Álbumes»**: cuadrícula uniforme, todos los álbumes del mismo
  tamaño (portada, ▶ si es video, conteo y nombre abajo a la izquierda),
  3 columnas por defecto y divisores blancos.
- **Pellizcar para cambiar columnas** (2 a 6, en vivo siguiendo a los
  dedos, como la galería LG original): juntar los dedos encoge los mosaicos
  y caben más columnas; abrirlos los agranda y caben menos. Funciona en
  Álbumes y en la cuadrícula de fotos/videos (interior de álbum, Videos y
  Favoritos); cada cuadrícula recuerda su ajuste por separado y también se
  puede cambiar en Ajustes (2–6).
- **Dejar presionado un álbum**: diálogo con el nombre del álbum y opciones
  **Compartir / Borrar / Detalles** (todas funcionales).
- **Menú ⋮**: Nuevo álbum, Borrar, Ocultar álbumes, Mostrar álbumes
  ocultos (si hay alguno), Establecer álbum preferido, Exhibir
  archivos bloqueados, Ajustes, Ayuda.
  - *Nuevo álbum*: diálogo LG con nombre sugerido «Álbum_1»… + selector de fotos; copia a `Pictures/<nombre>`.
  - *Borrar / Ocultar álbumes*: selección múltiple de álbumes igual que
    la de fotos (Selec. todo, contador, velo azul 60% + ✓, barra
    CANCELAR/BORRAR u OCULTAR). Ocultar es solo dentro de la app.
  - *Álbum preferido*: se elige en la cuadrícula de todos los álbumes
    con la selección azul 60% + ✓ (única, CANCELAR/GUARDAR) y queda fijo
    al principio (★), del mismo tamaño que los demás.
  - *Archivos bloqueados*: los bloqueados (desde el visor o dejando
    presionada una foto) se ocultan salvo que se active esta opción (🔒).
  - *Ajustes*: estado del acceso a fotos/videos, **clasificar por más
    recientes / más antiguos** (aplica a álbumes, videos y favoritos),
    mostrar álbumes ocultos, exhibir bloqueados, duración de videos y
    columnas de cuadrícula de álbumes y de fotos/videos (2–6). Sin
    «administrar medios» ni opción de borrado: mover/eliminar se
    autoriza manualmente y Borrar elimina permanentemente (v33, sin
    papelera).
  - *Ayuda*: explicación de gestos y menús.
- **Cajón ☰**: TIPO DE VISUALIZACIÓN (Álbumes, Videos),
  MI ÁLBUM (Favoritos).
  - *Videos*: solo videos; al tocar uno, Android pregunta qué reproductor
    usar y si dejarlo por defecto (ya no se reproducen dentro de la app).

## Limitaciones
- Sin SmartShare, nube LG, DRM ni framework `com.lge.*`.
- El bloqueo de archivos es dentro de esta app: otras apps aún pueden verlos.
- Sin editor completo (recorte/filtros/collage); solo girar y guardar copia.
- Favoritos y bloqueados son propios de la app, no se sincronizan.
- APK firmado con clave de depuración (misma clave que v1: se instala como
  actualización). Para publicar hace falta clave de release.
- No probado en dispositivo/emulador en la VM; verificar en el teléfono.

## Compilar
Sin Gradle: `aapt2 + javac + d8 + zipalign + apksigner`. Requiere JDK 17 y
Android SDK (`platforms;android-36`, `build-tools;36.0.0`) en `../android-sdk`
(o define `ANDROID_SDK` y `JAVA_HOME`).

```bash
./build.sh
# genera Galeria.apk, GaleriaLG-Android16.apk y GaleriaLG-v44.apk (versión 44.0)
```

## Instalar
Copia el APK al teléfono (Android 10+) y ábrelo, o `adb install
Galeria.apk`. Pedirá permiso para ver fotos y videos.

## v40 (2026-12-29)
- Transición al abrir videos HORIZONTAL: la pantalla se desliza a la
  izquierda (~220 ms); fuera el giro 3D de v39 que se veía trabado.
- Vistas previas rápidas como antes de v38: miniatura de MediaStore
  (`loadThumbnail`, 360px) aunque afuera se vea borrosa; dentro del
  visor la foto sigue a calidad original.
- Título del visor en dos líneas («1 / 141» / nombre completo, tamaño
  autoajustable) y sin contorno blanco solo en esa parte; la estrella
  de favorito bajó para no tapar la flecha de regreso.

## v41 (2026-12-29)
- Paginador real de 3 páginas recicladas como el video de Tadeo:
  actual y vecina lado a lado siguiendo el dedo, confirmación al
  instante con rebase de offset, asentado agarrable a mitad de
  camino para pasar páginas muy rápido sin trabarse ni regresarse.
- Arrastre en coordenadas crudas de pantalla (antes locales: se
  cancelaban al trasladarse la página, causa del trabado).
- Sin movimientos erróneos: fuera onFling duplicado, bloqueo de
  dirección, con zoom solo paneo, pellizco cancela la página,
  doble toque no cambia de página.
- Vecinas en vista previa; calidad original al asentarse.
- Flecha de regreso azul rey, papelera roja; resto como v37.

## v42 (2026-12-29)
- Fondo del visor NEGRO siempre (videos y fotos, vertical y
  horizontal): causa del blanco, `Media.thumbAttempt` ponía fondo
  blanco a la vista y nunca lo quitaba; ahora transparente y las
  páginas/ventana del visor en negro.
- Abrir un video pasa TODOS los videos del álbum en orden + índice
  (extras uris/titles/index y ClipData con permiso de lectura de
  cada URI) para que el reproductor siga con el siguiente del álbum.
- Colores del visor: girar MORADO, recortar ROSA, compartir VERDE
  OSCURO, tres puntos AZUL (flecha azul rey y papelera roja de v41).
- Toques del centro al volver del visor: limpieza en onResume de
  cajón saliente sin terminar (hijos clicables), popup, pastilla/
  burbuja de scroll rápido y gesto de la cuadrícula; re-enlace de
  mosaicos visibles con listeners frescos.

## v43 (2026-12-29)
- Colores al entrar a un álbum (marcas del usuario): regreso VERDE,
  cámara ROJA, compartir NARANJA, papelera CIAN, tres puntos MORADO.
- Interfaz principal: menú ⋮ fondo ROSA CLARO (antes blanco), cámara
  ROJA, tres puntos VERDE, tres líneas (☰) MORADO.
- Ayuda: fondo ROJO OSCURO, texto blanco sin contorno.
- Videos que no reproducían: la lista completa del álbum en el Intent
  (URIs+títulos+ClipData) puede pasar el límite Binder en álbumes
  grandes y morir sin abrir. Ahora ventana de máx. 200 videos
  alrededor del tocado, títulos recortados a 80, y si el lanzamiento
  aún falla, respaldo con solo el video tocado. Siguiente del álbum
  se conserva dentro de la ventana.
- Transición al tocar un video: GIRATORIA (giro 360° sobre el eje
  vertical encogiendo a 0.15, ~420 ms) y aparece el reproductor;
  al volver, pantalla normal sin giro/escala residual.

## v44 (2026-12-29) — compatibilidad Android 10 en adelante
Tadeo confirmó la v43 («ya quedaron las 2») y pidió compatibilidad
desde Android 10 hasta Android 17 y futuros sin cambiar nada de la
interfaz ni el funcionamiento. minSdk 33 -> 29 (Android 10),
target/compileSdk 36 (Android 16), mismo paquete y clave: instala
como actualización y conserva ajustes. Sin cambios visuales.

| Android | Permiso de medios | Borrar/escribir ajenos | Retroceso |
|---|---|---|---|
| 10 (API 29) | READ/WRITE_EXTERNAL_STORAGE + legacy | delete directo + consentimiento por elemento (RecoverableSecurityException) o SAF | onBackPressed |
| 11-12 (API 30-32) | READ_EXTERNAL_STORAGE | diálogo en lote createDelete/WriteRequest | onBackPressed |
| 13 (API 33) | READ_MEDIA_IMAGES/VIDEO | diálogo en lote | predictivo |
| 14-16 (API 34-36) | + acceso parcial VISUAL_USER_SELECTED | diálogo en lote | predictivo |
| 17+ (futuro) | target 36; sin garantía hasta probarlo en ese sistema | idem | idem |

- Auditoría de bytecode contra api-versions.xml del SDK: las únicas
  referencias >API 29 son WEBP_LOSSY, StorageVolume.getDirectory,
  createDelete/WriteRequest y overrideActivityTransition, todas
  protegidas por versión en `Compat.java` (o ya lo estaban).
- La limpieza de .trashed solo aplica en Android 11+ (la papelera
  del sistema no existe en Android 10).
- APK en el repo: `releases/Galeria-v44.apk.b64` (el conector de
  GitHub solo sube texto; decodificar con `base64 -d` para obtener
  el APK instalable). SHA-256 del APK en `releases/README.md`.
- Android 10-12 sin probar en dispositivo (Tadeo prueba 13 y 16).

## v47.0 — papelera negra principal, sync favoritos
- Icono papelera NEGRO en barra principal (Álbumes/Videos/Favoritos): Álbumes entra a selección Borrar álbumes; Videos/Favoritos a selección Borrar elementos.
- Causa sync: canonicalFav revisaba segmento -2 ("media") en vez de -3 ("video/images"); URI external_primary no coincidía con external. Corregido; favoritos viejos canonicalizados al leer. Sin GitHub.

## v48.0 (2026-12-29)
- Favoritos del Reproductor por tres vías: `FavoritesProvider` sin restricción por paquete y con `commit()`, `FavoritesReceiver` por broadcast explícito, y lectura del archivo compartido `Download/LGApps/favoritos.txt` en `favorites()`.
- Papelera negra en barra principal (v47) se conserva. Sin subir a GitHub.

## v49.0 (2026-12-29)
- Videos copiados por PC a Pictures/<carpeta>/<subcarpeta> no aparecían:
  no indexados en MediaStore.Video. Al cargar se pide escaneo de
  Pictures/Movies/DCIM/Download (máx. 1/min) y al terminar se recarga
  una vez. Respaldo MediaStore.Files (video por tipo/mime/extensión,
  rutas anidadas, MATCH_PENDING incluido), álbum = subcarpeta.
  Sin fecha de toma usa max(DATE_MODIFIED, DATE_ADDED). Sin GitHub.
