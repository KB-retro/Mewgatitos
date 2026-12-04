package ch.plum.mewgenics;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

    /** "12 / 80" (o "12" si no hay lista completa) para la cabecera del menú rápido */
    static String resumen(Activity a) {
        List<Logro> mios = leer(a);
        List<LogrosSteam.Info> todos = LogrosSteam.leer(a);
        if (todos.isEmpty()) return Integer.toString(mios.size());
        java.util.Set<String> m = new java.util.HashSet<>();
        for (Logro l : mios) m.add(l.api);
        int n = 0;
        for (LogrosSteam.Info i : todos) if (m.contains(i.api)) n++;
        return n + " / " + todos.size();
    }

    private static GradientDrawable redondo(int color, float radio, int borde, int colorBorde) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radio);
        if (borde > 0) g.setStroke(borde, colorBorde);
        return g;
    }

    /** Lista para el lanzador y el menú rápido: cabecera con barra de progreso y una tarjeta por logro
     * (los desbloqueados primero, en dorado; los demás atenuados; los ocultos sin desvelar). */
    static void rellenar(Activity a, LinearLayout dest, int texto, int tenue, int acento) {
        dest.removeAllViews();
        float d = a.getResources().getDisplayMetrics().density;
        List<Logro> mios = leer(a);
        java.util.Map<String, Logro> porApi = new java.util.HashMap<>();
        for (Logro l : mios) porApi.put(l.api, l);
        List<LogrosSteam.Info> todos = LogrosSteam.leer(a);
        DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);

        int conseguidos = 0;
        for (LogrosSteam.Info i : todos) if (porApi.containsKey(i.api)) conseguidos++;
        if (todos.isEmpty()) conseguidos = mios.size();
        int total = todos.isEmpty() ? 0 : todos.size();

        // ---- cabecera: cifra grande, porcentaje y barra
        LinearLayout cab = new LinearLayout(a);
        cab.setOrientation(LinearLayout.VERTICAL);
        cab.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        cab.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Color.argb(255, 74, 52, 28), Color.argb(255, 40, 28, 30) }));
        ((GradientDrawable) cab.getBackground()).setCornerRadius(14 * d);
        LinearLayout filaCab = new LinearLayout(a);
        filaCab.setOrientation(LinearLayout.HORIZONTAL);
        filaCab.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView copa = new TextView(a);
        copa.setText("🏆");
        copa.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        copa.setPadding(0, 0, (int) (12 * d), 0);
        filaCab.addView(copa);
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView cifra = new TextView(a);
        cifra.setText(total > 0 ? conseguidos + " de " + total : conseguidos + " desbloqueados");
        cifra.setTextColor(acento);
        cifra.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        cifra.setTypeface(Typeface.DEFAULT_BOLD);
        txt.addView(cifra);
        TextView sub = new TextView(a);
        sub.setText(total > 0 ? (conseguidos * 100 / total) + " % completado" : "Este APK no trae la lista completa de logros");
        sub.setTextColor(tenue);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        txt.addView(sub);
        filaCab.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cab.addView(filaCab);
        if (total > 0) {
            android.widget.ProgressBar pb = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(total);
            pb.setProgress(conseguidos);
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(acento));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.argb(90, 0, 0, 0)));
            LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (8 * d));
            lpb.topMargin = (int) (10 * d);
            cab.addView(pb, lpb);
        }
        LinearLayout.LayoutParams lpc = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpc.bottomMargin = (int) (10 * d);
        dest.addView(cab, lpc);

        if (todos.isEmpty()) {
            for (Logro l : mios)
                tarjeta(a, dest, bonito(l.api), "", l.hora > 0 ? df.format(new Date(l.hora * 1000)) : "", true, false, -1, texto, tenue, acento, d);
            return;
        }
        List<LogrosSteam.Info> orden = new ArrayList<>();
        for (LogrosSteam.Info i : todos) if (porApi.containsKey(i.api)) orden.add(i);
        for (LogrosSteam.Info i : todos) if (!porApi.containsKey(i.api)) orden.add(i);
        boolean separado = false;
        for (LogrosSteam.Info i : orden) {
            Logro l = porApi.get(i.api);
            if (l == null && !separado) {
                separado = true;
                if (conseguidos > 0) seccion(a, dest, "Por conseguir", tenue, d);
            }
            boolean secreto = i.oculto && l == null;
            tarjeta(a, dest, secreto ? "Logro oculto" : i.titulo, secreto ? "" : i.desc.trim(),
                    l != null && l.hora > 0 ? df.format(new Date(l.hora * 1000)) : "", l != null, secreto, i.pct,
                    texto, tenue, acento, d);
        }
    }

    private static void seccion(Activity a, LinearLayout dest, String t, int tenue, float d) {
        TextView s = new TextView(a);
        s.setText(t.toUpperCase(Locale.ROOT));
        s.setTextColor(tenue);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s.setLetterSpacing(0.12f);
        s.setTypeface(Typeface.DEFAULT_BOLD);
        s.setPadding((int) (6 * d), (int) (12 * d), 0, (int) (6 * d));
        dest.addView(s);
    }

    /** One achievement: round badge, name, date or rarity on the right; tap / A shows how to get it. */
    private static void tarjeta(Activity a, LinearLayout dest, String titulo, String desc, String fecha, boolean hecho,
                                boolean secreto, double pct, int texto, int tenue, int acento, float d) {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding((int) (10 * d), (int) (9 * d), (int) (12 * d), (int) (9 * d));
        f.setBackground(redondo(hecho ? Color.argb(255, 58, 44, 34) : Color.argb(255, 34, 28, 34), 12 * d,
                (int) Math.max(1, d), hecho ? Color.argb(170, 230, 170, 80) : Color.argb(50, 255, 255, 255)));
        LinearLayout fila = new LinearLayout(a);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView badge = new TextView(a);
        badge.setText(hecho ? "🏆" : secreto ? "❔" : "🔒");
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        badge.setGravity(android.view.Gravity.CENTER);
        badge.setBackground(redondo(hecho ? Color.argb(255, 120, 84, 30) : Color.argb(255, 52, 44, 52), 22 * d, 0, 0));
        if (!hecho) badge.setAlpha(0.7f);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams((int) (40 * d), (int) (40 * d));
        lb.rightMargin = (int) (12 * d);
        fila.addView(badge, lb);
        TextView t = new TextView(a);
        t.setText(titulo);
        t.setTextColor(hecho ? texto : tenue);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        if (hecho) t.setTypeface(Typeface.DEFAULT_BOLD);
        fila.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        String der = hecho ? fecha : (pct > 0 ? String.format(Locale.getDefault(), "%.1f %%", pct) : "");
        if (!der.isEmpty()) {
            TextView r = new TextView(a);
            r.setText(der);
            r.setTextColor(hecho ? acento : tenue);
            r.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            r.setPadding((int) (8 * d), 0, 0, 0);
            fila.addView(r);
        }
        f.addView(fila);
        if (!desc.isEmpty()) {
            TextView s = new TextView(a);
            s.setText(desc);
            s.setTextColor(tenue);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            s.setPadding((int) (52 * d), (int) (4 * d), 0, (int) (2 * d));
            s.setVisibility(View.GONE);
            f.addView(s);
            f.setClickable(true);
            f.setOnClickListener(v -> s.setVisibility(s.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        }
        UiMando.foco(f, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (6 * d);
        dest.addView(f, lp);
    }

    /** Full-screen styled window with the list (launcher and quick menu). */
    static void dialogo(Activity a, int fondo, int texto, int tenue, int acento) {
        float d = a.getResources().getDisplayMetrics().density;
        android.app.Dialog dlg = new android.app.Dialog(a);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout raiz = new LinearLayout(a);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackground(redondo(fondo, 20 * d, (int) (2 * d), Color.argb(160, 255, 170, 80)));
        raiz.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView tit = new TextView(a);
        tit.setText("Logros");
        tit.setTextColor(acento);
        tit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tit.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(tit, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.Button x = new android.widget.Button(a);
        x.setText("✕  Cerrar");
        x.setAllCaps(false);
        x.setTextColor(texto);
        x.setBackground(redondo(Color.argb(255, 60, 46, 50), 12 * d, 0, 0));
        x.setOnClickListener(v -> dlg.dismiss());
        UiMando.foco(x, 12);
        top.addView(x, new LinearLayout.LayoutParams((int) (120 * d), (int) (42 * d)));
        raiz.addView(top);
        LinearLayout lista = new LinearLayout(a);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setPadding(0, (int) (10 * d), 0, 0);
        rellenar(a, lista, texto, tenue, acento);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(lista);
        raiz.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        dlg.setContentView(raiz);
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
            w.setLayout((int) Math.min(dm.widthPixels * 0.92f, 760 * d), (int) (dm.heightPixels * 0.9f));
        }
        dlg.show();
        x.requestFocus();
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
