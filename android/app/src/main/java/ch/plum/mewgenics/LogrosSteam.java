package ch.plum.mewgenics;

import android.app.Activity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Lista completa de logros, metida en el APK al compilarlo (tools/fetch_achievements.py lee una vez la
 * Web API pública de Steam: nombre interno, nombre y descripción, % de jugadores, si es oculto). La app no se conecta a nada: solo lee assets/logros_steam.json. El texto es
 * del juego, por eso nunca se guarda en el repositorio.
 */
final class LogrosSteam {
    private LogrosSteam() {}

    static final class Info {
        String api = "", titulo = "", desc = "", icono = "";
        double pct;
        boolean oculto;
    }

    private static List<Info> cache;

    static synchronized List<Info> leer(Activity a) {
        if (cache != null) return cache;
        List<Info> r = new ArrayList<>();
        try (InputStream in = a.getAssets().open("logros_steam.json"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[1 << 14];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            JSONArray arr = new JSONArray(out.toString(StandardCharsets.UTF_8.name()));
            for (int k = 0; k < arr.length(); k++) {
                JSONObject o = arr.getJSONObject(k);
                Info i = new Info();
                i.api = o.optString("api"); i.titulo = o.optString("titulo"); i.desc = o.optString("desc");
                i.icono = o.optString("icono"); i.pct = o.optDouble("pct", 0); i.oculto = o.optBoolean("oculto", false);
                r.add(i);
            }
        } catch (Exception ignored) { }      // APK built without the list
        cache = r;
        return r;
    }
}
