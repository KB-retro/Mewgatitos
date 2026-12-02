package ch.plum.mewgenics;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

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

    // live changes from the quick menu (android_main.c)
    static native void nativeSetFilter(int mode, int strength);
    static native void nativeSetFpsLimit(int fps);
    static native long nativeFrames();
    static native String nativePopAchievement();
    static native void nativeArmRightClick();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Surface frameRateSurface;
    private TextView fpsView;
    private FrameLayout menu;
    private long fpsFrames, fpsTime;
    private TextView banner;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (mSurface == null) return;

        // ---- options for the runtime (read by the game thread, which starts later)
        int fps = Opciones.FPS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_VALORES.length)];
        nativeSetenv("W64_SETTINGS", Opciones.ajustesJuego(this));
        nativeSetenv("W64_TOUCH_ZOOM", Opciones.flag(this, Opciones.GESTO_ZOOM) ? "1" : "0");
        nativeSetenv("W64_TOUCH_PAN", Opciones.flag(this, Opciones.GESTO_CAMARA) ? "1" : "0");
        nativeSetenv("W64_FPS_IDLE", Integer.toString(Opciones.AHORRO_FPS[Opciones.clamp(Opciones.get(this, Opciones.AHORRO), Opciones.AHORRO_FPS.length)]));
        nativeSetenv("W64_NOLETTERBOX", Opciones.flagDef(this, Opciones.SIN_FRANJAS, true) ? "1" : "0");
        int idioma = Opciones.idiomaEfectivo(this);
        if (idioma >= 0) nativeSetenv("W64_STEAM_LANG", Opciones.IDIOMA_STEAM[idioma]);
        nativeSetenv("W64_FPS_LIMIT", Integer.toString(fps));
        int filtro = Opciones.clamp(Opciones.get(this, Opciones.FILTRO), Opciones.FILTRO_NOMBRES.length);
        nativeSetenv("W64_POSTFX", filtro + ":" + Opciones.get(this, Opciones.FILTRO_FUERZA));
        if (Opciones.flag(this, Opciones.NUCLEOS)) nativeSetenv("W64_BIGCORES", "1");
        if (Opciones.flag(this, Opciones.PULSACION_LARGA)) nativeSetenv("W64_TOUCH_LONGPRESS_MS", "550");
        SDLSurface.sHaptic = false;
        SDLSurface.sOnTouchDown = () -> Logros.vibrar(this, Opciones.vibracion(this), 12);
        // controller sticks
        nativeSetenv("W64_STICK_SENS", Integer.toString(Opciones.SENS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.SENS_STICK), Opciones.SENS_VALORES.length)]));
        nativeSetenv("W64_CAM_SENS", Integer.toString(Opciones.SENS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.SENS_CAMARA), Opciones.SENS_VALORES.length)]));
        nativeSetenv("W64_STICK_DEADZONE", Integer.toString(Opciones.ZONA_STICK_VALORES[Opciones.clamp(Opciones.get(this, Opciones.ZONA_STICK), Opciones.ZONA_STICK_VALORES.length)]));
        if (Opciones.flag(this, Opciones.SOSTENIDO) && Build.VERSION.SDK_INT >= 24) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isSustainedPerformanceModeSupported()) getWindow().setSustainedPerformanceMode(true);
        }

        // ---- picture: aspect ratio (letterboxed view) and render resolution (buffer scaled by the compositor)
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        int sw = Math.max(dm.widthPixels, dm.heightPixels), sh = Math.min(dm.widthPixels, dm.heightPixels);
        float aspect = Opciones.ASPECTO_VALORES[Opciones.clamp(Opciones.get(this, Opciones.ASPECTO), Opciones.ASPECTO_VALORES.length)];
        int vw = sw, vh = sh;                                   // picture size in the game's aspect ratio
        if (aspect > 0) {
            if ((float) sw / sh > aspect) vw = even(sh * aspect);
            else vh = even(sw / aspect);
        }
        // "stretch": the picture keeps the chosen aspect ratio for the game but the view fills the
        // screen, so the compositor stretches it (no bars, shapes slightly wider)
        boolean estirar = aspect > 0 && Opciones.get(this, Opciones.AJUSTE) == 1;
        int res = Opciones.RES_VALORES[Opciones.clamp(Opciones.get(this, Opciones.RES), Opciones.RES_VALORES.length)];
        int rw = vw, rh = vh;                                   // render buffer size
        if (res == 0) {
            if (vw > RENDER_MAX) { rw = RENDER_MAX; rh = even((float) vh * RENDER_MAX / vw); }
        } else if (res > 0 && res < vh) {
            rh = res; rw = even((float) vw * res / vh);
        }

        // touch precision: millimetres -> render pixels
        float pxPerMm = (dm.xdpi > 0 ? dm.xdpi : dm.densityDpi) / 25.4f
                * (estirar ? 0.5f * ((float) rw / sw + (float) rh / sh) : (float) rw / vw);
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
            RelativeLayout.LayoutParams lp = (estirar || (vw == sw && vh == sh))
                    ? new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    : new RelativeLayout.LayoutParams(vw, vh);
            lp.addRule(RelativeLayout.CENTER_IN_PARENT);
            mSurface.setLayoutParams(lp);
            mSurface.getHolder().setFixedSize(rw, rh);
            nativeSetenv("W64_RENDER_SIZE", rw + "x" + rh);
        }
        if (mLayout != null) mLayout.setBackgroundColor(Color.BLACK);

        // tell the display what we render at: lets a 120 Hz panel drop to 60 Hz (less power)
        if (Build.VERSION.SDK_INT >= 30) {
            mSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder h) {}
                @Override public void surfaceDestroyed(SurfaceHolder h) { frameRateSurface = null; }
                @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
                    frameRateSurface = h.getSurface();
                    aplicarFrecuencia();
                }
            });
        }

        // ---- FPS counter (top left, over the game)
        fpsView = new TextView(this);
        fpsView.setTextColor(Color.rgb(140, 255, 140));
        fpsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        fpsView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        fpsView.setShadowLayer(dp(2), 0, 0, Color.BLACK);
        fpsView.setBackgroundColor(Color.argb(110, 0, 0, 0));
        fpsView.setPadding(dp(6), dp(2), dp(6), dp(2));
        fpsView.setVisibility(View.GONE);
        RelativeLayout.LayoutParams lpf = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpf.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lpf.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
        lpf.leftMargin = dp(8); lpf.topMargin = dp(8);
        if (mLayout != null) mLayout.addView(fpsView, lpf);

        // ---- achievement banner (top centre)
        banner = new TextView(this);
        banner.setTextColor(Color.rgb(30, 20, 10));
        banner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        banner.setTypeface(Typeface.DEFAULT_BOLD);
        banner.setBackground(fondo(ACENTO, 14));
        banner.setPadding(dp(16), dp(8), dp(16), dp(8));
        banner.setVisibility(View.GONE);
        RelativeLayout.LayoutParams lpb = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpb.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lpb.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lpb.topMargin = dp(12);
        if (mLayout != null) mLayout.addView(banner, lpb);

        if (Opciones.flag(this, Opciones.BOTONES)) crearBotones();
    }

    // ---------------------------------------------------------------- on-screen buttons
    private TextView botonDerecho;
    private TextView boton(String t) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(TEXTO);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(fondo(Color.argb(150, 20, 14, 18), 26));
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        return b;
    }
    private void tecla(int keycode, boolean down) {
        try { if (down) SDLActivity.onNativeKeyDown(keycode); else SDLActivity.onNativeKeyUp(keycode); }
        catch (UnsatisfiedLinkError e) { Log.w("Mewgenics", "key: " + e); }
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void crearBotones() {
        if (mLayout == null) return;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        botonDerecho = boton("🖱\nDerecho");
        botonDerecho.setOnClickListener(v -> {
            try { nativeArmRightClick(); } catch (UnsatisfiedLinkError ignored) { }
            botonDerecho.setBackground(fondo(Color.argb(220, 255, 160, 60), 26));
            ui.postDelayed(() -> botonDerecho.setBackground(fondo(Color.argb(150, 20, 14, 18), 26)), 2500);
            Logros.vibrar(this, Opciones.vibracion(this), 15);
        });
        TextView tactica = boton("👁\nTáctica");
        tactica.setOnTouchListener((v, ev) -> {                  // vista táctica mientras se mantiene (Ctrl izq.)
            int a = ev.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) { tecla(KeyEvent.KEYCODE_CTRL_LEFT, true); v.setAlpha(0.6f); }
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) { tecla(KeyEvent.KEYCODE_CTRL_LEFT, false); v.setAlpha(1f); }
            return true;
        });
        TextView fin = boton("⏭\nFin turno");
        fin.setOnClickListener(v -> {
            tecla(KeyEvent.KEYCODE_F8, true);
            ui.postDelayed(() -> tecla(KeyEvent.KEYCODE_F8, false), 90);
            Logros.vibrar(this, Opciones.vibracion(this), 20);
        });
        for (TextView b : new TextView[] { botonDerecho, tactica, fin }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(62), dp(56));
            lp.topMargin = dp(8);
            col.addView(b, lp);
        }
        col.setAlpha(0.9f);
        RelativeLayout.LayoutParams lpc = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpc.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        lpc.addRule(RelativeLayout.CENTER_VERTICAL);
        lpc.rightMargin = dp(6);
        mLayout.addView(col, lpc);
    }

    // ---------------------------------------------------------------- achievements: banner
    private final Runnable tickLogros = new Runnable() {
        @Override public void run() {
            String n = null;
            try { n = nativePopAchievement(); } catch (UnsatisfiedLinkError ignored) { }
            if (n != null && banner != null) {
                banner.setText("🏆  ¡Logro desbloqueado!  " + Logros.bonito(n));
                banner.setVisibility(View.VISIBLE);
                banner.bringToFront();
                if (Opciones.flagDef(MewActivity.this, Opciones.VIB_LOGROS, true))
                    Logros.vibrar(MewActivity.this, Math.max(2, Opciones.vibracion(MewActivity.this)), 220);
                ui.removeCallbacks(ocultarBanner);
                ui.postDelayed(ocultarBanner, 4500);
                if (menu != null && listaLogros != null) Logros.rellenar(MewActivity.this, listaLogros, TEXTO, TENUE, ACENTO);
            }
            ui.postDelayed(this, 1000);
        }
    };
    private final Runnable ocultarBanner = () -> { if (banner != null) banner.setVisibility(View.GONE); };
    private LinearLayout listaLogros;

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private int fpsElegidos() {
        return Opciones.FPS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_VALORES.length)];
    }
    private void aplicarFrecuencia() {
        if (Build.VERSION.SDK_INT < 30 || frameRateSurface == null || !frameRateSurface.isValid()) return;
        int fps = fpsElegidos();
        try {
            frameRateSurface.setFrameRate(fps > 0 ? fps : 0f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        } catch (RuntimeException e) { Log.w("Mewgenics", "setFrameRate: " + e); }
    }

    /** Options changed in the launcher (or the quick menu) apply to the running game at once. */
    private void aplicarEnVivo() {
        try {
            nativeSetFilter(Opciones.clamp(Opciones.get(this, Opciones.FILTRO), Opciones.FILTRO_NOMBRES.length),
                    Opciones.get(this, Opciones.FILTRO_FUERZA));
            nativeSetFpsLimit(fpsElegidos());
        } catch (UnsatisfiedLinkError e) { Log.w("Mewgenics", "live options: " + e); }
        aplicarFrecuencia();
        mostrarFps(Opciones.flag(this, Opciones.CONTADOR_FPS));
    }

    @Override protected void onResume() {
        super.onResume();
        if (mSurface != null) aplicarEnVivo();
        ui.removeCallbacks(tickLogros);
        ui.postDelayed(tickLogros, 1000);
    }

    @Override protected void onPause() {
        ui.removeCallbacks(tickFps);
        ui.removeCallbacks(tickLogros);
        super.onPause();
    }

    // ---------------------------------------------------------------- FPS counter
    private final Runnable tickFps = new Runnable() {
        @Override public void run() {
            long now = System.nanoTime(), f;
            try { f = nativeFrames(); } catch (UnsatisfiedLinkError e) { return; }
            if (fpsTime != 0 && now > fpsTime) {
                double v = (f - fpsFrames) * 1e9 / (now - fpsTime);
                fpsView.setText(String.format(Locale.ROOT, "%.0f FPS", v));
            }
            fpsFrames = f; fpsTime = now;
            ui.postDelayed(this, 500);
        }
    };
    private void mostrarFps(boolean on) {
        if (fpsView == null) return;
        ui.removeCallbacks(tickFps);
        fpsView.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) { fpsTime = 0; fpsView.setText("… FPS"); ui.post(tickFps); }
    }

    // ---------------------------------------------------------------- Back button: quick menu
    private boolean menuRapido() { return Opciones.get(this, Opciones.BOTON_ATRAS) == 0; }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        // a controller's Back/Select button belongs to the game (it has its own bindings)
        // (SOURCE_GAMEPAD shares its low "button" bit with SOURCE_KEYBOARD - the phone's Back key - so
        // compare the whole class, not any bit)
        int src = event.getSource();
        boolean mando = (src & android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD
                || (src & android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK;
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && !mando && (menu != null && menu.getVisibility() == View.VISIBLE || menuRapido())) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) alternarMenu();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (menuRapido() || (menu != null && menu.getVisibility() == View.VISIBLE)) { alternarMenu(); return; }
        super.onBackPressed();
    }

    private void enviarEscape() {
        try {
            SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_ESCAPE);
            ui.postDelayed(() -> SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_ESCAPE), 80);
        } catch (UnsatisfiedLinkError e) { Log.w("Mewgenics", "escape: " + e); }
    }

    private void alternarMenu() {
        if (menu == null) construirMenu();
        if (menu == null) return;
        boolean ver = menu.getVisibility() != View.VISIBLE;
        menu.setVisibility(ver ? View.VISIBLE : View.GONE);
        if (ver) {
            menu.bringToFront();
            menu.setAlpha(0f);
            menu.animate().alpha(1f).setDuration(160).start();
            if (menuPanel != null) {
                menuPanel.setScaleX(0.92f); menuPanel.setScaleY(0.92f);
                menuPanel.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
            }
        }
    }

    private static final int TEXTO = Color.rgb(236, 232, 242), ACENTO = Color.rgb(255, 196, 92),
            TARJETA = Color.rgb(36, 28, 47), TENUE = Color.rgb(165, 155, 180);

    private GradientDrawable fondo(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }
    private Button boton(String t, boolean principal) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(principal ? Color.rgb(30, 20, 10) : TEXTO);
        b.setBackground(fondo(principal ? ACENTO : Color.rgb(60, 48, 78), 12));
        return b;
    }
    private Spinner lista(String[] nombres, int sel, java.util.function.IntConsumer al) {
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, nombres) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent); t.setTextColor(TEXTO); return t;
            }
            @Override public View getDropDownView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, cv, parent);
                t.setTextColor(TEXTO); t.setBackgroundColor(TARJETA); t.setPadding(dp(14), dp(10), dp(14), dp(10)); return t;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        Spinner sp = new Spinner(this, Spinner.MODE_DROPDOWN);
        sp.setAdapter(ad);
        sp.setPopupBackgroundDrawable(fondo(TARJETA, 10));
        sp.setBackground(fondo(Color.rgb(52, 42, 66), 10));
        sp.setSelection(sel);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { al.accept(pos); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        return sp;
    }
    private TextView etiqueta(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(TENUE);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        v.setPadding(0, dp(10), 0, dp(4));
        return v;
    }

    private static final int COPIA = 41;

    private Button accion(LinearLayout col, String t, boolean principal, View.OnClickListener l) {
        Button b = boton(t, principal);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        col.addView(b, lp);
        return b;
    }

    private void construirMenu() {
        if (mLayout == null) return;
        menu = new FrameLayout(this);
        menu.setBackgroundColor(Color.argb(160, 0, 0, 0));
        menu.setClickable(true);                                // the game gets no touches while it is open
        menu.setOnClickListener(v -> alternarMenu());           // tap outside the panel: close

        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { Color.argb(248, 44, 32, 30), Color.argb(248, 22, 16, 20) });
        g.setCornerRadius(dp(20));
        g.setStroke(dp(2), Color.argb(160, 255, 170, 80));
        p.setBackground(g);
        p.setPadding(dp(20), dp(14), dp(20), dp(16));
        p.setClickable(true);                                   // taps on the panel do not close it

        TextView t = new TextView(this);
        t.setText("🐾  Menú rápido");
        t.setTextColor(ACENTO);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(10));
        p.addView(t);

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        p.addView(cols);

        // ---- left: actions
        LinearLayout izq = new LinearLayout(this);
        izq.setOrientation(LinearLayout.VERTICAL);
        accion(izq, "▶   Continuar", true, v -> alternarMenu());
        accion(izq, "⏸   Menú del juego (guardar y salir)", false, v -> { alternarMenu(); enviarEscape(); });
        accion(izq, "💾   Copia de seguridad de partidas", false, v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, Copias.nombreSugerido());
            startActivityForResult(i, COPIA);
        });
        Button verLogros = accion(izq, "🏆   Logros", false, null);
        listaLogros = new LinearLayout(this);
        listaLogros.setOrientation(LinearLayout.VERTICAL);
        listaLogros.setVisibility(View.GONE);
        izq.addView(listaLogros);
        verLogros.setOnClickListener(v -> {
            boolean ver = listaLogros.getVisibility() != View.VISIBLE;
            if (ver) Logros.rellenar(this, listaLogros, TEXTO, TENUE, ACENTO);
            listaLogros.setVisibility(ver ? View.VISIBLE : View.GONE);
        });
        TextView ayuda = etiqueta("Gestos: pellizcar = zoom · dos dedos = cámara · toque con dos dedos = clic derecho.");
        izq.addView(ayuda);
        cols.addView(izq, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // ---- right: live settings
        LinearLayout der = new LinearLayout(this);
        der.setOrientation(LinearLayout.VERTICAL);
        der.setPadding(dp(18), 0, 0, 0);
        der.addView(etiqueta("Filtro de imagen"));
        der.addView(lista(Opciones.FILTRO_NOMBRES, Opciones.clamp(Opciones.get(this, Opciones.FILTRO), Opciones.FILTRO_NOMBRES.length), pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.FILTRO, pos).apply();
            aplicarEnVivo();
        }));
        TextView lf = etiqueta("");
        der.addView(lf);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(Opciones.get(this, Opciones.FILTRO_FUERZA));
        sb.setProgressTintList(ColorStateList.valueOf(ACENTO));
        sb.setThumbTintList(ColorStateList.valueOf(ACENTO));
        lf.setText("Intensidad: " + sb.getProgress() + " %");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                lf.setText("Intensidad: " + v + " %");
                if (user) { Opciones.prefs(MewActivity.this).edit().putInt(Opciones.FILTRO_FUERZA, v).apply(); aplicarEnVivo(); }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        der.addView(sb);
        der.addView(etiqueta("Límite de FPS"));
        der.addView(lista(Opciones.FPS_NOMBRES, Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_NOMBRES.length), pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.FPS, pos).apply();
            aplicarEnVivo();
        }));
        der.addView(etiqueta("Vibración"));
        der.addView(lista(Opciones.VIB_NOMBRES, Opciones.vibracion(this), pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.VIB_NIVEL, pos).apply();
            Logros.vibrar(this, pos, 40);
        }));
        CheckBox cb = new CheckBox(this);
        cb.setText("Contador de FPS");
        cb.setTextColor(TEXTO);
        cb.setButtonTintList(ColorStateList.valueOf(ACENTO));
        cb.setPadding(dp(4), dp(8), 0, 0);
        cb.setChecked(Opciones.flag(this, Opciones.CONTADOR_FPS));
        cb.setOnCheckedChangeListener((v, on) -> { Opciones.prefs(this).edit().putBoolean(Opciones.CONTADOR_FPS, on).apply(); mostrarFps(on); });
        der.addView(cb);
        cols.addView(der, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView nota = new TextView(this);
        nota.setText("Los cambios se aplican al momento. Resolución, proporción, calidad, gestos y mando se cambian en el lanzador.");
        nota.setTextColor(TENUE);
        nota.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nota.setPadding(0, dp(8), 0, 0);
        p.addView(nota);

        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        int ancho = Math.min(dp(760), (int) (getResources().getDisplayMetrics().widthPixels * 0.9f));
        FrameLayout.LayoutParams lpm = new FrameLayout.LayoutParams(ancho, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lpm.topMargin = dp(12); lpm.bottomMargin = dp(12);
        menu.addView(sv, lpm);
        menuPanel = sv;
        menu.setVisibility(View.GONE);
        mLayout.addView(menu, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View menuPanel;

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != COPIA || res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri u = data.getData();
        new Thread(() -> {
            String m;
            try { m = "✔ Copia guardada (" + Copias.exportar(this, Launcher.userDir(this), u) + " archivos)"; }
            catch (Exception e) { m = "✖ No se pudo guardar la copia: " + e.getMessage(); }
            String mm = m;
            ui.post(() -> android.widget.Toast.makeText(this, mm, android.widget.Toast.LENGTH_LONG).show());
        }, "copia").start();
    }
}
