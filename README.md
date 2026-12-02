# Mewgatitos – Mewgenics para Android (compílalo tú mismo)

Port para Android (arm64) de la versión de PC de **Mewgenics**, hecho mediante **recompilación estática**
del `Mewgenics.exe` de Steam (x86-64, Win64): el código máquina se traduce a C por adelantado y se
compila de forma nativa con el NDK de Android. Funciona sobre un pequeño runtime Win64 propio con SDL3 y
OpenGL ES — sin emulador, sin Wine, sin Box64.

**Aquí no hay APK precompilado ni nada del juego.** El APK lo compilas tú a partir de **tu propia** copia
de Steam: la compilación traduce tu `Mewgenics.exe` en tu máquina. Este repositorio solo contiene
herramientas, el runtime y ajustes de traducción (nada de código del juego). La app lee los datos del juego
(`resources.gpak`) de tu copia en el dispositivo. El APK que compiles contiene código recompilado de tu EXE,
así que es para ti, no para compartir. Mewgenics es © Glaiel Games / Edmund McMillen y Tyler Glaiel; este
proyecto no está afiliado ni respaldado por ellos.

*English: [README.en.md](README.en.md) · Deutsch: [README.de.md](README.de.md) (versiones originales, sin las novedades de Mewgatitos)*

## Novedades de Mewgatitos

Este proyecto parte del port original y añade:

- **Lanzador en español** con opciones de configuración, guardadas en el dispositivo:
  - **Idioma del juego**: automático (el del teléfono), español, inglés, francés, alemán, italiano,
    portugués (Brasil), ruso, coreano, japonés, chino simplificado, o elegirlo dentro del juego.
  - **Pantalla**: resolución de renderizado (automática, 540p, 720p, 900p, 1080p, 1440p o nativa),
    **relación de aspecto** (automática: el juego se adapta a la forma de cada pantalla sin estirar ni recortar; o forzar 16:9, 16:10, 3:2 o **4:3** con bandas negras o estirada) y
    **límite de FPS** (30, 45, 60 o sin límite; la pantalla baja a esa frecuencia para ahorrar batería).
  - **Gráficos**: calidad de texturas, calidad de formas vectoriales y antialiasing del juego.
  - **Filtros de imagen**: nitidez adaptativa, suavizado FXAA, CRT / líneas de escaneo, colores vivos,
    modo nocturno y nitidez + colores vivos, con intensidad ajustable.
  - **Controles táctiles**: zona muerta, asistente de confirmación, mantener pulsado = clic derecho y
    vibración al tocar.
  - **Mando**: sensibilidad del cursor (stick izquierdo) y de la cámara (stick derecho), zona muerta.
  - **Vibración**: desactivada, suave, media o fuerte (al tocar y al desbloquear logros).
  - **Rendimiento**: usar solo los núcleos rápidos y modo de rendimiento sostenido.
  - Contador de FPS opcional sobre el juego.
- **Sin franjas negras**: el juego original encaja la imagen en 16:9 y pone franjas en pantallas de otra forma
  (arriba y abajo en 16:10, a los lados en móviles 20:9). El motor tiene un modo en el que el lienzo toma la
  forma de la ventana; el runtime lo activa (opción «Llenar la pantalla sin franjas negras», activada por
  defecto): la imagen llena la pantalla sin estirar ni recortar y la interfaz se ancla a los bordes.
- **Lanzador animado** con la ilustración de fondo, brasas, opciones por pestañas y copias de seguridad de
  las partidas (ZIP).
- **Gestos**: pellizcar = zoom, arrastrar con dos dedos = cámara; **botones en pantalla** opcionales (clic
  derecho, vista táctica, terminar turno); **ahorro de batería** (baja los FPS si no tocas la pantalla).
- **Filtros**: nitidez, FXAA, líneas de escaneo, colores vivos, nocturno, nitidez + vivos, LCD y TV retro
  (pantalla curvada).
- **Saltar la introducción** al arrancar y **uso de memoria** ajustable (normal, baja, mínima).
- **Menú rápido con el botón Atrás** durante el juego (pausa el juego de verdad): filtro e intensidad, límite de FPS, contador de FPS,
  vibración, logros y acceso al menú de pausa del juego; los cambios se aplican al momento.
