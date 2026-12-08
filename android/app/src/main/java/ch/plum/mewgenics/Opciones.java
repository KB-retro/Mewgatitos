package ch.plum.mewgenics;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Locale;

/** Launcher options: names shown to the player, stored values and what they mean for the runtime. */
final class Opciones {
    private Opciones() {}

    static final String PREFS = "mewgenics";

    // keys
    static final String RES = "resolucion", ASPECTO = "aspecto", FPS = "fps";
    static final String TEXTURAS = "texturas", VECTORES = "vectores", AA = "antialias";
    static final String FILTRO = "filtro", FILTRO_FUERZA = "filtro_fuerza";
    static final String ZONA_MUERTA = "zona_muerta", ASISTENTE = "asistente", PULSACION_LARGA = "pulsacion_larga", VIBRACION = "vibracion";
    static final String NUCLEOS = "nucleos_rapidos", SOSTENIDO = "rendimiento_sostenido";
    static final String IDIOMA = "idioma";
    static final String CONTADOR_FPS = "contador_fps", BOTON_ATRAS = "boton_atras";
    /** on-screen quick-menu button: 0 = when no controller is connected, 1 = always, 2 = never */
    static final String BOTON_MENU = "boton_menu";
    static final String[] BOTON_MENU_NOMBRES = { "Automático (sin mando)", "Siempre", "Nunca" };
    static final String SENS_STICK = "sens_stick", SENS_CAMARA = "sens_camara", ZONA_STICK = "zona_stick";
    static final String VIB_NIVEL = "vib_nivel", VIB_LOGROS = "vib_logros", VIB_JUEGO = "vib_juego";
    /** the original game fits its picture into 16:9 with black bars; off = the picture takes the screen's shape */
    static final String SIN_FRANJAS = "sin_franjas";
    static final String SALTAR_INTRO = "saltar_intro", MEMORIA = "memoria";
    /** cheats: the game's own developer console, reachable from the quick menu */
    static final String TRUCOS = "trucos";
    static final String[] MEMORIA_NOMBRES = { "Normal", "Baja (unos 300 MB menos)", "Mínima (texturas ligeras, se nota en la imagen)" };
    /** touch gestures and on-screen buttons; battery saver */
    static final String GESTO_ZOOM = "gesto_zoom", GESTO_CAMARA = "gesto_camara", BOTONES = "botones_pantalla", AHORRO = "ahorro";
    static final String[] AHORRO_NOMBRES = { "Desactivado", "30 FPS si no tocas la pantalla en 4 s", "20 FPS si no tocas la pantalla en 4 s" };
    static final int[] AHORRO_FPS = { 0, 30, 20 };

    /** game settings that are left alone unless chosen here (index 0 = "como en el juego") */
    static final String RUIDO = "ruido", VINETA = "vineta", ESCALA_TEXTOS = "escala_textos", ESCALA_BARRA = "escala_barra";
    static final String[] EFECTO_NOMBRES = { "Como en el juego", "Desactivado (más rápido)", "Bajo", "Normal" };
    static final String[] EFECTO_VALORES = { null, "none", "low", "normal" };
    static final String[] VINETA_NOMBRES = { "Como en el juego", "Bajo (más rápido)", "Normal" };
    static final String[] VINETA_VALORES = { null, "low", "normal" };
    static final String[] ESCALA_NOMBRES = { "Como en el juego", "100 %", "125 %", "150 %", "175 %", "200 %" };
    static final String[] ESCALA_VALORES = { null, "1", "1.25", "1.5", "1.75", "2" };

    /** controller: stick sensitivity in percent (100 = the game's own) */
    static final String[] SENS_NOMBRES = { "50 %", "75 %", "100 % (original)", "125 %", "150 %", "200 %" };
    static final int[] SENS_VALORES = { 50, 75, 100, 125, 150, 200 };
    static final String[] ZONA_STICK_NOMBRES = { "Ninguna", "5 %", "10 % (mandos con deriva)", "15 %", "20 %" };
    static final int[] ZONA_STICK_VALORES = { 0, 5, 10, 15, 20 };
    /** vibration strength (amplitude 1..255) */
    static final String[] VIB_NOMBRES = { "Desactivada", "Suave", "Media", "Fuerte" };
    static final int[] VIB_AMPLITUD = { 0, 60, 140, 255 };
    static final String[] ATRAS_NOMBRES = { "Abre el menú rápido (filtros, FPS…)", "Abre el menú de pausa del juego" };
    static final String CONFIGURADO = "configurado_v1";

