# Changelog

## 0.8.7
Mejoras traídas (o adaptadas) del port original, zwaetschge/mewgenics-android 0.2.3-0.2.4:
- Steam: el «Steam» falso decía que tenías un amigo y su nombre volvía vacío (NULL): el juego se cerraba al
  listar amigos. Ahora 0 amigos y nombres nunca vacíos.
- Lluvia y combates más fluidos y con menos calor:
  - cada copia de imagen (glBlitFramebuffer) preguntaba a la GPU por errores y la hacía esperar; ahora solo
    la primera vez por cada imagen de origen (para detectar el caso con antialiasing);
  - reserva templada de memoria: hasta 16 bloques liberados de ≤ 2 MB (16 MB en total) se guardan para
    reutilizarlos en vez de devolverlos al sistema y volver a pedirlos en cada fotograma.
- El juego va en su propio proceso («:game»): cerrarlo o un fallo ya no se lleva el lanzador, y volver a
  jugar arranca limpio. Opciones compartidas entre los dos procesos, «Salir» cierra ambos y un fallo del
  juego se muestra al volver al lanzador.
- Táctil: tres dedos en la pantalla = vista táctica mientras se mantienen (botón central del ratón).
- Partidas del PC (Steam) en el lanzador (Juego → Partidas): importar steamcampaign01-03.sav al hueco que
  elijas (la partida que hubiera se guarda en saves/backups; la cuenta de Steam se adapta) y exportar una
  partida como .sav para el PC (con tu cuenta de Steam del PC si ya importaste alguna). Si el juego está
  abierto, avisa y lo cierra antes de importar.

## 0.8.6
- Menú rápido: nueva ficha «🖐 Botones: sí/no» que enciende o apaga al momento los botones extra en pantalla
  (clic derecho, vista táctica, terminar turno). Con trucos las acciones quedan en dos filas de 4, sin hueco.
- La tecla F8 (terminar turno) queda asignada siempre, para que el botón funcione aunque se active a mitad de
  partida.

## 0.8.5
- Menú rápido adaptable a cualquier pantalla (4:3, 16:10, 16:9, 19.5:9, 20:9, 21:9…): mide el área real (sin
  la cámara frontal), elige cuántas acciones caben por fila (filas equilibradas, 7 → 4 + 3), pone los ajustes
  en dos columnas cuando hay sitio y escala todo para que el panel quepa entero en la altura sin desplazarse.
  Acciones como fichas (icono sobre el nombre), botón ✕ para el táctil, el chip de logros abre la lista y una
  línea de ayuda con los botones del mando. Se rehace solo si cambia el tamaño de la ventana.
- Mando en el menú con ajustes en dos columnas: ◀ ▶ pasa de un ajuste a otro, Ⓐ entra en el ajuste y ◀ ▶ lo
  cambia (Ⓐ o Ⓑ para salir; arriba/abajo también).
- Botón del menú rápido en pantalla (☰) para jugar solo con el táctil: aparece cuando no hay ningún mando
  (se esconde y aparece al conectar o quitar uno), en la franja negra izquierda en móviles alargados, en la
  franja de arriba en 4:3 / 16:10 y en la esquina superior izquierda en 16:9; se puede arrastrar y recuerda el
  sitio. Opción en Táctil → Botones en pantalla: Automático (sin mando) / Siempre / Nunca.
- Táctil:
  - el asistente de confirmación «Normal (5 mm)» que venía por defecto atraía al toque anterior los toques en
    la casilla o el botón de al lado (los toques caían donde no se tocaba); ahora por defecto es «Suave (3 mm)»
    y se migra quien lo tenía en Normal;
  - si se perdía el levantar de un dedo, el contador de dedos se quedaba alto y dejaban de funcionar el
    pellizco y el toque con dos dedos; se recalcula con lo que ve SDL en cada toque nuevo;
  - un levantar pendiente de tragar (clic derecho con dos dedos o pulsación larga) ya no se come el soltar
    del toque siguiente (el botón se quedaba pulsado y arrastraba);
  - dos dedos: el gesto es o pellizco (zoom) o arrastre (cámara) según lo que se mueva primero; antes
    hacía las dos cosas a la vez y la cámara se deslizaba al hacer zoom, y la cámara ya no salta al empezar.

