package ch.plum.mewgenics;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLSurface;

import java.util.Locale;

/** Runs the recompiled game: SDL3 hosts the window, input and audio; libmain.so is the game. */
public class MewActivity extends SDLActivity {
    /** Longest side of the render surface with the "automatic" resolution. */
    static final int RENDER_MAX = 1920;

    @Override protected String[] getLibraries() {
        return new String[] { "SDL3", "main" };
    }

    @Override protected String[] getArguments() {
        return new String[] { Launcher.gameDir(this).getAbsolutePath(), Launcher.userDir(this).getAbsolutePath() };
    }

    private static int even(float v) { return Math.max(2, Math.round(v / 2f) * 2); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (mSurface == null) return;

        // ---- options for the runtime (read by the game thread, which starts later)
        int fps = Opciones.FPS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_VALORES.length)];
        nativeSetenv("W64_SETTINGS", Opciones.ajustesJuego(this));
        int idioma = Opciones.idiomaEfectivo(this);
        if (idioma >= 0) nativeSetenv("W64_STEAM_LANG", Opciones.IDIOMA_STEAM[idioma]);
        if (fps > 0) nativeSetenv("W64_FPS_LIMIT", Integer.toString(fps));
        int filtro = Opciones.clamp(Opciones.get(this, Opciones.FILTRO), Opciones.FILTRO_NOMBRES.length);
        if (filtro > 0) nativeSetenv("W64_POSTFX", filtro + ":" + Opciones.get(this, Opciones.FILTRO_FUERZA));
        if (Opciones.flag(this, Opciones.NUCLEOS)) nativeSetenv("W64_BIGCORES", "1");
        if (Opciones.flag(this, Opciones.PULSACION_LARGA)) nativeSetenv("W64_TOUCH_LONGPRESS_MS", "550");
        SDLSurface.sHaptic = Opciones.flag(this, Opciones.VIBRACION);
        if (Opciones.flag(this, Opciones.SOSTENIDO) && Build.VERSION.SDK_INT >= 24) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isSustainedPerformanceModeSupported()) getWindow().setSustainedPerformanceMode(true);
        }

        // ---- picture: aspect ratio (letterboxed view) and render resolution (buffer scaled by the compositor)
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        int sw = Math.max(dm.widthPixels, dm.heightPixels), sh = Math.min(dm.widthPixels, dm.heightPixels);
        float aspect = Opciones.ASPECTO_VALORES[Opciones.clamp(Opciones.get(this, Opciones.ASPECTO), Opciones.ASPECTO_VALORES.length)];
        int vw = sw, vh = sh;                                   // view size (the visible picture)
        if (aspect > 0) {
            if ((float) sw / sh > aspect) vw = even(sh * aspect);
            else vh = even(sw / aspect);
        }
        int res = Opciones.RES_VALORES[Opciones.clamp(Opciones.get(this, Opciones.RES), Opciones.RES_VALORES.length)];
        int rw = vw, rh = vh;                                   // render buffer size
        if (res == 0) {
            if (vw > RENDER_MAX) { rw = RENDER_MAX; rh = even((float) vh * RENDER_MAX / vw); }
        } else if (res > 0 && res < vh) {
            rh = res; rw = even((float) vw * res / vh);
        }

        // touch precision: millimetres -> render pixels
        float pxPerMm = (dm.xdpi > 0 ? dm.xdpi : dm.densityDpi) / 25.4f * ((float) rw / vw);
        float zona = Opciones.ZONA_VALORES[Opciones.clamp(Opciones.get(this, Opciones.ZONA_MUERTA), Opciones.ZONA_VALORES.length)];
        float asis = Opciones.ASISTENTE_VALORES[Opciones.clamp(Opciones.get(this, Opciones.ASISTENTE), Opciones.ASISTENTE_VALORES.length)];
        nativeSetenv("W64_TOUCH_SLOP_PX", String.format(Locale.ROOT, "%.1f", zona * pxPerMm));
        nativeSetenv("W64_TOUCH_SNAP_PX", String.format(Locale.ROOT, "%.1f", asis * pxPerMm));

        if (vw == sw && vh == sh && rw == sw && rh == sh) {
            Log.i("Mewgenics", "render surface = display " + sw + "x" + sh);
        } else {
            Log.i("Mewgenics", "view " + vw + "x" + vh + ", render " + rw + "x" + rh + " (display " + sw + "x" + sh + ")");
            // SurfaceView measures itself at the fixed size under SDL's WRAP_CONTENT layout params:
            // give it the view size explicitly so the compositor scales the buffer up; centred
            // on black for a different aspect ratio
            RelativeLayout.LayoutParams lp = (vw == sw && vh == sh)
                    ? new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    : new RelativeLayout.LayoutParams(vw, vh);
            lp.addRule(RelativeLayout.CENTER_IN_PARENT);
            mSurface.setLayoutParams(lp);
            mSurface.getHolder().setFixedSize(rw, rh);
            nativeSetenv("W64_RENDER_SIZE", rw + "x" + rh);
        }
        if (mLayout != null) mLayout.setBackgroundColor(Color.BLACK);

        // tell the display what we render at: lets a 120 Hz panel drop to 60 Hz (less power)
        if (fps > 0 && Build.VERSION.SDK_INT >= 30) {
            mSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder h) {}
                @Override public void surfaceDestroyed(SurfaceHolder h) {}
                @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
                    try { h.getSurface().setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE); }
                    catch (RuntimeException e) { Log.w("Mewgenics", "setFrameRate: " + e); }
                }
            });
        }
    }
}