    // ----------------------------------------------------------------- choices
    /** Render resolution by the short side of the image; 0 = automatic (max 1920 px wide), -1 = native. */
    static final String[] RES_NOMBRES = { "Automática (máx. 1920 px de ancho)", "540p (máximo rendimiento)", "720p", "900p",
            "1080p", "1440p", "Nativa (la más nítida, la más lenta)" };
    static final int[] RES_VALORES = { 0, 540, 720, 900, 1080, 1440, -1 };

    static final String[] ASPECTO_NOMBRES = { "Automática: se adapta a tu pantalla (recomendada)", "Forzar 16:9", "Forzar 16:10", "Forzar 3:2", "Forzar 4:3" };
    static final String AJUSTE = "ajuste";
    /** how a different aspect ratio meets the screen */
    static final String[] AJUSTE_NOMBRES = { "Bandas negras (sin deformar)", "Estirar a toda la pantalla" };
    static final float[] ASPECTO_VALORES = { 0f, 16f / 9f, 16f / 10f, 3f / 2f, 4f / 3f };

    static final String[] FPS_NOMBRES = { "30 FPS (ahorro de batería)", "45 FPS", "60 FPS (recomendado)", "Sin límite" };
    static final int[] FPS_VALORES = { 30, 45, 60, 0 };

    /** settings.txt texture_scale_big */
    static final String[] TEXTURAS_NOMBRES = { "Baja (0,5 · menos memoria)", "Media (0,75)", "Alta (1,0 · necesita mucha RAM)" };
    static final String[] TEXTURAS_VALORES = { "0.5", "0.75", "1" };

    /** settings.txt curve_resolution: larger = coarser vector shapes, less memory */
    static final String[] VECTORES_NOMBRES = { "Baja (más rápido)", "Media", "Alta (bordes más suaves)" };
    static final String[] VECTORES_VALORES = { "2.5", "1.75", "1" };

    /** settings.txt antialias (MSAA of the game's own render targets) */
    static final String[] AA_NOMBRES = { "Desactivado", "2x MSAA", "4x MSAA" };
    static final String[] AA_VALORES = { "0", "2", "4" };

    /** runtime W64_POSTFX mode */
    static final String[] FILTRO_NOMBRES = { "Ninguno", "Nitidez", "Suavizado (FXAA)", "Líneas de escaneo", "Colores vivos",
            "Modo nocturno", "Nitidez + colores vivos", "TV retro" };
    /** runtime mode of each entry above (7 = LCD was removed in 0.7.9) */
    static final int[] FILTRO_MODOS = { 0, 1, 2, 3, 4, 5, 6, 8 };
    static int modoFiltro(Context c) { return FILTRO_MODOS[clamp(get(c, FILTRO), FILTRO_MODOS.length)]; }

    /** dead zone in millimetres: a finger that stays inside is a tap where it landed */
    static final String[] ZONA_NOMBRES = { "Pequeña (1,5 mm)", "Normal (3 mm)", "Grande (5 mm)" };
    static final float[] ZONA_VALORES = { 1.5f, 3f, 5f };

    /** confirm assist radius in millimetres (second tap snaps onto the first) */
    static final String[] ASISTENTE_NOMBRES = { "Desactivado", "Suave (3 mm)", "Normal (5 mm)", "Fuerte (7 mm)" };
    static final float[] ASISTENTE_VALORES = { 0f, 3f, 5f, 7f };

    /** Game language: Steam API name + the game's own code (data/text/combined.csv columns). */
    static final String[] IDIOMA_NOMBRES = { "Automático (idioma del teléfono)", "Español", "English", "Français", "Deutsch",
            "Italiano", "Português (Brasil)", "Русский", "한국어", "日本語", "简体中文", "Elegir dentro del juego" };
    static final String[] IDIOMA_STEAM = { null, "spanish", "english", "french", "german", "italian", "brazilian", "russian",
            "koreana", "japanese", "schinese", null };
    static final String[] IDIOMA_CODIGO = { null, "sp", "en", "fr", "de", "it", "pt-br", "ru", "ko", "ja", "zh-cn", null };