## 0.8.4
- Vibración en consolas (RG477M y demás Anbernic, Retroid, AYN/Odin, Ayaneo…): su motor de masa giratoria no
  llega a moverse con pulsos de 60-110 ms (el del móvil sí); el de los logros (220 ms) se nota. En esas
  consolas cada golpe vibra 150-200 ms con fuerza alta. El registro técnico cuenta las vibraciones enviadas
  (`rumbles N (failed M)` en la línea `[audio] level`).

## 0.8.3
- Vibración: mover un gato también es una habilidad (DefaultMove / BasicJump) y su sonido de llegada hacía
  vibrar. El gancho lee el nombre de la habilidad de su nodo GON (`[habilidad+0x28]+0x88`) y no vibra con
  las de movimiento; ataques y hechizos siguen vibrando (comprobado en el combate del tutorial en el host).

## 0.8.2
- Vibración del juego: el detector por energía del sonido seguía el ritmo de la música (grabado y
  analizado en el host), así que se desactiva (`W64_HAPTIC_AUDIO=1` lo vuelve a encender). Ahora se engancha
  la función del juego que reproduce el sonido de cada habilidad (0x140034ED0, llamada desde
  `Ability::QueueSoundEvent`): cada ataque o hechizo que suena vibra, más fuerte si el evento es un golpe,
  explosión o muerte. El registro técnico lista los primeros eventos y cuenta los totales.

## 0.8.1
- Vibración del juego en la RG477M: la llamada a Java desde el hilo de audio buscaba la actividad en cada
  golpe; ahora la actividad se registra al arrancar (referencia global) y el hilo de audio se enlaza a Java
  una vez. Pulsos más largos (60–160 ms): los motores de las portátiles no se notan por debajo. Umbral de
  volumen más bajo. El registro técnico cuenta los golpes detectados y los fallos de la llamada.

## 0.8.0
- Vibración del juego: Mewgenics nunca hace vibrar un mando (ninguna llamada de vibración en el ejecutable),
  así que el reenvío de la 0.7.9 no hacía nada. Ahora el dispositivo vibra con los golpes y explosiones
  detectados en el sonido del juego (subida brusca de la energía en graves frente a su media; como mucho
  cada 200 ms). Opción «Vibración del juego» en el lanzador y el menú rápido.
- Lanzador: fuera el botón de logros duplicado en la pestaña Juego (ya tienen su pestaña).

## 0.7.9
- Imagen: el juego se ve siempre en su proporción original con sus propias franjas negras. Fuera las opciones
  de relación de aspecto, estirar y «llenar sin franjas».
- Filtros: fuera el LCD. «TV retro» mucho más nítido (menos curvatura y desenfoque de color, con nitidez).
- Vibración del juego: cuando el juego hace vibrar el mando (golpes, explosiones) vibra el dispositivo.
  Nueva opción «Vibración del juego» (también en el menú rápido, al momento).
- Lanzador: secciones reordenadas (Juego, Imagen, Táctil, Mando, Vibración, Rendimiento, Logros, Créditos),
  lista de secciones desplazable; con el mando cada sección empieza arriba y el elemento elegido se ve
  entero con su título. Fondo distinto según la forma de la pantalla (4:3, 16:9, 21:9).
- Logros rediseñados: cabecera con progreso, tarjetas por logro (conseguidos en dorado con fecha, el resto
  con su rareza) y ventana propia; el menú rápido muestra el recuento.

## 0.7.8
- Mali (RG477M y otros MediaTek): fondos, escenarios y casi todas las imágenes salían blancos o planos. Las
  coordenadas de cada imagen del atlas van en un búfer de textura que el juego rellena después de crearlo;
  el controlador seguía leyendo la copia vacía. Tras cada escritura en ese búfer se vuelve a enlazar la vista
  (`W64_TBO_REATTACH=0` lo desactiva). Verificado en la RG477M (Mali-G615).