- **Logros**: no hay Steam en Android, así que el runtime guarda en el teléfono los logros que desbloquea el
  juego (y las estadísticas de las que dependen). Se ven en el lanzador (🏆) y en el menú rápido, y aparece
  un aviso al desbloquear uno.
  - Botón «Restaurar valores recomendados», con un perfil propio para **MediaTek Dimensity** (por ejemplo,
    el Dimensity 8300): 900p, 60 FPS, filtro de nitidez y núcleos rápidos.
- **Táctil más preciso para combates por casillas**:
  - Un toque cuenta exactamente donde pusiste el dedo: el temblor dentro de la zona muerta se ignora y
    el «soltar» cae en el mismo punto que el «pulsar».
  - El **asistente de confirmación** hace que el segundo toque (confirmar movimiento) caiga en la misma
    casilla que el primero (vista previa) si está cerca, para no marcar la casilla de al lado.
  - Un arrastre siempre empieza donde tocó el dedo.

## Capturas

<table>
  <tr>
    <td width="50%"><img src="docs/images/battle-fold8.jpg" alt="Combate con vista previa del movimiento en un Galaxy Z Fold8, 120 fps"><br><sub>Combate con vista previa del movimiento en un Galaxy Z Fold8 (interfaz en alemán), 120 fps</sub></td>
    <td width="50%"><img src="docs/images/battle-alley.jpg" alt="Combate en The Alley"><br><sub>Combate en The Alley (Galaxy Tab S8 Ultra)</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/images/house.jpg" alt="La casa: crianza, terminar el día, la caja de aventura"><br><sub>La casa: crianza, terminar el día, la caja de aventura</sub></td>
    <td width="50%"><img src="docs/images/map-alley.jpg" alt="Mapa de aventura"><br><sub>Mapa de aventura</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/images/collars.jpg" alt="Equipar collares de clase arrastrando"><br><sub>Collares de clase, equipados arrastrando con el dedo</sub></td>
    <td width="50%"><img src="docs/images/main-menu.jpg" alt="Menú principal"><br><sub>Menú principal</sub></td>
  </tr>
</table>

## Estado

Jugable. Verificado en dispositivo: arranque, menús, partidas guardadas, el combate tutorial, eventos del
mapa, inventario, combate contra jefe, la casa (crianza, terminar el día / noche / día siguiente, gatitos),
aventuras con collares de clase y equipo, suspender/reanudar, «Guardar y salir». Detalles y pruebas:
[`port/RECOMP_STATUS.md`](port/RECOMP_STATUS.md).

| Dispositivo | GPU | Resultado |
|---|---|---|
| Galaxy Tab S8 Ultra (Android 16) | Adreno 730 | 60–120 fps |
| Galaxy Z Fold8 (Android 17) | Adreno 840 | 120 fps |

Requisitos: Android 10 o superior en arm64, OpenGL ES 3.1, unos 8 GB de RAM o más (el juego usa unos 3,5 GB
con el perfil de poca memoria integrado) y unos 6 GB libres para los datos del juego.

## Compilar

Necesitas la versión de Steam para la que se hizo este port: `Mewgenics.exe` **1.1.21239**, SHA-256
`4127cd6a792ae528bca6f65a8873dd61789591937d87656c2b586a5e30eb77ea`
(otras versiones no funcionarán sin rehacer los ajustes específicos de cada versión). Docker y unos 20 GB de disco.

```sh
git clone <este repositorio> mewgatitos && cd mewgatitos
docker build -t mewgenics-build docker/                     # herramientas + SDK/NDK de Android
docker run --rm -v "$PWD":/w -v "/ruta/a/steamapps/common/Mewgenics":/game:ro \
  mewgenics-build tools/build.sh /game/Mewgenics.exe
```