    /** index into IDIOMA_* for the language chosen (automatic = the phone's), -1 = leave it to the game */
    static int idiomaEfectivo(Context c) {
        int i = clamp(get(c, IDIOMA), IDIOMA_NOMBRES.length);
        if (i == IDIOMA_NOMBRES.length - 1) return -1;
        if (i > 0) return i;
        String l = Locale.getDefault().getLanguage();
        switch (l) {
            case "es": return 1;
            case "fr": return 3;
            case "de": return 4;
            case "it": return 5;
            case "pt": return 6;
            case "ru": return 7;
            case "ko": return 8;
            case "ja": return 9;
            case "zh": return 10;
            default: return 2;
        }
    }

    // ----------------------------------------------------------------- storage
    private static Boolean sAlargada;
    /** Screen longer than 2:1 (20:9, 21:9 phones): menus and fights are drawn for 16:9 and look cut off there. */
    static boolean pantallaAlargada(Context c) {
        try {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            ((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            int a = Math.max(dm.widthPixels, dm.heightPixels), b = Math.min(dm.widthPixels, dm.heightPixels);
            return b > 0 && a > 2.0f * b;
        } catch (Throwable t) { return false; }
    }
    /* The launcher and the game run in two processes (the game in ":game"): each keeps its own copy of the
     * options in memory. MODE_MULTI_PROCESS makes every call check the file and reload it if the other
     * process wrote it (deprecated, but still does exactly that for a small file like this one). */
    @SuppressWarnings("deprecation")
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS); }

    /** First start: the recommended values for this device (an old "full resolution" choice is kept). */
    static void asegurar(Context c) {
        SharedPreferences p = prefs(c);
        if (sAlargada == null) sAlargada = pantallaAlargada(c);
        if (p.getBoolean(CONFIGURADO, false)) {
            // 0.8.5: the confirm assist "Normal (5 mm)" pulled taps on a neighbouring tile or button onto
            // the previous tap; the default is now "Suave (3 mm)"
            if (!p.getBoolean("asistente_085", false)) {
                SharedPreferences.Editor e = p.edit().putBoolean("asistente_085", true);
                if (p.getInt(ASISTENTE, 1) == 2) e.putInt(ASISTENTE, 1);
                e.apply();
            }
            // 0.7.9: the LCD filter (index 7) is gone and "TV retro" moved from 8 to 7; the aspect options
            // are gone too (the game letterboxes itself)
            if (!p.getBoolean("filtro_079", false)) {
                int fi = p.getInt(FILTRO, 0);
                p.edit().putBoolean("filtro_079", true).putInt(FILTRO, fi == 7 ? 0 : fi == 8 ? 7 : fi).apply();
            }
            // 0.7.7: screens longer than 2:1 get the original 16:9 picture with bars by default
            if (!p.getBoolean("franjas_077", false)) {
                SharedPreferences.Editor e = p.edit().putBoolean("franjas_077", true);
                if (sAlargada) e.putBoolean(SIN_FRANJAS, false);
                e.apply();
            }
            // 0.7.1: cheats are shown by default (0.7.0 stored them off without the player choosing)
            if (!p.getBoolean("trucos_071", false)) p.edit().putBoolean(TRUCOS, true).putBoolean("trucos_071", true).apply();
            return;
        }
        boolean full = p.getBoolean("full_res", false);
        aplicarRecomendados(c);
        if (full) p.edit().putInt(RES, RES_VALORES.length - 1).apply();
    }
    static int get(Context c, String key) { asegurar(c); return prefs(c).getInt(key, porDefecto(key)); }
    /** defaults for options added after the first configuration (older installs lack the key) */
    private static int porDefecto(String key) {
        switch (key) {
            case VIB_JUEGO: return 2;                              // media
            case SENS_STICK: case SENS_CAMARA: return 2;          // 100 %
            default: return 0;
        }
    }
    static boolean flagDef(Context c, String key, boolean def) { asegurar(c); return prefs(c).getBoolean(key, def); }
    /** vibration level; the old on/off option counts as "media" */
    static int vibracion(Context c) {
        asegurar(c);
        SharedPreferences p = prefs(c);
        if (p.contains(VIB_NIVEL)) return clamp(p.getInt(VIB_NIVEL, 0), VIB_NOMBRES.length);
        return p.getBoolean(VIBRACION, false) ? 2 : 0;
    }
    static boolean flag(Context c, String key) {
        asegurar(c);
        boolean def = key.equals(SIN_FRANJAS) ? !sAlargada : flagPorDefecto(key);
        return prefs(c).getBoolean(key, def);
    }
    /** options that are on unless the player turned them off (older installs lack the key) */
    static boolean flagPorDefecto(String key) {
        return key.equals(VIB_LOGROS) || key.equals(GESTO_ZOOM) || key.equals(GESTO_CAMARA)
                || key.equals(SALTAR_INTRO) || key.equals(TRUCOS);
    }

