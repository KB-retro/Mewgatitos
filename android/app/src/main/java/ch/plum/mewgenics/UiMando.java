package ch.plum.mewgenics;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Controller-friendly pieces shared by the launcher and the quick menu. */
final class UiMando {
    private UiMando() {}

    static final int ACENTO = Color.rgb(255, 196, 92);

    /** Selector being edited with the controller (A enters, left/right change, A or B leave), or null. */
    static View editando;
    private static final java.util.WeakHashMap<View, android.graphics.drawable.Drawable> MARCO_EDICION = new java.util.WeakHashMap<>();

    /** Element marked by an explicit selection (quick menu), independent of Android's focus. */
    static View marcado;
    static void marcar(View v) {
        if (marcado != null && marcado != v) {
            if (editando == marcado) editando = null;
            marcado.setForeground(null);
            quitarRealce(marcado);
        }
        marcado = v;
        if (v != null) {
            v.setForeground(editando == v ? MARCO_EDICION.get(v) : MARCO.get(v));
            realzar(v);
        }
    }

    /* Buttons: the selection also changes their own background (lighter, gold border) - on some devices
     * (Odin 2, quick menu) the foreground frame of a Button did not show. */
    private static final java.util.WeakHashMap<View, android.graphics.drawable.Drawable> FONDO_ORIGINAL = new java.util.WeakHashMap<>();
    private static void realzar(View v) {
        if (!(v instanceof android.widget.Button) || FONDO_ORIGINAL.containsKey(v)) return;
        FONDO_ORIGINAL.put(v, v.getBackground());
        Context c = v.getContext();
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 12));
        g.setColor(Color.rgb(110, 84, 58));
        g.setStroke(dp(c, 3), ACENTO);
        v.setBackground(g);
        v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(90).start();
    }
    private static void quitarRealce(View v) {
        if (!FONDO_ORIGINAL.containsKey(v)) return;
        v.setBackground(FONDO_ORIGINAL.remove(v));
        v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
    }

    static boolean esSelector(View v) { return v != null && v.getTag() instanceof java.util.function.IntConsumer; }

    /** A on a selector: start or end editing it. */
    static void alternarEdicion(View v) {
        if (!esSelector(v)) return;
        if (editando == v) { terminarEdicion(); return; }
        terminarEdicion();
        editando = v;
        v.setForeground(MARCO_EDICION.get(v));
    }
    static void terminarEdicion() {
        View v = editando;
        editando = null;
        if (v != null) v.setForeground(v == marcado || v.hasFocus() || v.isFocused() ? marcoDe(v) : null);
    }
    private static final java.util.WeakHashMap<View, android.graphics.drawable.Drawable> MARCO = new java.util.WeakHashMap<>();
    private static android.graphics.drawable.Drawable marcoDe(View v) { return MARCO.get(v); }

    private static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    /**
     * Selection frame: a soft outer glow plus a bright rounded border drawn over the view (foreground, so the
     * view's own look stays). Same look everywhere the controller can go.
     */
    static void foco(View v, float radio) {
        Context c = v.getContext();
        v.setFocusable(true);
        // no Android default highlight (the whitish square): only our halo
        if (android.os.Build.VERSION.SDK_INT >= 26) v.setDefaultFocusHighlightEnabled(false);
        GradientDrawable halo = new GradientDrawable();
        halo.setCornerRadius(dp(c, radio + 2));
        halo.setStroke(dp(c, 5), Color.argb(90, 255, 170, 60));
        GradientDrawable borde = new GradientDrawable();
        borde.setCornerRadius(dp(c, radio));
        borde.setStroke(dp(c, 2.5f), ACENTO);
        LayerDrawable marco = new LayerDrawable(new android.graphics.drawable.Drawable[] { halo, borde });
        int in = dp(c, 3);
        marco.setLayerInset(1, in, in, in, in);
        MARCO.put(v, marco);
        // editing look: a solid bright border and a warm fill
        GradientDrawable ed = new GradientDrawable();
        ed.setCornerRadius(dp(c, radio));
        ed.setStroke(dp(c, 3), Color.WHITE);
        ed.setColor(Color.argb(55, 255, 170, 60));
        MARCO_EDICION.put(v, ed);
        View.OnFocusChangeListener previo = v.getOnFocusChangeListener();
        v.setOnFocusChangeListener((x, f) -> {
            if (previo != null) previo.onFocusChange(x, f);
            if (!f && editando == x) editando = null;
            x.setForeground(f ? (editando == x ? MARCO_EDICION.get(x) : marco) : null);   // only the halo, no zoom
        });
    }

    /**
     * "◀ value ▶" selector: left/right (D-pad, stick, or touching the arrows) change the value, A or a tap on
     * the value steps forward. Calls al.accept(index) on every change.
     */
    static LinearLayout ciclo(Context c, String[] valores, int sel, int texto, int fondo, IntConsumer al) {
        return ciclo(c, valores, sel, texto, fondo, al, 40, 0);
    }
    /** alto: height in dp; letra: value text size in dp (0 = 14 sp, follows the system font size) */
    static LinearLayout ciclo(Context c, String[] valores, int sel, int texto, int fondo, IntConsumer al, float alto, float letra) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fondo);
        g.setCornerRadius(dp(c, 10));
        l.setBackground(g);
        l.setPadding(dp(c, 2), dp(c, 2), dp(c, 2), dp(c, 2));
        TextView izq = flecha(c, "◀", texto), der = flecha(c, "▶", texto);
        TextView val = new TextView(c);
        val.setTextColor(texto);
        if (letra > 0) val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, letra); else val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setGravity(Gravity.CENTER);
        val.setSingleLine(true);
        val.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int[] i = { Math.max(0, Math.min(sel, valores.length - 1)) };
        val.setText(valores[i[0]]);
        Runnable[] mover = new Runnable[2];
        java.util.function.IntConsumer paso = d -> {
            i[0] = (i[0] + d + valores.length) % valores.length;
            val.setText(valores[i[0]]);
            val.setAlpha(0.4f);
            val.animate().alpha(1f).setDuration(120).start();
            al.accept(i[0]);
        };
        izq.setOnClickListener(v -> paso.accept(-1));
        der.setOnClickListener(v -> paso.accept(1));
        val.setOnClickListener(v -> paso.accept(1));
        int h = dp(c, alto), fw = dp(c, Math.max(26, alto * 0.85f));
        l.addView(izq, new LinearLayout.LayoutParams(fw, h));
        l.addView(val, new LinearLayout.LayoutParams(0, h, 1f));
        l.addView(der, new LinearLayout.LayoutParams(fw, h));
        l.setClickable(true);
        l.setOnClickListener(v -> paso.accept(1));
        l.setOnKeyListener((v, k, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return editando == v && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT);
            if (editando != v) return false;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { paso.accept(-1); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { paso.accept(1); return true; }
            return false;
        });
        l.setTag(paso);                  // the quick menu's stick handler steps it with left/right
        foco(l, 10);
        return l;
    }

    /** Step a ciclo() selector (from a stick), returns false if v is not one. */
    @SuppressWarnings("unchecked")
    static boolean pasar(View v, int d) {
        if (v != null && v == editando && v.getTag() instanceof java.util.function.IntConsumer) { ((java.util.function.IntConsumer) v.getTag()).accept(d); return true; }
        return false;
    }

    /** Step a ciclo() selector whether or not it is being edited (quick menu); false if v is not one. */
    @SuppressWarnings("unchecked")
    static boolean paso(View v, int d) {
        if (v != null && v.getTag() instanceof java.util.function.IntConsumer) { ((java.util.function.IntConsumer) v.getTag()).accept(d); return true; }
        return false;
    }

    private static TextView flecha(Context c, String s, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(false);
        return t;
    }

    /** "0 %", "10 %" … "100 %" */
    static String[] porcentajes() {
        String[] r = new String[11];
        for (int k = 0; k <= 10; k++) r[k] = (k * 10) + " %";
        return r;
    }
}
