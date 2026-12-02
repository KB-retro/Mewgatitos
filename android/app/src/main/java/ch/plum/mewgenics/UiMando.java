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

    private static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    /**
     * Selection frame: a soft outer glow plus a bright rounded border drawn over the view (foreground, so the
     * view's own look stays), and a gentle zoom. Same look everywhere the controller can go.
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
        View.OnFocusChangeListener previo = v.getOnFocusChangeListener();
        v.setOnFocusChangeListener((x, f) -> {
            if (previo != null) previo.onFocusChange(x, f);
            x.setForeground(f ? marco : null);
            x.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).translationZ(f ? dp(c, 6) : 0)
                    .setDuration(140).setInterpolator(new DecelerateInterpolator()).start();
        });
    }

    /**
     * "◀ value ▶" selector: left/right (D-pad, stick, or touching the arrows) change the value, A or a tap on
     * the value steps forward. Calls al.accept(index) on every change.
     */
    static LinearLayout ciclo(Context c, String[] valores, int sel, int texto, int fondo, IntConsumer al) {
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
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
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
        l.addView(izq, new LinearLayout.LayoutParams(dp(c, 34), dp(c, 40)));
        l.addView(val, new LinearLayout.LayoutParams(0, dp(c, 40), 1f));
        l.addView(der, new LinearLayout.LayoutParams(dp(c, 34), dp(c, 40)));
        l.setClickable(true);
        l.setOnClickListener(v -> paso.accept(1));
        l.setOnKeyListener((v, k, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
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