- Diagnóstico: el registro técnico incluye el contenido de ese búfer, y las capturas de diagnóstico se toman
  más tarde (fotogramas 600, 1800 y 3600) para que salgan ya dentro del juego.

## 0.7.7
- Pantallas más alargadas de 2:1 (20:9, 21:9, p. ej. Pixel): «Llenar la pantalla sin franjas negras» viene
  desactivado por defecto (también se desactiva una vez al actualizar). Los menús y combates del juego están
  dibujados en 16:9 y con la forma de la pantalla se veían los fondos cortados. En pantallas normales no cambia.

## 0.7.6
- Pixel (Tensor, ANGLE sobre PowerVR): la pantalla parpadeaba con grano verde y rosa, fallo del búfer de la
  ventana y no del dibujo del juego. La superficie declara ahora formato RGBA_8888 explícito (en todos los
  dispositivos) y en los Tensor la imagen se genera siempre al tamaño de la pantalla (sin búfer reducido
  que escale el compositor).

## 0.7.5
- Diagnóstico: en ANGLE leer la superficie de la ventana devuelve basura (las capturas de la 0.7.4 salían
  igual en todas las pantallas). Además de esa captura se guarda `diag_N_juego`: la imagen del juego en el
  framebuffer propio justo antes de pintarla en la ventana.

## 0.7.4
- Pixel 10/11 (ANGLE sobre PowerVR): el diagnóstico de la 0.7.3 mostró que el atlas de sprites llega bien a
  la GPU y que lo que se estropea es la imagen final (a un cuarto de tamaño, repetida, con bloques y rayas).
  Con ANGLE el juego ya no copia su imagen a la pantalla con glBlitFramebuffer: la copia va a una textura
  propia y un pase de shader sencillo la pinta en la ventana (`W64_PRESENT_QUAD=0/1` lo fuerza).
- Diagnóstico: capturas a los fotogramas 300, 600 y 1000 (el Pixel se bloqueaba antes del 2400).

## 0.7.3
- Menú rápido con mando: el botón seleccionado de la fila de acciones se resalta con su propio fondo
  (más claro, borde dorado y algo más grande); el marco por encima no se veía en esos botones.
- Diagnóstico de gráficos para Mali y ANGLE: a los 10, 40 y 100 s de juego el runtime anota el estado del
  atlas de sprites (niveles, filtros y si sus capas tienen contenido) y guarda una captura pequeña, que
  «Guardar registro técnico» incluye. Se registran también las primeras subidas de texturas DXT.

## 0.7.2
- Gráficos en Mali (Dimensity) y en ANGLE/PowerVR (Pixel): el juego deja sus texturas 2D, de array y de búfer
  en la misma unidad (0) sin asignar unidades a los samplers. Adreno, Mesa y los drivers de PC eligen la
  textura por el tipo de sampler; Mali y ANGLE no (faltaban texturas o salían rayas). Ahora el array y el
  búfer se reflejan en las unidades 13 y 14 y los shaders traducidos las leen ahí
  (`W64_NO_UNITMIRROR=1` desactiva el reflejo para depurar).
- Menú rápido con mando: izquierda/derecha cambian el ajuste seleccionado directamente y A pasa al
  siguiente valor (antes solo cambiaban en modo edición y parecía que no respondían). Al abrirse con un
  mando conectado, la selección aparece en «Continuar».

## 0.7.1
- Trucos: activados por defecto (0.7.0 los dejaba apagados) y el menú rápido se rehace si cambias la opción
  con el juego abierto; el runtime los tiene siempre preparados.
- Menú rápido con mando: al abrirse suelta el foco de la entrada de texto de SDL (un método de entrada activo
  se quedaba con la cruceta) y apunta las teclas que recibe en `mando.log`.
- Gráficos en OpenGL ES 3.2: los shaders se traducen a ESSL 3.20 (búferes de texturas sin extensiones
  `GL_EXT_*`). El registro guarda la GPU, sus límites y extensiones, los shaders que no compilan o enlazan
  y los primeros errores GL por fotograma.