    /** MediaTek (Dimensity) and other Mali GPUs get a lighter preset than Snapdragon/Adreno. */
    static boolean esMediaTek() {
        String soc = "";
        if (Build.VERSION.SDK_INT >= 31) soc = (Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL);
        soc = (soc + " " + Build.HARDWARE + " " + Build.BOARD).toLowerCase(Locale.ROOT);
        return soc.contains("mediatek") || soc.contains("mt6") || soc.contains("mt8");
    }
    static String nombreSoc() {
        if (Build.VERSION.SDK_INT >= 31 && !Build.SOC_MODEL.isEmpty() && !"unknown".equals(Build.SOC_MODEL))
            return Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL;
        return Build.HARDWARE;
    }

    /** Recommended value of every option for this device (what «restablecer» goes back to). */
    static java.util.Map<String, Object> recomendados() {
        boolean mtk = esMediaTek();
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put(RES, mtk ? 3 : 0);                // 900p on Dimensity / Mali, else automatic
        m.put(ASPECTO, 0); m.put(IDIOMA, 0); m.put(AJUSTE, 0); m.put(BOTON_ATRAS, 0);
        m.put(CONTADOR_FPS, false);
        m.put(SENS_STICK, 2); m.put(SENS_CAMARA, 2); m.put(ZONA_STICK, 0);
        m.put(VIB_NIVEL, 0); m.put(VIB_LOGROS, true); m.put(VIB_JUEGO, 2);
        m.put(SIN_FRANJAS, !(sAlargada != null && sAlargada)); m.put(SALTAR_INTRO, true); m.put(TRUCOS, true);
        m.put(GESTO_ZOOM, true); m.put(GESTO_CAMARA, true); m.put(BOTONES, false); m.put(BOTON_MENU, 0);
        m.put(AHORRO, 0); m.put(MEMORIA, 0);
        m.put(FPS, 2);                          // 60
        m.put(TEXTURAS, 0); m.put(VECTORES, 0); m.put(AA, 0);
        m.put(RUIDO, 0); m.put(VINETA, 0); m.put(ESCALA_TEXTOS, 0); m.put(ESCALA_BARRA, 0);
        m.put(FILTRO, mtk ? 1 : 0);             // sharpen makes up for the lower resolution
        m.put(FILTRO_FUERZA, 40);
        m.put(ZONA_MUERTA, 1); m.put(ASISTENTE, 1); m.put(PULSACION_LARGA, false); m.put(VIBRACION, false);
        m.put(NUCLEOS, mtk); m.put(SOSTENIDO, false);
        return m;
    }

