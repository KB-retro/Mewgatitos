package ch.plum.mewgenics;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Logros desbloqueados en esta instalación. No hay Steam en el teléfono: el runtime guarda lo que
 * el juego desbloquea en files/user/logros.txt ("A <nombre api> <hora unix en hex>").
 */
final class Logros {
    private Logros() {}

    static final class Logro {
        final String api;
        final long hora;          // segundos unix
        Logro(String api, long hora) { this.api = api; this.hora = hora; }
    }

    static File archivo(Activity a) { return new File(Launcher.userDir(a), "logros.txt"); }

    static List<Logro> leer(Activity a) {
        List<Logro> r = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(archivo(a)))) {
            String l;
            while ((l = br.readLine()) != null) {
                String[] p = l.trim().split("\\s+");
                if (p.length == 3 && p[0].equals("A")) {
                    long t = 0;
                    try { t = Long.parseLong(p[2], 16); } catch (NumberFormatException ignored) {}
                    r.add(new Logro(p[1], t));
                }
            }
        } catch (Exception ignored) { }
        Collections.sort(r, (x, y) -> Long.compare(y.hora, x.hora));       // los más recientes primero
        return r;
    }

    /** "ACH_BEAT_THE_BOSS" -> "Beat The Boss" (Steam da los nombres visibles; aquí solo hay el nombre interno) */
    static String bonito(String api) {
        String s = api;
        for (String pre : new String[] { "ACHIEVEMENT_", "ACH_", "ACHIEVE_" })
            if (s.toUpperCase(Locale.ROOT).startsWith(pre)) { s = s.substring(pre.length()); break; }
        s = s.replace('_', ' ').replace('-', ' ').trim();
        StringBuilder b = new StringBuilder();
        for (String w : s.split("\\s+")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return b.length() > 0 ? b.toString() : api;
    }

    /** Lista para el lanzador y el menú rápido: todos los logros de Steam (si se descargaron) con los
     * desbloqueados en este teléfono marcados; si no, solo los desbloqueados. */
    static void rellenar(Activity a, LinearLayout dest, int texto, int tenue, int acento) {
        dest.removeAllViews();
        float d = a.getResources().getDisplayMetrics().density;
        List<Logro> mios = leer(a);
        java.util.Map<String, Logro> porApi = new java.util.HashMap<>();
        for (Logro l : mios) porApi.put(l.api, l);
        List<LogrosSteam.Info> todos = LogrosSteam.leer(a);
        DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);

        TextView cab = new TextView(a);
        int conseguidos = 0;
        if (!todos.isEmpty()) for (LogrosSteam.Info i : todos) if (porApi.containsKey(i.api)) conseguidos++;
        cab.setText(todos.isEmpty() ? mios.size() + " desbloqueados en este teléfono"
                : conseguidos + " de " + todos.size() + " desbloqueados");
        cab.setTextColor(acento);
        cab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        cab.setTypeface(Typeface.DEFAULT_BOLD);
        dest.addView(cab);

        android.widget.Button bajar = new android.widget.Button(a);
        bajar.setAllCaps(false);
        bajar.setText(todos.isEmpty() ? "⬇  Descargar la lista completa de Steam" : "⟳  Actualizar la lista de Steam");
        bajar.setOnClickListener(v -> {
            bajar.setEnabled(false);
            bajar.setText("Descargando…");
            new Thread(() -> {
                String msg;
                try { msg = "✔ " + LogrosSteam.actualizar(a) + " logros"; }
                catch (Exception e) { msg = "✖ No se pudo descargar: " + e.getMessage(); }
                String m = msg;
                a.runOnUiThread(() -> {
                    android.widget.Toast.makeText(a, m, android.widget.Toast.LENGTH_LONG).show();
                    rellenar(a, dest, texto, tenue, acento);
                });
            }, "logros").start();
        });
        dest.addView(bajar);

        if (todos.isEmpty()) {
            for (Logro l : mios) fila(a, dest, "🏆  " + bonito(l.api), l.hora > 0 ? df.format(new Date(l.hora * 1000)) : "", texto, tenue, d);
            return;
        }
        // desbloqueados primero, luego el resto en el orden de Steam
        List<LogrosSteam.Info> orden = new ArrayList<>();
        for (LogrosSteam.Info i : todos) if (porApi.containsKey(i.api)) orden.add(i);
        for (LogrosSteam.Info i : todos) if (!porApi.containsKey(i.api)) orden.add(i);
        for (LogrosSteam.Info i : orden) {
            Logro l = porApi.get(i.api);
            String pct = String.format(Locale.getDefault(), "%.1f %% de jugadores", i.pct);
            String sub = i.desc + "\n" + pct + (l != null && l.hora > 0 ? " · conseguido el " + df.format(new Date(l.hora * 1000)) : "");
            fila(a, dest, (l != null ? "🏆  " : "🔒  ") + i.titulo, sub, l != null ? texto : tenue, tenue, d);
        }
    }

    private static void fila(Activity a, LinearLayout dest, String titulo, String sub, int c1, int c2, float d) {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(0, (int) (7 * d), 0, (int) (7 * d));
        TextView t = new TextView(a);
        t.setText(titulo);
        t.setTextColor(c1);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        f.addView(t);
        if (!sub.isEmpty()) {
            TextView s = new TextView(a);
            s.setText(sub);
            s.setTextColor(c2);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            s.setPadding((int) (28 * d), 0, 0, 0);
            f.addView(s);
        }
        dest.addView(f);
        View sep = new View(a);
        sep.setBackgroundColor(Color.argb(40, 255, 255, 255));
        dest.addView(sep, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
    }

    /** Vibración con la intensidad elegida (0 = nada). */
    static void vibrar(Context c, int nivel, long ms) {
        if (nivel <= 0) return;
        int amp = Opciones.VIB_AMPLITUD[Opciones.clamp(nivel, Opciones.VIB_AMPLITUD.length)];
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26 && v.hasAmplitudeControl()) v.vibrate(VibrationEffect.createOneShot(ms, amp));
            else if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms * amp / 255 + 5, VibrationEffect.DEFAULT_AMPLITUDE));
            else v.vibrate(ms);
        } catch (Exception ignored) { }
    }
}