- Lanzador: «Guardar registro técnico» (Inicio → Si algo falla) junta `runtime.log`, el `debug.log` del juego
  y `mando.log` en un archivo de texto.

## 0.7.0
- Trucos: opción «Activar trucos» en el lanzador (Inicio). El menú rápido gana el botón «🎲 Trucos» con los
  comandos de desarrollo del propio juego, agrupados: Combate (ganar, eliminar enemigos, recargar acciones,
  equipo aleatorio, ocultar interfaz), Expedición (+100 monedas, +50 comida, objetos aleatorios), Casa
  (mueble aleatorio o raro, amistad máxima, casa al máximo) y Progreso (todas las clases, todo el contenido,
  todos los desbloqueos, saltar el tutorial). Solo se pueden pulsar los que valen en la pantalla actual; los
  que no se pueden deshacer o pasan el día piden confirmación.
- Runtime: `runtime/src/trucos.c` (consola del juego mantenida apagada y cerrada: Enter y Escape no la abren).

## 0.6.5
- Logros: la lista muestra solo el nombre; al pulsarlo (o con A en el mando) se despliega la descripción. Los ocultos no la revelan. Quitado el % de jugadores.

## 0.6.4 (Mewgatitos)
- Logros: la lista completa (281) sale de la Web API pública de Steam (IPlayerService/GetGameAchievements):
  nombre interno exacto, nombre y descripción en español, % de jugadores y si es oculto. Los ocultos se ven
  como «Logro oculto» hasta desbloquearlos. La página de la comunidad cambió de formato y ya no traía la lista.
- Actions: un push nuevo cancela la compilación anterior.

## 0.6.3 (Mewgatitos)
- Arreglado: al pulsar Jugar la app se cerraba (la pantalla completa se aplicaba antes de que SDL preparase
  su ventana; ahora justo después).
- Mando en el lanzador: navegación con reglas fijas (arriba/abajo en orden dentro de cada columna, derecha
  entra en las opciones, izquierda o B vuelve a las secciones, L1/R1 cambian de sección, recorrer las
  secciones las abre). Stick fluido en lanzador y menú rápido: un paso al empujar y repetición constante.
- Ajustes «◀ ▶» con mando: A entra a editar (marco blanco), izquierda/derecha cambian el valor, A o B
  terminan; sin editar, izquierda/derecha se mueven entre opciones. En el lanzador y en el menú rápido.
- Calidad gráfica: izquierda/derecha recorren los cuatro perfiles.
- Lanzador: sección «Créditos» (juego: Edmund McMillen y Tyler Glaiel, © Glaiel Games; recompilación
  original: zwaetschge; port de Android: @Cerebrosolido; herramientas y bibliotecas).
- Menú rápido con mando: la selección la lleva el propio menú (fila y columna), así que se puede recorrer
  todo, también la fila de acciones, aunque antes se haya tocado la pantalla; «Continuar» ya no es naranja
  para que el halo se vea.
- Menú rápido rediseñado para 16:9 y 4:3: acciones en rejilla (6 por fila en pantallas anchas, 3 en
  estrechas) y ajustes en lista (nombre a la izquierda, selector ancho a la derecha), sin textos cortados.
- Selección con mando: solo el halo, sin zoom (las filas anchas se salían de su sitio y la animación iba a
  tirones).
- Rendimiento: subsección «Calidad gráfica» con cuatro perfiles (Ligero, Normal, HD, Máximo) que ajustan
  resolución, FPS, texturas, formas, antialiasing, efectos, memoria, filtro y ahorro de una vez.
- Si la app se cierra por un error, se guarda en `files/user/fallo.txt` y el lanzador lo muestra (con botón
  Copiar) la próxima vez.

## 0.6.2 (Mewgatitos)
- Botón Atrás en consolas Android con mando integrado (Odin 2 Portal): abre el menú rápido aunque llegue
  desde el mando; también el botón Home/Mode del mando.
