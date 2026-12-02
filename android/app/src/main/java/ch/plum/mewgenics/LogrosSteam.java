package ch.plum.mewgenics;

import android.app.Activity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lista completa de logros, descargada en el teléfono desde las páginas públicas de Steam (no se guarda
 * nada del juego en el repositorio). Dos fuentes:
 *  - la página de logros globales de la comunidad: título, descripción, icono y % de jugadores, ordenada de
 *    más a menos conseguido;
 *  - GetGlobalAchievementPercentagesForApp: los nombres internos (los que usa el juego) con el mismo %.
 * Se emparejan por orden de porcentaje. Se guarda en files/user/logros_steam.json.
 */
final class LogrosSteam {
    private LogrosSteam() {}

    static final String APP = "686060";

    static final class Info {
        String api = "", titulo = "", desc = "", icono = "";
        double pct;
    }

    static File cache(Activity a) { return new File(Launcher.userDir(a), "logros_steam.json"); }

    static String idiomaSteam() {
        switch (Locale.getDefault().getLanguage()) {
            case "es": return "spanish";
            case "fr": return "french";
            case "de": return "german";
            case "it": return "italian";
            case "pt": return "brazilian";
            case "ru": return "russian";
            case "ko": return "koreana";
            case "ja": return "japanese";
            case "zh": return "schinese";
            default: return "english";
        }
    }

    private static String bajar(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Mewgatitos");
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " en " + url);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[1 << 15];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        } finally {
            c.disconnect();
        }
    }

    private static String limpiar(String html) {
        String s = html.replaceAll("(?s)<[^>]*>", "").trim();
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ");
    }

    private static double numero(String s) {
        try { return Double.parseDouble(s.replace(',', '.').replaceAll("[^0-9.]", "")); } catch (Exception e) { return -1; }
    }

    /** Descarga, empareja y guarda. Devuelve el número de logros. */
    static int actualizar(Activity a) throws Exception {
        String html = bajar("https://steamcommunity.com/stats/" + APP + "/achievements/?l=" + idiomaSteam());
        List<Info> filas = new ArrayList<>();
        // one chunk per achievement: from each "achieveRow" to the next one
        String[] trozos = html.split("class=\"achieveRow");
        Pattern pImg = Pattern.compile("<img src=\"([^\"]+)\""), pPct = Pattern.compile("(?s)class=\"achievePercent\">(.*?)</div>"),
                pH3 = Pattern.compile("(?s)<h3[^>]*>(.*?)</h3>"), pH5 = Pattern.compile("(?s)<h5[^>]*>(.*?)</h5>");
        for (int t = 1; t < trozos.length; t++) {
            String r = trozos[t];
            Info i = new Info();
            Matcher m;
            if ((m = pImg.matcher(r)).find()) i.icono = m.group(1);
            if ((m = pPct.matcher(r)).find()) i.pct = numero(limpiar(m.group(1)));
            if ((m = pH3.matcher(r)).find()) i.titulo = limpiar(m.group(1));
            if ((m = pH5.matcher(r)).find()) i.desc = limpiar(m.group(1));
            if (!i.titulo.isEmpty()) filas.add(i);
        }
        if (filas.isEmpty()) throw new IOException("la página de Steam no tiene el formato esperado");

        // nombres internos: mismo orden por porcentaje
        try {
            String js = bajar("https://api.steampowered.com/ISteamUserStats/GetGlobalAchievementPercentagesForApp/v0002/?gameid=" + APP + "&format=json");
            JSONArray arr = new JSONObject(js).getJSONObject("achievementpercentages").getJSONArray("achievements");
            List<Info> api = new ArrayList<>();
            for (int k = 0; k < arr.length(); k++) {
                JSONObject o = arr.getJSONObject(k);
                Info i = new Info();
                i.api = o.getString("name");
                i.pct = numero(o.get("percent").toString());
                api.add(i);
            }
            Collections.sort(api, (x, y) -> Double.compare(y.pct, x.pct));
            List<Info> pag = new ArrayList<>(filas);
            Collections.sort(pag, (x, y) -> Double.compare(y.pct, x.pct));
            if (api.size() == pag.size())
                for (int k = 0; k < pag.size(); k++) pag.get(k).api = api.get(k).api;
        } catch (Exception ignored) {
            // sin nombres internos: la lista se ve igual, pero no se puede marcar cuáles tienes
        }

        JSONArray out = new JSONArray();
        for (Info i : filas) {
            JSONObject o = new JSONObject();
            o.put("api", i.api); o.put("titulo", i.titulo); o.put("desc", i.desc); o.put("icono", i.icono); o.put("pct", i.pct);
            out.put(o);
        }
        try (FileOutputStream f = new FileOutputStream(cache(a))) {
            f.write(out.toString().getBytes(StandardCharsets.UTF_8));
        }
        return filas.size();
    }

    /** Lista guardada (vacía si aún no se ha descargado). */
    static List<Info> leer(Activity a) {
        List<Info> r = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(new String(Files.readAllBytes(cache(a).toPath()), StandardCharsets.UTF_8));
            for (int k = 0; k < arr.length(); k++) {
                JSONObject o = arr.getJSONObject(k);
                Info i = new Info();
                i.api = o.optString("api"); i.titulo = o.optString("titulo"); i.desc = o.optString("desc");
                i.icono = o.optString("icono"); i.pct = o.optDouble("pct", 0);
                r.add(i);
            }
        } catch (Exception ignored) { }
        return r;
    }
}