    /** Graphics profiles (Rendimiento section): Ligero, Normal, HD, Máximo. Indexes into the option lists. */
    static final String[] PERFIL_NOMBRES = { "Ligero", "Normal", "HD", "Máximo" };
    static final String[] PERFIL_DESC = {
            "720p · 30 FPS · calidad baja · sin efectos · ahorro de batería",
            "900p · 60 FPS · calidad media · nitidez suave",
            "1080p · 60 FPS · calidad alta · antialiasing 2x",
            "Resolución nativa · sin límite de FPS · todo al máximo (mucha RAM y calor)" };
    static void aplicarPerfil(Context c, int p) {
        SharedPreferences.Editor e = prefs(c).edit();
        switch (p) {
            case 0:  // Ligero
                e.putInt(RES, 2).putInt(FPS, 0).putInt(TEXTURAS, 0).putInt(VECTORES, 0).putInt(AA, 0)
                 .putInt(RUIDO, 1).putInt(VINETA, 1).putInt(MEMORIA, 1).putInt(FILTRO, 1).putInt(FILTRO_FUERZA, 50)
                 .putInt(AHORRO, 1);
                break;
            case 1:  // Normal
                e.putInt(RES, 3).putInt(FPS, 2).putInt(TEXTURAS, 0).putInt(VECTORES, 1).putInt(AA, 0)
                 .putInt(RUIDO, 0).putInt(VINETA, 0).putInt(MEMORIA, 0).putInt(FILTRO, 1).putInt(FILTRO_FUERZA, 30)
                 .putInt(AHORRO, 0);
                break;
            case 2:  // HD
                e.putInt(RES, 4).putInt(FPS, 2).putInt(TEXTURAS, 1).putInt(VECTORES, 2).putInt(AA, 1)
                 .putInt(RUIDO, 0).putInt(VINETA, 0).putInt(MEMORIA, 0).putInt(FILTRO, 0).putInt(AHORRO, 0);
                break;
            default: // Máximo
                e.putInt(RES, RES_VALORES.length - 1).putInt(FPS, FPS_VALORES.length - 1).putInt(TEXTURAS, TEXTURAS_VALORES.length - 1)
                 .putInt(VECTORES, VECTORES_VALORES.length - 1).putInt(AA, AA_VALORES.length - 1)
                 .putInt(RUIDO, 0).putInt(VINETA, 0).putInt(MEMORIA, 0).putInt(FILTRO, 0).putInt(AHORRO, 0);
                break;
        }
        e.commit();
    }

    /** Back to the recommended value for the given options. */
    static void restablecer(Context c, String... keys) {
        java.util.Map<String, Object> m = recomendados();
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : keys) {
            Object v = m.get(k);
            if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) e.putInt(k, (Integer) v);
        }
        e.commit();
    }

    static void aplicarRecomendados(Context c) {
        restablecer(c, recomendados().keySet().toArray(new String[0]));
        prefs(c).edit().putBoolean(CONFIGURADO, true).commit();
    }

    private static String opcional(Context c, String key, String ajuste, String[] valores) {
        String v = valores[clamp(get(c, key), valores.length)];
        return v == null ? "" : ";" + ajuste + "=" + v;
    }

    static int clamp(int v, int n) { return v < 0 ? 0 : Math.min(v, n - 1); }

    /** settings.txt values for the runtime (W64_SETTINGS) */
    static String ajustesJuego(Context c) {
        return "texture_scale_big=" + TEXTURAS_VALORES[clamp(get(c, TEXTURAS), TEXTURAS_VALORES.length)]
                + ";curve_resolution=" + VECTORES_VALORES[clamp(get(c, VECTORES), VECTORES_VALORES.length)]
                + ";antialias=" + AA_VALORES[clamp(get(c, AA), AA_VALORES.length)]
                // F8 = end turn, always bound: the on-screen buttons can be switched on mid-game (quick menu)
                + ";zcontrolbinding_hendturn_numbindings=1;zcontrolbinding_hendturn_0_buttonid=65"
                + ";zcontrolbinding_hendturn_0_direction=0;zcontrolbinding_hendturn_0_type=1"
                + (get(c, MEMORIA) >= 1 ? ";texture_scale_small=0.5;soundeffect_cache_size_mb=24;texture_atlas_size=2048" : "")
                + opcional(c, RUIDO, "noise_and_grain", EFECTO_VALORES)
                + opcional(c, VINETA, "vignette_flicker", VINETA_VALORES)
                + opcional(c, ESCALA_TEXTOS, "ui_tooltip_scale", ESCALA_VALORES)
                + opcional(c, ESCALA_BARRA, "ui_statusbar_scale", ESCALA_VALORES)
                + (idiomaEfectivo(c) >= 0 ? ";current_language=" + IDIOMA_CODIGO[idiomaEfectivo(c)]
                        + ";prev_steam_language=" + IDIOMA_CODIGO[idiomaEfectivo(c)] : "");
    }
}