- Menú rápido manejable con el mando: cruceta o stick para moverse, A para pulsar, B para cerrar, con
  marco visible en el elemento seleccionado.
- Logros integrados: la lista completa (título, descripción, % de jugadores) se mete en el APK al compilarlo
  (`tools/fetch_achievements.py`); la app no se conecta a Steam ni pide Internet. Se desbloquean
  internamente y la copia de seguridad guarda su progreso. El texto no se guarda en el repositorio.
- Barras de Android: el juego arranca ya a pantalla completa (antes la imagen quedaba encogida con bandas
  negras arriba y abajo hasta abrir los ajustes del juego); se vuelven a ocultar al volver al frente.
- Mando: los desplegables y el deslizador se cambian por selectores «◀ valor ▶» (cruceta, stick o A);
  marco de selección nuevo (borde redondeado con brillo y zoom suave) en el lanzador y el menú rápido; en
  el lanzador A pulsa y B vuelve.
- Botones para restablecer: «↺ Restablecer» en el menú rápido (filtro, intensidad, FPS, vibración y
  contador) y «Restablecer esta sección» en cada sección de opciones del lanzador.
- Selección con mando: sin el recuadro blanquecino de Android, solo el halo naranja.


## 0.6.0 (Mewgatitos)
- El menú rápido pausa el juego de verdad (lógica, sonido y reloj del juego congelados) y se adapta al ancho
  de la pantalla sin desplazarse; botones Lanzador y Salir; sin textos explicativos.
- Botón Atrás: también por la vía de Android 13+ (OnBackInvokedCallback) y al pulsar, no al soltar.
- Filtros: se quitan los seis especiales; nuevos LCD y TV retro (pantalla curvada, máscara de sombra,
  esquinas redondeadas); el CRT se llama «Líneas de escaneo».
- Saltar el vídeo de introducción (opción, activada): el runtime detecta cuándo empieza a sonar y mantiene
  pulsado «saltar» como haría el jugador.
- Uso de memoria: Normal / Baja / Mínima (texturas RGBA4).
- Lanzador: sin barras de Android, botón Salir, opciones a pantalla completa con las secciones a la
  izquierda; icono adaptativo (redondo).


## 0.5.0 (Mewgatitos)
- Lanzador nuevo: ilustración de fondo con zoom y paneo lentos, brasas animadas, botón «JUGAR» que late,
  accesos con icono y panel de opciones que entra deslizando, organizado en pestañas (Juego, Pantalla,
  Gráficos, Controles, Mando, Rendimiento).
- Menú rápido rediseñado (acciones a la izquierda, ajustes en vivo a la derecha) con animación de apertura.
- Arreglado: el botón Atrás del teléfono no abría el menú rápido (se confundía con el botón de un mando).
- Gestos: pellizcar = zoom (rueda del juego), arrastrar con dos dedos = mover la cámara (stick derecho de un
  mando virtual), tocar con dos dedos sin moverlos = clic derecho.
- Botones en pantalla opcionales: clic derecho para el siguiente toque, vista táctica (mantener) y terminar
  turno (F8, asignada sola en los controles del juego).
- Copias de seguridad de las partidas (ZIP) desde el lanzador y el menú rápido; restaurar aparta las actuales.
- Ahorro de batería: 30 o 20 FPS mientras no tocas la pantalla.
- Seis filtros especiales nuevos: película antigua, cómic, pesadilla tóxica, resplandor mágico, cuento pastel
  y tinta en blanco y negro.
- Filtro CRT: las líneas de escaneo ahora sobreviven al escalado de la imagen a la pantalla.


