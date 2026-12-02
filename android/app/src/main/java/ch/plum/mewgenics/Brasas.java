package ch.plum.mewgenics;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Brasas que suben y parpadean sobre el fondo del lanzador (solo decoración, no toca los toques). */
final class Brasas extends View {
    private static final int N = 46;
    private final float[] x = new float[N], y = new float[N], vx = new float[N], vy = new float[N],
            r = new float[N], vida = new float[N], fase = new float[N];
    private final Random rnd = new Random();
    private final Paint brillo = new Paint(Paint.ANTI_ALIAS_FLAG), nucleo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long ultimo;
    private boolean iniciado, activo = true;

    Brasas(Context c) {
        super(c);
        setClickable(false);
        setFocusable(false);
        nucleo.setColor(Color.rgb(255, 214, 140));
    }

    private void nueva(int i, boolean enCualquierAltura) {
        int w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
        float d = getResources().getDisplayMetrics().density;
        x[i] = rnd.nextFloat() * w;
        y[i] = enCualquierAltura ? rnd.nextFloat() * h : h + rnd.nextFloat() * 40 * d;
        vx[i] = (rnd.nextFloat() - 0.5f) * 18 * d;
        vy[i] = -(14 + rnd.nextFloat() * 38) * d;
        r[i] = (0.8f + rnd.nextFloat() * 2.2f) * d;
        vida[i] = 0.6f + rnd.nextFloat() * 0.4f;
        fase[i] = rnd.nextFloat() * 6.28f;
    }

    void setActivo(boolean a) { activo = a; if (a) { ultimo = 0; postInvalidateOnAnimation(); } }

    @Override protected void onDraw(Canvas c) {
        if (getWidth() == 0) return;
        if (!iniciado) { for (int i = 0; i < N; i++) nueva(i, true); iniciado = true; }
        long now = System.nanoTime();
        float dt = ultimo == 0 ? 0f : Math.min(0.05f, (now - ultimo) / 1e9f);
        ultimo = now;
        float t = now / 1e9f;
        for (int i = 0; i < N; i++) {
            vx[i] += (float) Math.sin(t * 1.3f + fase[i]) * 6f * dt;   // el aire las mece
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            vida[i] -= dt * 0.06f;
            if (y[i] < -20 || vida[i] <= 0) nueva(i, false);
            float parpadeo = 0.55f + 0.45f * (float) Math.sin(t * 7f + fase[i] * 3f);
            int a = (int) (200 * Math.max(0f, Math.min(1f, vida[i])) * parpadeo);
            float rr = r[i] * 4.5f;
            brillo.setShader(new RadialGradient(x[i], y[i], rr, Color.argb(a, 255, 150, 50), Color.argb(0, 255, 90, 20), Shader.TileMode.CLAMP));
            c.drawCircle(x[i], y[i], rr, brillo);
            nucleo.setAlpha(Math.min(255, a + 40));
            c.drawCircle(x[i], y[i], r[i] * 0.7f, nucleo);
        }
        if (activo) postInvalidateOnAnimation();
    }
}
