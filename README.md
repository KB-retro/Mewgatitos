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

*English: [README.en.md](README.en.md) · Deutsch: [README.de.md](README.de.md) (textos del port original, sin las novedades de Mewgatitos)*

> **Mewgatitos** es un proyecto independiente basado en el port original
> [zwaetschge/mewgenics-android](https://github.com/zwaetschge/mewgenics-android) (licencia MIT). Créditos y
> fuentes completas en [Créditos y fuentes originales](#créditos-y-fuentes-originales).

## Qué añade Mewgatitos

| Versión | Novedades principales |
|---|---|
| 0.6.0 | Pausa real en el menú rápido, filtros LCD y TV retro, saltar la intro, uso de memoria, icono redondo |
| 0.5.0 | Lanzador animado, gestos (zoom y cámara), botones en pantalla, copias de partidas, ahorro de batería |
| 0.4.0 | Menú rápido, contador de FPS, logros, mando, vibración, sin franjas negras, arreglos de la auditoría |
| 0.3.0 | Lanzador en español con opciones, filtros, táctil preciso, idioma del juego |

Historial completo: [CHANGELOG.md](CHANGELOG.md).

### Lanzador
- En español, a pantalla completa (sin barras de Android), con tu ilustración de fondo animada (zoom y paneo
  lentos, brasas encendidas) y un botón **JUGAR** que late.
- Accesos: Opciones, Partidas (copias de seguridad), Logros, Importar datos del juego, Ayuda y Salir.
- **Opciones a pantalla completa**, con las secciones en una columna: Juego, Pantalla, Gráficos, Controles,
  Mando y Rendimiento. Se guardan en el teléfono. Botón «Restaurar valores recomendados», con un perfil
  propio para **MediaTek Dimensity** (p. ej. 8300): 900p, 60 FPS, nitidez y núcleos rápidos.
- **Copias de seguridad** de partidas, ajustes del juego y logros en un ZIP; al restaurar, lo actual se aparta
  en lugar de borrarse.
- Icono adaptativo: toma la forma de tu lanzador de Android (redondo, cuadrado…).

### Opciones
| Sección | Opciones |
|---|---|
| Juego | Saltar el vídeo de introducción · idioma del juego (automático = el del teléfono, o uno de los 10 que trae el juego) · qué hace el botón Atrás · contador de FPS |
| Pantalla | Resolución de renderizado (automática, 540p–1440p, nativa) · **sin franjas negras** · relación de aspecto (automática o forzar 16:9, 16:10, 3:2, 4:3 con bandas o estirada) · límite de FPS |
| Gráficos | Filtro e intensidad · calidad de texturas y de formas vectoriales · antialiasing · ruido y grano · viñeteado · tamaño de textos emergentes y barra de estado |
| Controles | Zona muerta del toque · asistente de confirmación · pellizcar = zoom · dos dedos = cámara · mantener pulsado = clic derecho · botones en pantalla · vibración |
| Mando | Sensibilidad del cursor y de la cámara · zona muerta de los sticks |
| Rendimiento | Ahorro de batería · uso de memoria (normal, baja, mínima) · núcleos rápidos · rendimiento sostenido |

### Durante la partida
- **Menú rápido con el botón Atrás**: pausa el juego de verdad (lógica, sonido y reloj congelados) y se adapta
  al ancho de la pantalla. Acciones: Continuar, menú del juego (guardar y salir), logros, copia de seguridad,
  volver al lanzador y salir. Ajustes al momento: filtro, intensidad, FPS, vibración y contador.
- **Filtros de imagen**: nitidez, suavizado FXAA, líneas de escaneo, colores vivos, modo nocturno,
  nitidez + colores vivos, **LCD** y **TV retro** (pantalla curvada).
- **Táctil preciso para los combates por casillas**: el temblor del dedo dentro de la zona muerta se ignora, el
  «soltar» cae donde el «pulsar», el segundo toque para confirmar se ajusta a la casilla del primero y los
  arrastres empiezan donde tocó el dedo.
- **Gestos**: pellizcar = zoom, arrastrar con dos dedos = mover la cámara, tocar con dos dedos = clic derecho.
- **Botones en pantalla** opcionales: clic derecho en el siguiente toque, vista táctica y terminar turno.
- **Logros**: no hay Steam en Android, así que se guardan en el teléfono (con aviso y vibración al
  desbloquear uno). No aparecen en tu cuenta de Steam. La lista completa (281 logros, con nombre y
  descripción en español, % de jugadores y los ocultos sin revelar) va dentro del APK: la compilación la lee una
  vez de la Web API pública de Steam (`tools/fetch_achievements.py`); la app no se conecta a Internet. Las copias de seguridad incluyen el
  progreso de los logros.
- **Trucos** (opción del lanzador, desactivada por defecto): el menú rápido gana un botón «Trucos» con los
  comandos de desarrollo que el propio juego trae dentro: ganar el combate, eliminar enemigos, recargar
  acciones, equipo aleatorio, ocultar la interfaz; monedas, comida y objetos en la expedición; muebles,
  amistad máxima y casa al máximo; desbloquear clases, contenido y progreso. Solo se activan los que valen
  en la pantalla actual, y los que no se pueden deshacer piden confirmación. Los desbloqueos cuentan como logros.
- **Mando**: el menú rápido se maneja con cruceta/stick, A y B; Atrás o Home del mando lo abren (consolas
  como el Odin 2 Portal).
- **Sin franjas negras**: el juego original encaja la imagen en 16:9 y pone franjas en pantallas de otra forma;
  Mewgatitos activa el modo del motor en el que la imagen toma la forma real de la pantalla.
- **Ahorro de batería**: baja a 30 o 20 FPS mientras no tocas la pantalla.

### Arreglos respecto al port original
- En OpenGL ES, el juego crea al empezar cada combate un lienzo RGBA16F con datos de 8 bits que ES rechaza:
  ese lienzo se quedaba vacío. Ahora se sube en un formato válido.
- El idioma del juego siempre era inglés (la API de Steam simulada respondía «english»).
- Rendimiento en pantallas de 120 Hz: el juego se dibujaba a 120 FPS aunque su lógica va a 60.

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

Las novedades de Mewgatitos se prueban en el host de depuración de Linux con la misma ruta de gráficos y táctil
que Android (menú, mapa, combate, casa, ajustes del juego, filtros, pausa, gestos, saltar la intro) y en un
teléfono con MediaTek Dimensity 8300.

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
arrastrar (gatos a la casa, objetos), toque con dos dedos = clic derecho, pellizcar = zoom, arrastrar con dos
dedos = cámara, botón Atrás = menú rápido (o el menú de pausa del juego, según las opciones). Opcional: mantener
pulsado = clic derecho y botones en pantalla.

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
  clic derecho con dos dedos o pulsación larga y arrastres; pellizco → rueda del ratón (zoom del juego) y dos
  dedos → stick derecho de un mando virtual (cámara).
- **Pausa** (`runtime/src/gl_bridge.c`): el hilo del juego se detiene al final del fotograma, el audio se pausa
  y el reloj que ve el juego (QueryPerformanceCounter, GetTickCount, ticks de SDL) descuenta el tiempo pausado.
- **Sin franjas negras**: el motor ajusta su lienzo a 16:9 mientras un indicador de su objeto global está
  activo; el runtime lo desactiva en cada fotograma (detalles en `port/RECOMP_STATUS.md`).
- **Saltar la intro** (`runtime/src/k32_file.c`): el runtime sabe qué entrada de `resources.gpak` lee el juego;
  cuando empieza a sonar la cinemática inicial mantiene pulsado «saltar», como haría el jugador.
- **Trucos** (`runtime/src/trucos.c`): el juego trae su consola de desarrollo (glaiel::DebugConsole)
  apagada; cada escena registra en ella sus comandos. El runtime la toma de la búsqueda que hacen las escenas,
  la mantiene apagada y cerrada (no reacciona al teclado) y ejecuta los comandos con el propio ejecutor de
  la consola desde el hilo del juego.
- **Logros** (`runtime/src/steam.c`): la interfaz ISteamUserStats simulada guarda logros y estadísticas en
  `files/user/logros.txt`.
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

## Créditos y fuentes originales

- **Port original para Android**: [zwaetschge/mewgenics-android](https://github.com/zwaetschge/mewgenics-android)
  de zwaetschge (MIT). Mewgatitos parte de su versión 0.2.2: recompilación estática, runtime Win64, puente
  SDL/OpenGL ES, lanzador y app. Sus textos originales están en [README.en.md](README.en.md) y
  [README.de.md](README.de.md), y su registro de pruebas en [`port/RECOMP_STATUS.md`](port/RECOMP_STATUS.md).
- **Mewgenics**: © Glaiel Games / Edmund McMillen y Tyler Glaiel. El juego no está incluido; este proyecto no
  está afiliado ni respaldado por ellos.
- **Herramientas y bibliotecas** (detalle y licencias en [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)):
  [pcrecomp](https://github.com/sp00nznet/pcrecomp) (traductor x86-64 → C), [SDL 3](https://github.com/libsdl-org/SDL),
  [glslang](https://github.com/KhronosGroup/glslang), [SPIRV-Cross](https://github.com/KhronosGroup/SPIRV-Cross),
  [miniz](https://github.com/richgel999/miniz), [stb_dxt](https://github.com/nothings/stb),
  [bcdec](https://github.com/iOrange/bcdec) y el registro de OpenGL de Khronos (`gl.xml`).
- **Mewgatitos** (port de la versión de Android): **@Cerebrosolido** — lanzador, opciones, filtros, táctil,
  gestos, menú rápido, logros, copias, workflow de GitHub Actions y arreglos descritos arriba.

## Licencia

El código de este repositorio tiene licencia MIT (ver [`LICENSE`](LICENSE)); se conserva el aviso de copyright
del autor original. Componentes de terceros y sus licencias: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
El juego, su código y sus datos no están cubiertos y siguen siendo propiedad de sus dueños.
