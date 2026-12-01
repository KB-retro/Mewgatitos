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

    /** Lista para el lanzador y el menú rápido. */
    static void rellenar(Activity a, LinearLayout dest, int texto, int tenue, int acento) {
        dest.removeAllViews();
        List<Logro> ls = leer(a);
        float d = a.getResources().getDisplayMetrics().density;
        TextView cab = new TextView(a);
        cab.setText(ls.isEmpty() ? "Todavía no has desbloqueado ningún logro en este teléfono."
                : ls.size() + (ls.size() == 1 ? " logro desbloqueado" : " logros desbloqueados"));
        cab.setTextColor(ls.isEmpty() ? tenue : acento);
        cab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cab.setTypeface(Typeface.DEFAULT_BOLD);
        cab.setPadding(0, 0, 0, (int) (8 * d));
        dest.addView(cab);
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        for (Logro l : ls) {
            LinearLayout fila = new LinearLayout(a);
            fila.setOrientation(LinearLayout.VERTICAL);
            fila.setPadding(0, (int) (6 * d), 0, (int) (6 * d));
            TextView t = new TextView(a);
            t.setText("🏆  " + bonito(l.api));
            t.setTextColor(texto);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            fila.addView(t);
            TextView s = new TextView(a);
            s.setText(l.api + (l.hora > 0 ? " · " + df.format(new Date(l.hora * 1000)) : ""));
            s.setTextColor(tenue);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            s.setPadding((int) (26 * d), 0, 0, 0);
            fila.addView(s);
            dest.addView(fila);
            View sep = new View(a);
            sep.setBackgroundColor(Color.argb(40, 255, 255, 255));
            dest.addView(sep, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        TextView nota = new TextView(a);
        nota.setText("Los logros se guardan en el teléfono (no hay Steam en Android), así que no aparecen en tu cuenta de Steam. "
                + "Steam no está aquí para dar los nombres oficiales: se muestra el nombre interno que usa el juego.");
        nota.setTextColor(tenue);
        nota.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nota.setPadding(0, (int) (10 * d), 0, 0);
        dest.addView(nota);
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