`tools/build.sh` descarga las fuentes de terceros con versión fijada (`tools/fetch_deps.sh`), cataloga y
traduce el ejecutable a C (`gen/`, unas 56.000 funciones), compila todo para arm64 (30–60 minutos la primera
vez) y genera `out/Mewgenics-Android-<versión>.apk`. Para firmar con tu propia clave, define
`MEW_KEYSTORE`, `MEW_KEYSTORE_PASSWORD`, `MEW_KEY_ALIAS` y `MEW_KEY_PASSWORD` (pásalas con `-e`).

### Compilar con GitHub Actions

El workflow [`APK`](.github/workflows/apk.yml) compila y firma el APK en GitHub con **tu** EXE. Necesita tres
secretos en Settings → Secrets and variables → Actions → Repository secrets:

| Secreto | Qué es |
|---|---|
| `MEW_EXE_URL` | Enlace de descarga de tu `Mewgenics.exe` (vale un enlace de Dropbox) |
| `MEW_SIGN_PASSWORD` | Contraseña de la clave de firma (`android/signing/mewgatitos.jks.enc`) |
| `MEW_ZIP_PASSWORD` | Contraseña del ZIP cifrado en el que se entrega el APK |

Se lanza solo con cada cambio de código en `main`, o a mano en Actions → «APK» → «Run workflow». El APK sale
en «Artifacts» como `Mewgenics-APK-cifrado`: un ZIP con AES-256 (ábrelo, por ejemplo, con ZArchiver). Así ni el
APK ni el código traducido del juego quedan a la vista aunque el repositorio sea público.

## Instalar y jugar

1. `adb install -r out/Mewgenics-Android-<versión>.apk`
2. Pon `Mewgenics.exe` y `resources.gpak` (5,1 GB) de tu carpeta de Steam en el dispositivo: o bien en el
   lanzador con «Importar datos del juego» (elige la carpeta de Mewgenics), o copiando los dos archivos a
   `Android/data/ch.plum.mewgenics/files/game/` o a `Android/obb/ch.plum.mewgenics/`.
3. Abre «Mewgenics», ajusta las opciones si quieres y pulsa «Jugar». El primer arranque genera los atlas de
   texturas (unos 30 s).

**Controles táctiles**: toque = clic (en una casilla de combate, el primer toque muestra el camino y el
segundo lo confirma, como el «pasar el ratón y luego hacer clic» del juego), arrastrar con un dedo =
arrastrar (gatos a la casa, objetos), toque con dos dedos = clic derecho, botón Atrás de Android = Escape
(menú de pausa). Opcional: mantener pulsado = clic derecho.

Con la resolución automática, el juego se renderiza a un máximo de 1920 px de ancho y se escala a la
pantalla. En Android se fuerza un perfil de poca memoria en `settings.txt` (calidad de texturas y de formas
vectoriales del lanzador, caché de sonido más pequeña, sin MSAA salvo que lo actives), porque algunos
fabricantes cierran las apps en primer plano que pasan de unos 4 GB de memoria anónima.
Las partidas se guardan en `Android/data/ch.plum.mewgenics/files/user/`.

### Consejos para MediaTek Dimensity (p. ej. 8300) y GPUs Mali

- Usa «Restaurar valores recomendados»: 900p, 60 FPS, nitidez al 40 % y núcleos rápidos.
- Si se calienta o va a tirones: baja a 720p, activa el «Modo de rendimiento sostenido» o limita a 45 FPS.
- Deja las texturas en «Baja» si el teléfono tiene 8 GB de RAM.

## Cómo funciona

- **Traducción**: `generate64` de [pcrecomp](https://github.com/sp00nznet/pcrecomp) (versión fijada, más
  [`tools/patches/pcrecomp-mewgenics.patch`](tools/patches/pcrecomp-mewgenics.patch)) convierte cada función
  en C; `tools/directcalls.py` y `tools/shadowcpu.py` generan llamadas directas y mantienen los registros en
  variables locales para ganar velocidad.
- **Runtime** (`runtime/src`): cargador PE en la base preferida, TEB/PEB/TLS, la parte de kernel32 que usan
  el CRT y el juego, stubs de la interfaz Win32, stubs de la API de Steam (no hay Steam en Android), printf
  con argumentos variables de Win64 y sustitutos nativos del código de biblioteca más usado (miniz, stb_dxt).