## 0.4.0 (Mewgatitos)
- Auditoría:
  - Combate en OpenGL ES: el juego crea un lienzo RGBA16F con datos de 8 bits (válido en GL de escritorio,
    rechazado por ES): la textura quedaba sin memoria, su framebuffer incompleto (`glClear` → 0x506) y lo que
    el juego dibujaba en él se perdía. Ahora se sube como HALF_FLOAT/FLOAT (error de la versión original).
  - Filtros: si el lienzo fuera de pantalla falla (p. ej. al volver de segundo plano) el juego vuelve a la
    ventana real en vez de dibujar donde no se ve; si Android recrea el contexto GL, los objetos del filtro
    se recrean.
  - Estadísticas de Steam: se escriben en StoreStats (o cada 60 s) en vez de en cada cambio.
  - El botón Atrás/Select de un mando va al juego, no al menú rápido.
- Gráficos: ruido y grano, parpadeo del viñeteado (efectos a pantalla completa) y tamaño de textos emergentes
  y de la barra de estado; por defecto «como en el juego».
- Sin franjas negras: el motor encajaba el lienzo en 16:9 (byte +0xD9F del objeto global, leído por
  0x1409B5DC0); el runtime lo desactiva y la imagen toma la forma de la pantalla. Opción en el lanzador.
- Menú rápido con el botón Atrás (filtro, intensidad, límite y contador de FPS, vibración, logros, menú de
  pausa del juego) con cambios en vivo; contador de FPS opcional.
- Logros: el runtime guarda logros y estadísticas de Steam en `files/user/logros.txt`; lista en el lanzador
  y en el menú rápido, aviso y vibración al desbloquear.
- Mando: sensibilidad del stick izquierdo (cursor) y derecho (cámara), zona muerta.
- Vibración con intensidad ajustable.
- Proporción distinta de la pantalla: bandas negras o estirar; tocar fuera del panel de opciones lo cierra.
- Filtro CRT: ahora sí dibuja las líneas de escaneo.


## 0.3.0 (Mewgatitos) — 2026-11-30
- Lanzador en español con opciones: resolución de renderizado, relación de aspecto (16:9, 16:10, 3:2, 4:3),
  límite de FPS, calidad de texturas / formas vectoriales / antialiasing, filtros de imagen (nitidez, FXAA,
  CRT, colores vivos, modo nocturno), controles táctiles y rendimiento. Valores recomendados por dispositivo
  (perfil MediaTek Dimensity).
- Táctil más preciso: zona muerta en milímetros, el «soltar» cae donde el «pulsar», asistente de
  confirmación para la segunda pulsación en combate, pulsación larga = clic derecho (opcional), vibración.
- Runtime: filtros de imagen en una pasada final (`W64_POSTFX`), limitador de FPS (`W64_FPS_LIMIT`) y la
  pantalla pide esa frecuencia, ajustes del juego desde el lanzador (`W64_SETTINGS`), hilo del juego en los
  núcleos rápidos (`W64_BIGCORES`).
- Idioma del juego desde el lanzador (por defecto, el del teléfono): el juego trae español y
  otros 9 idiomas, pero el runtime siempre decía «english».
- README en español.

## 0.2.2 — 2026-11-24
- DXT texture atlases are decoded to RGBA8 on every OpenGL ES driver. Drivers that expose S3TC
  (Adreno 840, Galaxy Z Fold8) showed battles without floor and with broken scenery, because the
  game allocates compressed atlases with `glTexImage3D`, which ES does not allow.

## 0.2.1
- "Save and Quit to Desktop" exits cleanly (two CRT atexit thunks were missing from the lift).
- x87 control-word instructions of the CRT are handled.
- Game data is also found in the app's OBB folder (`Android/obb/ch.plum.mewgenics/`).

## 0.2.0
- Renders at up to 1920 px width and lets the compositor scale (storage/inventory screens 22 → 60+
  fps on a 2960×1848 tablet); launcher option for full resolution.
- Reliable finger drags (cats, items, collars), first tap previews / second tap confirms.
- Relaunching from the home screen returns to the running game.
- Short-lived game threads free their memory.
- Lifter: functions after `ret`/`int3` padding are found (fixed a crash in the first battle).

## 0.1.0
- First Android build: boot, menus, saves, map, first battle; low-memory profile and memfd arena so
  the game stays under vendor memory limits; GLSL 150 → ESSL translation; DXT decode; touch → mouse.
