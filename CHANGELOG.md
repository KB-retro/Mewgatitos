# Changelog

## 0.4.0 (Mewgatitos)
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