- **SDL**: el juego enlaza SDL 3.2.12 de forma estática *con dynapi*; el runtime responde a
  `SDL_DYNAPI_entry` y llena su tabla de saltos con thunks hacia el SDL3 real de Android.
- **OpenGL → GLES**: 3.293 thunks de GL generados (`gl.xml` de Khronos); los shaders GLSL 150 se traducen a
  ESSL 3.10 en tiempo de ejecución con glslang + SPIRV-Cross; las texturas DXT se decodifican a RGBA8; las
  diferencias de blit, capacidades y formatos se resuelven en `gl_es.c`.
- **Filtros** (`runtime/src/postfx.c`): con un filtro activo, el framebuffer por defecto del juego se
  redirige a uno fuera de pantalla y al final de cada fotograma una pasada a pantalla completa lo dibuja con
  el shader del filtro. El límite de FPS se aplica en el intercambio de buffers.
- **Táctil** (`runtime/src/sdl_bridge.c`): toque → ratón, con zona muerta, asistente de confirmación,
  clic derecho con dos dedos o pulsación larga y arrastres.
- **App Android** (`android/`): lanzador (importar datos, opciones) y una actividad SDL que aplica la
  relación de aspecto y la resolución.

Estructura del repositorio: `runtime/` runtime Win64 · `tools/` catálogo, pasadas de traducción,
generadores y scripts de compilación · `config/` ajustes por versión · `host/` host de depuración para
Linux · `android/` la app · `docker/` imagen de compilación · `port/RECOMP_STATUS.md` estado/pruebas ·
`AGENTS.md` notas para desarrolladores.

## Desarrollo

Un host de depuración para Linux (Xvfb + Mesa, GL de escritorio o GLES) ejecuta el mismo runtime y el mismo
código traducido: `tools/build_host_deps.sh`, `tools/build_stale.sh`, `tools/hostlink.sh` y después
`GAME_DIR=/ruta/a/Mewgenics tools/hostrun.sh <nombre> <segundos>`. Los interruptores de depuración (variables
de entorno `W64_*`: trazas, comprobación de errores de GL, perfilador, entrada por script, captura de
fotogramas) y el flujo de trabajo con dispositivos están en [`AGENTS.md`](AGENTS.md).

Variables nuevas de Mewgatitos (las pone el lanzador; también sirven en el host):
`W64_POSTFX=<modo>[:<intensidad>]`, `W64_FPS_LIMIT`, `W64_SETTINGS="clave=valor;…"`, `W64_TOUCH_SLOP_PX`,
`W64_TOUCH_SNAP_PX`, `W64_TOUCH_SNAP_MS`, `W64_TOUCH_LONGPRESS_MS`, `W64_BIGCORES=1`, `W64_NOLETTERBOX=1`,
`W64_STEAM_LANG`, `W64_STICK_SENS`, `W64_CAM_SENS`, `W64_STICK_DEADZONE`, `W64_TOUCH_ZOOM`, `W64_TOUCH_PAN`,
`W64_FPS_IDLE`, `W64_IDLE_SECS`, `W64_SKIP_INTRO`, `W64_TEX16`; depuración: `W64_VPLOG=1` (rectángulos de
viewport/blit y de dónde se crean los lienzos 16:9), `W64_POSTFX_AT=<fotograma>:<modo>:<fuerza>`, `W64_POSTFX_CYCLE=<inicio s>:<cada s>` (recorre todos los filtros), `W64_PAUSE_TEST=<s>:<s>`,
`W64_GPAKLOG=1` (qué entrada de resources.gpak lee el juego en cada fotograma);
entrada de prueba: `wheel x y n`, `pinch x y separación`, `rstick x y`, `mdown/mup`, `rdown/rup`, `kdown/kup Tecla`.

## Licencia

El código de este repositorio tiene licencia MIT (ver [`LICENSE`](LICENSE)); se conserva el aviso de copyright
del autor original. Componentes de terceros y sus licencias: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
El juego, su código y sus datos no están cubiertos y siguen siendo propiedad de sus dueños.
