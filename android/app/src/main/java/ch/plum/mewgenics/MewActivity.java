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
import android.view.InputDevice;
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
    static native void nativeSetRumbler(MewActivity a);
    static native void nativeArmRightClick();
    static native void nativeSetPaused(boolean on);
    static native void nativeTruco(String cmd);
    static native String nativeTrucos();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Surface frameRateSurface;
    private TextView fpsView;
    private FrameLayout menu;
    private boolean menuConTrucos;
    private long fpsFrames, fpsTime;
    private TextView banner;

    @Override protected void onCreate(Bundle b) {
        // full screen right after SDL set up the window (before it would crash: SDL still requests window
        // features in onCreate) and before its surface is laid out; the theme is full screen as well
        super.onCreate(b);
        Launcher.registrarFallos(this);                         // own process (":game"): its own crash handler
        Launcher.inmersivo(this);
        if (mSurface == null) return;

        // ---- options for the runtime (read by the game thread, which starts later)
        int fps = Opciones.FPS_VALORES[Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_VALORES.length)];
        nativeSetenv("W64_SETTINGS", Opciones.ajustesJuego(this));
        nativeSetenv("W64_SKIP_INTRO", Opciones.flag(this, Opciones.SALTAR_INTRO) ? "1" : "0");
        // always on in the runtime (it only keeps the game's console at hand); the option shows the menu entry
        nativeSetenv("W64_TRUCOS", "1");
        nativeSetenv("W64_TEX16", Opciones.get(this, Opciones.MEMORIA) >= 2 ? "1" : "0");
        nativeSetenv("W64_TOUCH_ZOOM", Opciones.flag(this, Opciones.GESTO_ZOOM) ? "1" : "0");
        nativeSetenv("W64_TOUCH_PAN", Opciones.flag(this, Opciones.GESTO_CAMARA) ? "1" : "0");
        nativeSetenv("W64_FPS_IDLE", Integer.toString(Opciones.AHORRO_FPS[Opciones.clamp(Opciones.get(this, Opciones.AHORRO), Opciones.AHORRO_FPS.length)]));
        // the game's own 16:9 picture with its black bars (aspect / stretch / fill options removed in 0.7.9)
        nativeSetenv("W64_NOLETTERBOX", "0");
        int idioma = Opciones.idiomaEfectivo(this);
        if (idioma >= 0) nativeSetenv("W64_STEAM_LANG", Opciones.IDIOMA_STEAM[idioma]);
        nativeSetenv("W64_FPS_LIMIT", Integer.toString(fps));
        nativeSetenv("W64_RUMBLE", "1");
        try { nativeSetRumbler(this); } catch (UnsatisfiedLinkError e) { Log.w("Mewgenics", "rumble: " + e); }                 // forwarded always; rumble() applies the live option
        int filtro = Opciones.modoFiltro(this);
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
        float aspect = 0f;                                     // full screen; the game adds its own bars
        int vw = sw, vh = sh;                                   // picture size in the game's aspect ratio
        if (aspect > 0) {
            if ((float) sw / sh > aspect) vw = even(sh * aspect);
            else vh = even(sw / aspect);
        }
        // "stretch": the picture keeps the chosen aspect ratio for the game but the view fills the
        // screen, so the compositor stretches it (no bars, shapes slightly wider)
        boolean estirar = false;
        int res = Opciones.RES_VALORES[Opciones.clamp(Opciones.get(this, Opciones.RES), Opciones.RES_VALORES.length)];
        int rw = vw, rh = vh;                                   // render buffer size
        // Pixel (Tensor, ANGLE on PowerVR): a buffer smaller than the view showed flickering green/pink
        // garbage, so the surface keeps the screen's size there whatever the option says
        boolean tensor = Build.VERSION.SDK_INT >= 31 && "Google".equalsIgnoreCase(Build.SOC_MANUFACTURER);
        if (tensor) { res = -1; Log.i("Mewgenics", "Tensor SoC: render at the screen size"); }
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

        // an explicit 8-bit RGBA buffer: SDL leaves the surface format to the driver, and ANGLE on
        // PowerVR showed colour garbage
        mSurface.getHolder().setFormat(android.graphics.PixelFormat.RGBA_8888);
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
        crearBotonMenu();
        if (mLayout != null) {
            mLayout.addOnLayoutChangeListener((v, l, t, r, bo, ol, ot, or, ob) -> {
                if (r - l != or - ol || bo - t != ob - ot) ui.post(this::alCambiarTamano);
            });
            mLayout.post(this::actualizarBotonMenu);
        }

        // Android 13+: the back gesture/button can arrive as a back callback instead of a key event
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                if (menuRapido() || (menu != null && menu.getVisibility() == View.VISIBLE)) alternarMenu();
                else enviarEscape();
            });
        }
    }

    // ---------------------------------------------------------------- on-screen buttons
    private TextView botonDerecho;
    private LinearLayout botonesCol;                            // the on-screen buttons column, null until first shown
    /** Quick menu: the extra on-screen buttons on or off, at once. */
    private void alternarBotones(Button b) {
        boolean on = !Opciones.flag(this, Opciones.BOTONES);
        Opciones.prefs(this).edit().putBoolean(Opciones.BOTONES, on).apply();
        if (on && botonesCol == null) crearBotones();
        if (botonesCol != null) botonesCol.setVisibility(on ? View.VISIBLE : View.GONE);
        b.setText(textoFicha("🖐", on ? "Botones: sí" : "Botones: no"));
    }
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
        botonesCol = col;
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

    // ---------------------------------------------------------------- game rumble -> device vibrator
    /** Called from the game thread (runtime, JNI) when the game rumbles the controller. */
    static int nVibraciones;
    private static int esConsola = -1;
    static boolean consola() {
        if (esConsola < 0) {
            String m = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL).toLowerCase(java.util.Locale.ROOT);
            esConsola = m.matches(".*(anbernic|retroid|ayn|ayaneo|gpd|powkiddy|miyoo|trimui|odin|rg\\d|rp\\d|thor).*") ? 1 : 0;
        }
        return esConsola == 1;
    }

    public void rumble(int amp, int ms) {
        int nivel = Opciones.clamp(Opciones.get(this, Opciones.VIB_JUEGO), Opciones.VIB_NOMBRES.length);
        if (nivel == 0) return;
        amp = Math.min(255, amp * (nivel == 1 ? 5 : nivel == 2 ? 8 : 12) / 8);
        if (amp < 6) return;
        nVibraciones++;
        try {
            android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            // handheld motors need ~60-80 ms to spin up: shorter pulses are not felt
            boolean ampCtl = Build.VERSION.SDK_INT >= 26 && v.hasAmplitudeControl();
            int dur = ampCtl ? Math.max(ms, 60)
                             : Math.max(90, Math.min(160, ms + amp / 3));       // no strength control: longer = stronger
            // handheld consoles (RG477M ...): spinning-mass motor that 60-110 ms pulses do not move; the
            // achievement buzz (220 ms) is felt, so game hits get 150-200 ms there at full strength
            if (consola()) { dur = Math.max(150, Math.min(200, ms + 80)); amp = Math.max(amp, 200); }
            if (Build.VERSION.SDK_INT >= 26)
                v.vibrate(android.os.VibrationEffect.createOneShot(dur,
                        ampCtl ? Math.max(80, Math.min(255, amp)) : android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            else v.vibrate(dur);
        } catch (Exception ignored) { }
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
            }
            ui.postDelayed(this, 1000);
        }
    };
    private final Runnable ocultarBanner = () -> { if (banner != null) banner.setVisibility(View.GONE); };
    private LinearLayout listaLogros;

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) Launcher.inmersivo(this);
    }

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
            nativeSetFilter(Opciones.modoFiltro(this),
                    Opciones.get(this, Opciones.FILTRO_FUERZA));
            nativeSetFpsLimit(fpsElegidos());
        } catch (UnsatisfiedLinkError e) { Log.w("Mewgenics", "live options: " + e); }
        aplicarFrecuencia();
        mostrarFps(Opciones.flag(this, Opciones.CONTADOR_FPS));
    }

    @Override protected void onResume() {
        super.onResume();
        Launcher.inmersivo(this);
        if (mLayout != null) mLayout.requestApplyInsets();
        if (mSurface != null) aplicarEnVivo();
        ui.removeCallbacks(tickLogros);
        ui.postDelayed(tickLogros, 1000);
        actualizarBotonMenu();                                   // the option may have changed in the launcher
    }

    @Override protected void onDestroy() {
        if (oyenteMandos != null) {
            android.hardware.input.InputManager im = (android.hardware.input.InputManager) getSystemService(INPUT_SERVICE);
            if (im != null) im.unregisterInputDeviceListener(oyenteMandos);
            oyenteMandos = null;
        }
        super.onDestroy();
    }

    @Override protected void onPause() {
        cerrarMenu();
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

    /** Back (any device - on handhelds like the Odin 2 it comes from the built-in controller) or the
     * controller's Home/Mode button toggle the quick menu. While the menu is open, the controller moves
     * through it: D-pad/stick = move, A = press, B = close. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int k = event.getKeyCode();
        boolean menuAbierto = menu != null && menu.getVisibility() == View.VISIBLE;
        if (menuAbierto && event.getAction() == KeyEvent.ACTION_DOWN)
            registrarMando("key " + KeyEvent.keyCodeToString(k) + " src " + Integer.toHexString(event.getSource())
                    + " dev " + event.getDeviceId() + " sel " + selR + "," + selC + " foco " + getCurrentFocus());
        boolean abre = (k == KeyEvent.KEYCODE_BACK && menuRapido()) || k == KeyEvent.KEYCODE_BUTTON_MODE;
        if (menuAbierto && UiMando.editando != null && (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) UiMando.terminarEdicion();
            return true;
        }
        if (abre || (menuAbierto && (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B))) {
            abiertoConMando = (event.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK || k == KeyEvent.KEYCODE_BUTTON_MODE;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) alternarMenu();
            return true;
        }
        if (menuAbierto) {
            int dir = k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : k == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                    : k == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : k == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
            if (dir != 0) { if (event.getAction() == KeyEvent.ACTION_DOWN) navegarMenu(dir); return true; }
            if (k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_BUTTON_START
                    || k == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) pulsarSeleccion();
                return true;
            }
            int mapa = k;
            if (k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_BUTTON_START) mapa = KeyEvent.KEYCODE_DPAD_CENTER;
            if (mapa != k) event = new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(), mapa,
                    event.getRepeatCount(), event.getMetaState(), event.getDeviceId(), event.getScanCode(), event.getFlags(), InputDevice.SOURCE_DPAD);
            // straight to the menu's views, not to the game
            return getWindow().superDispatchKeyEvent(event) || true;
        }
        return super.dispatchKeyEvent(event);
    }

    /** Stick or hat while the menu is open: one step at once, then a steady repeat while held. */
    private int ejeDir;
    private final Runnable ejeRepetir = new Runnable() {
        @Override public void run() {
            if (ejeDir == 0 || menu == null || menu.getVisibility() != View.VISIBLE) return;
            moverFoco(ejeDir);
            ui.postDelayed(this, 140);
        }
    };
    private void moverFoco(int dir) {
        if (!rejilla.isEmpty()) { navegarMenu(dir); return; }
        View f = menu.findFocus();
        if ((dir == View.FOCUS_LEFT || dir == View.FOCUS_RIGHT) && UiMando.pasar(f, dir == View.FOCUS_RIGHT ? 1 : -1)) return;
        // requestFocusFromTouch: leaves Android's touch mode, in which nothing can hold the focus
        if (f == null) { if (primerBoton != null) primerBoton.requestFocusFromTouch(); return; }
        View n = f.focusSearch(dir);
        if (n != null && esDelMenu(n)) n.requestFocusFromTouch();
    }
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent ev) {
        if (menu == null || menu.getVisibility() != View.VISIBLE) return super.dispatchGenericMotionEvent(ev);
        float x = ev.getAxisValue(android.view.MotionEvent.AXIS_HAT_X), y = ev.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y);
        if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = ev.getAxisValue(android.view.MotionEvent.AXIS_X); y = ev.getAxisValue(android.view.MotionEvent.AXIS_Y); }
        float ax = Math.abs(x), ay = Math.abs(y);
        if (Math.max(ax, ay) > 0.35f) registrarMando("motion src " + Integer.toHexString(ev.getSource()) + " x " + x + " y " + y);
        int d = 0;
        if (Math.max(ax, ay) > 0.55f) d = ax > ay ? (x > 0 ? View.FOCUS_RIGHT : View.FOCUS_LEFT) : (y > 0 ? View.FOCUS_DOWN : View.FOCUS_UP);
        else if (Math.max(ax, ay) > 0.35f && ejeDir != 0) d = ejeDir;
        if (d != ejeDir) {
            ui.removeCallbacks(ejeRepetir);
            ejeDir = d;
            if (d != 0) { moverFoco(d); ui.postDelayed(ejeRepetir, 380); }
        }
        return true;
    }
    private boolean esDelMenu(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == menu) return true;
        return false;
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

    private long ultimoToggle;
    private boolean abiertoConMando;
    private void alternarMenu() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - ultimoToggle < 300) return;                   // key event + back callback of one press
        ultimoToggle = now;
        boolean ver = menu == null || menu.getVisibility() != View.VISIBLE;
        if (ver && menu != null && (menuConTrucos != Opciones.flag(this, Opciones.TRUCOS)
                || menuAncho != mLayout.getWidth() || menuAlto != mLayout.getHeight())) {
            mLayout.removeView(menu);                           // the option changed in the launcher: rebuild
            menu = null;
        }
        if (menu == null) construirMenu();
        if (menu == null) return;
        menu.setVisibility(ver ? View.VISIBLE : View.GONE);
        pausar(ver);
        actualizarBotonMenu();
        if (!ver) { UiMando.terminarEdicion(); UiMando.marcar(null); }
        if (ver) {
            menu.bringToFront();
            soltarTeclado();
            selR = 0; selC = 0;
            if (abiertoConMando || hayMando()) seleccionar(0, 0);
            menu.setAlpha(0f);
            menu.animate().alpha(1f).setDuration(160).start();
            if (menuPanel != null) {
                menuPanel.setScaleX(0.94f); menuPanel.setScaleY(0.94f);
                menuPanel.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(1.3f)).start();
            }
        }
    }
    /** The game may have SDL text input on (its hidden EditText focused, an input method active): the
     * input method sees keys before the activity and swallows the D-pad, so it is let go while the menu
     * is open. */
    private static boolean hayMando() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && ((d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (d.getSources() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)) return true;
        }
        return false;
    }

    private void soltarTeclado() {
        View f = getCurrentFocus();
        if (f != null && !esDelMenu(f)) {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
            f.clearFocus();
        }
        menu.setFocusable(true);
        menu.setFocusableInTouchMode(true);
        menu.requestFocus();
    }

    /** Controller events while the menu is open, for the technical log (files/user/mando.log, 200 lines). */
    private int lineasMando;
    private void registrarMando(String s) {
        if (lineasMando >= 200) return;
        lineasMando++;
        try (java.io.FileWriter w = new java.io.FileWriter(new java.io.File(Launcher.userDir(this), "mando.log"), lineasMando > 1)) {
            w.write(android.os.SystemClock.uptimeMillis() + " " + s + "\n");
        } catch (Exception ignored) { }
    }

    private void pausar(boolean on) {
        try { nativeSetPaused(on); } catch (UnsatisfiedLinkError ignored) { }
    }
    private void cerrarMenu() {
        UiMando.terminarEdicion();
        UiMando.marcar(null);
        if (menu != null && menu.getVisibility() == View.VISIBLE) { menu.setVisibility(View.GONE); pausar(false); }
        actualizarBotonMenu();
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
        resaltarFoco(sp);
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


    private LinearLayout fila(LinearLayout padre, int top) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(top);
        padre.addView(f, lp);
        return f;
    }
    private Button primerBoton;
    private static CharSequence textoFicha(String icono, String nombre) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(icono);
        sb.setSpan(new android.text.style.RelativeSizeSpan(1.35f), 0, icono.length(), 0);
        sb.append("\n").append(nombre);
        return sb;
    }
    /** An action tile of the quick menu: a big icon over its name. */
    private Button accion(LinearLayout f, String icono, String nombre, View.OnClickListener l) {
        Button b = boton("", false);
        b.setText(textoFicha(icono, nombre));
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(0, 0.95f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        if (primerBoton == null) primerBoton = b;
        resaltarFoco(b);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * esc);
        b.setPadding(px(4), px(4), px(4), px(4));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(58), 1f);
        lp.leftMargin = px(4); lp.rightMargin = px(4);
        f.addView(b, lp);
        return b;
    }

    private void resaltarFoco(View v) { UiMando.foco(v, 12); }

    /** Controller grid of the quick menu: rows of focusable views, top to bottom. */
    private final java.util.List<java.util.List<View>> rejilla = new java.util.ArrayList<>();

    /** Selection in the quick menu, kept by the menu itself (row, column of rejilla). */
    private int selR, selC;
    private View seleccionado() {
        if (rejilla.isEmpty()) return null;
        selR = Math.max(0, Math.min(selR, rejilla.size() - 1));
        java.util.List<View> f = rejilla.get(selR);
        selC = Math.max(0, Math.min(selC, f.size() - 1));
        return f.get(selC);
    }
    private void seleccionar(int r, int c) {
        selR = r; selC = c;
        View v = seleccionado();
        UiMando.marcar(v);
        if (v != null && menuPanel instanceof ScrollView) {         // keep it in view on short screens
            android.graphics.Rect rc = new android.graphics.Rect();
            v.getDrawingRect(rc);
            ((ScrollView) menuPanel).offsetDescendantRectToMyCoords(v, rc);
            ((ScrollView) menuPanel).requestChildRectangleOnScreen(v, rc, false);
        }
    }

    private void navegarMenu(int d) {
        View f = seleccionado();
        if (f == null) return;
        if (UiMando.marcado != f) { seleccionar(selR, selC); return; }   // first press: show where we are
        if (UiMando.editando == f) {                            // editing a selector: left/right change it
            if (d == View.FOCUS_LEFT || d == View.FOCUS_RIGHT) { UiMando.pasar(f, d == View.FOCUS_RIGHT ? 1 : -1); return; }
            UiMando.terminarEdicion();                          // up/down: done with it, move on
        }
        java.util.List<View> fila = rejilla.get(selR);
        // a setting row (one "◀ value ▶" selector): left/right change the value straight away
        if ((d == View.FOCUS_LEFT || d == View.FOCUS_RIGHT) && fila.size() == 1 && UiMando.esSelector(f)) {
            UiMando.paso(f, d == View.FOCUS_RIGHT ? 1 : -1);
            return;
        }
        if (d == View.FOCUS_LEFT || d == View.FOCUS_RIGHT) {
            int j = selC + (d == View.FOCUS_RIGHT ? 1 : -1);
            if (j >= 0 && j < fila.size()) seleccionar(selR, j);
            return;
        }
        int i = selR + (d == View.FOCUS_DOWN ? 1 : -1);
        if (i < 0 || i >= rejilla.size()) return;
        java.util.List<View> sig = rejilla.get(i);
        // keep the relative column between rows of different width
        int j = fila.size() == sig.size() ? selC : Math.round((float) selC * (sig.size() - 1) / Math.max(1, fila.size() - 1));
        seleccionar(i, j);
    }

    /** A / Start on the selected element. */
    private void pulsarSeleccion() {
        View v = seleccionado();
        if (v == null) return;
        if (UiMando.marcado != v) { seleccionar(selR, selC); return; }
        // A on a setting: alone in its row (left/right already change it) the next value; side by side
        // with another one (left/right move between them) A starts / ends changing it with left/right
        if (UiMando.esSelector(v)) {
            if (rejilla.get(selR).size() > 1) UiMando.alternarEdicion(v);
            else UiMando.paso(v, 1);
        }
        else v.performClick();
    }

    /** Area for overlays in px: left, top, right, bottom cutout insets, then the layout's width and height. */
    private int[] area() {
        DisplayMetrics d = getResources().getDisplayMetrics();
        int w = mLayout != null && mLayout.getWidth() > 0 ? mLayout.getWidth() : d.widthPixels;
        int h = mLayout != null && mLayout.getHeight() > 0 ? mLayout.getHeight() : d.heightPixels;
        int l = 0, t = 0, r = 0, b = 0;
        if (Build.VERSION.SDK_INT >= 28 && mLayout != null && mLayout.getRootWindowInsets() != null) {
            android.view.DisplayCutout dc = mLayout.getRootWindowInsets().getDisplayCutout();
            if (dc != null) { l = dc.getSafeInsetLeft(); t = dc.getSafeInsetTop(); r = dc.getSafeInsetRight(); b = dc.getSafeInsetBottom(); }
        }
        return new int[] { l, t, r, b, w, h };
    }

    /** Quick-menu scale: every size in the menu is dp * esc, chosen so the whole panel fits the height. */
    private float esc = 1f;
    private int px(float dpv) { return dp(dpv * esc); }
    private int menuAncho, menuAlto;                            // layout size the menu was built for

    private void construirMenu() {
        if (mLayout == null) return;
        primerBoton = null;
        rejilla.clear();
        int[] a = area();
        menuAncho = a[4]; menuAlto = a[5];
        float den = getResources().getDisplayMetrics().density;
        float wDp = (a[4] - a[0] - a[2]) / den, hDp = (a[5] - a[1] - a[3]) / den;

        boolean trucos = Opciones.flag(this, Opciones.TRUCOS);
        menuConTrucos = trucos;
        String[][] nombres = trucos
                ? new String[][] { { "▶", "Continuar" }, { "⏸", "Menú del juego" }, { "🏆", "Logros" }, { "🎲", "Trucos" },
                                   { "💾", "Copia" }, { "🏠", "Lanzador" }, { "✕", "Salir" } }
                : new String[][] { { "▶", "Continuar" }, { "⏸", "Menú del juego" }, { "🏆", "Logros" },
                                   { "💾", "Copia" }, { "🏠", "Lanzador" }, { "✕", "Salir" } };
        // extra on-screen buttons (right click, tactical view, end turn): on/off right here, after "Copia"
        int iBot = trucos ? 5 : 4;
        java.util.List<String[]> nl = new java.util.ArrayList<>(java.util.Arrays.asList(nombres));
        nl.add(iBot, new String[] { "🖐", Opciones.flag(this, Opciones.BOTONES) ? "Botones: sí" : "Botones: no" });
        nombres = nl.toArray(new String[0][]);
        int n = nombres.length;

        // ---- layout for this screen: panel width, action tiles per row, setting columns, then the scale
        // that makes the panel fit the height (4:3 handhelds, 16:9 / 16:10 tablets, 19.5:9 - 21:9 phones)
        float panelDp = Math.max(280, Math.min(wDp - 24, 900));
        int columnas = panelDp >= 560 ? 2 : 1;
        int caben = Math.max(3, (int) ((panelDp - 36) / 112f));
        int filas = (n + caben - 1) / caben;
        int porFila = (n + filas - 1) / filas;                  // balanced rows: 7 -> 4 + 3, never 6 + 1
        int filasAjustes = (6 + columnas - 1) / columnas;
        float necesita = 30 + 44 + filas * 66 + 20 + filasAjustes * 50 + 46;   // dp at scale 1
        esc = Math.max(0.72f, Math.min(1.15f, (hDp - 20) / necesita));
        if (esc * 112 * Math.min(porFila, n) > panelDp - 36) esc = Math.min(esc, (panelDp - 36) / (112f * porFila) * 1.08f);
        esc = Math.max(0.72f, esc);

        menu = new FrameLayout(this);
        menu.setBackgroundColor(Color.argb(170, 0, 0, 0));
        menu.setPadding(a[0], a[1], a[2], a[3]);               // stay clear of the camera cutout
        menu.setClickable(true);                                // the game gets no touches while it is open
        menu.setOnClickListener(v -> alternarMenu());           // tap outside the panel: close

        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { Color.argb(250, 44, 32, 30), Color.argb(250, 22, 16, 20) });
        g.setCornerRadius(px(20));
        g.setStroke(dp(2), Color.argb(160, 255, 170, 80));
        p.setBackground(g);
        p.setPadding(px(18), px(12), px(18), px(12));
        p.setClickable(true);                                   // taps on the panel do not close it

        // ---- header: title, achievements chip, close
        LinearLayout cab = new LinearLayout(this);
        cab.setOrientation(LinearLayout.HORIZONTAL);
        cab.setGravity(Gravity.CENTER_VERTICAL);
        cab.setPadding(px(4), 0, 0, px(4));
        TextView t = new TextView(this);
        t.setText("🐾  Pausa");
        t.setTextColor(ACENTO);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 21 * esc);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setShadowLayer(dp(4), 0, dp(1), Color.BLACK);
        t.setSingleLine(true);
        cab.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chip = new TextView(this);                    // achievements so far, at a glance (tap: the list)
        chip.setText("🏆  " + Logros.resumen(this));
        chip.setTextColor(TEXTO);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * esc);
        chip.setSingleLine(true);
        chip.setPadding(px(12), px(5), px(12), px(5));
        GradientDrawable gc = new GradientDrawable();
        gc.setColor(Color.argb(255, 74, 52, 28));
        gc.setCornerRadius(px(14));
        gc.setStroke(dp(1), Color.argb(150, 255, 170, 80));
        chip.setBackground(gc);
        chip.setOnClickListener(v -> mostrarLogros());
        cab.addView(chip);
        TextView cerrar = new TextView(this);                  // touch: an obvious way back to the game
        cerrar.setText("✕");
        cerrar.setGravity(Gravity.CENTER);
        cerrar.setTextColor(TEXTO);
        cerrar.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16 * esc);
        cerrar.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable gx = new GradientDrawable();
        gx.setShape(GradientDrawable.OVAL);
        gx.setColor(Color.rgb(60, 48, 78));
        cerrar.setBackground(gx);
        cerrar.setOnClickListener(v -> alternarMenu());
        LinearLayout.LayoutParams lpx = new LinearLayout.LayoutParams(px(34), px(34));
        lpx.leftMargin = px(10);
        cab.addView(cerrar, lpx);
        p.addView(cab);

        // ---- actions: tiles (icon over name), balanced rows
        java.util.List<View.OnClickListener> lista = new java.util.ArrayList<>(java.util.Arrays.asList(
            v -> alternarMenu(),
            v -> { alternarMenu(); enviarEscape(); },
            v -> mostrarLogros(),
            v -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, Copias.nombreSugerido());
                startActivityForResult(i, COPIA);
            },
            v -> { cerrarMenu(); startActivity(new Intent(this, Launcher.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); },
            v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Salir")
                    .setMessage("¿Cerrar el juego? Lo que no esté guardado se pierde.")
                    .setPositiveButton("Salir", (d, w) -> Launcher.salir(this))
                    .setNegativeButton("Cancelar", null)
                    .show()));
        if (trucos) lista.add(3, v -> mostrarTrucos());
        lista.add(iBot, v -> alternarBotones((Button) v));   // extra on-screen buttons on/off
        LinearLayout fila = null;
        java.util.List<View> filaVista = null;
        for (int k = 0; k < n; k++) {
            if (k % porFila == 0) {
                fila = fila(p, 8);
                filaVista = new java.util.ArrayList<>();
                rejilla.add(filaVista);
            }
            Button b = accion(fila, nombres[k][0], nombres[k][1], lista.get(k));
            if (k == 0) b.setTextColor(ACENTO);                  // Continuar: highlighted by its text, so the halo shows
            filaVista.add(b);
        }
        // a short last row keeps the tile width of the full rows
        if (fila != null) for (int k = n % porFila == 0 ? porFila : n % porFila; k < porFila; k++)
            fila.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        View sep = new View(this);
        sep.setBackgroundColor(Color.argb(60, 255, 200, 140));
        LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lps.topMargin = px(12); lps.bottomMargin = px(4);
        p.addView(sep, lps);

        // ---- settings: a grid of "name  ◀ value ▶" cells, two columns when there is room
        int fondoSel = Color.rgb(52, 42, 66);
        java.util.List<Object[]> ajustes = new java.util.ArrayList<>();
        ajustes.add(new Object[] { "Filtro", UiMando.ciclo(this, Opciones.FILTRO_NOMBRES,
                Opciones.clamp(Opciones.get(this, Opciones.FILTRO), Opciones.FILTRO_NOMBRES.length), TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.FILTRO, pos).apply();
            aplicarEnVivo();
        }, 38 * esc, 13.5f * esc) });
        ajustes.add(new Object[] { "Intensidad", UiMando.ciclo(this, UiMando.porcentajes(),
                Math.round(Opciones.get(this, Opciones.FILTRO_FUERZA) / 10f), TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.FILTRO_FUERZA, pos * 10).apply();
            aplicarEnVivo();
        }, 38 * esc, 13.5f * esc) });
        ajustes.add(new Object[] { "Límite de FPS", UiMando.ciclo(this, Opciones.FPS_NOMBRES,
                Opciones.clamp(Opciones.get(this, Opciones.FPS), Opciones.FPS_NOMBRES.length), TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.FPS, pos).apply();
            aplicarEnVivo();
        }, 38 * esc, 13.5f * esc) });
        ajustes.add(new Object[] { "Contador de FPS", UiMando.ciclo(this, new String[] { "No", "Sí" },
                Opciones.flag(this, Opciones.CONTADOR_FPS) ? 1 : 0, TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putBoolean(Opciones.CONTADOR_FPS, pos == 1).apply();
            mostrarFps(pos == 1);
        }, 38 * esc, 13.5f * esc) });
        ajustes.add(new Object[] { "Vibración del juego", UiMando.ciclo(this, Opciones.VIB_NOMBRES,
                Opciones.clamp(Opciones.get(this, Opciones.VIB_JUEGO), Opciones.VIB_NOMBRES.length), TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.VIB_JUEGO, pos).apply();
            Logros.vibrar(this, pos, 60);
        }, 38 * esc, 13.5f * esc) });
        ajustes.add(new Object[] { "Vibración al tocar", UiMando.ciclo(this, Opciones.VIB_NOMBRES, Opciones.vibracion(this),
                TEXTO, fondoSel, pos -> {
            Opciones.prefs(this).edit().putInt(Opciones.VIB_NIVEL, pos).apply();
            Logros.vibrar(this, pos, 40);
        }, 38 * esc, 13.5f * esc) });
        LinearLayout filaAj = null;
        java.util.List<View> filaRej = null;
        for (int k = 0; k < ajustes.size(); k++) {
            if (k % columnas == 0) {
                filaAj = fila(p, 6);
                filaRej = new java.util.ArrayList<>();
                rejilla.add(filaRej);
            }
            LinearLayout sel = (LinearLayout) ajustes.get(k)[1];
            ajuste(filaAj, (String) ajustes.get(k)[0], sel, k % columnas == 0, columnas);
            filaRej.add(sel);
        }

        // ---- footer: how to use it, and reset
        LinearLayout pie = fila(p, 10);
        TextView ayuda = new TextView(this);
        ayuda.setText(hayMando()
                ? (columnas > 1 ? "Ⓐ elegir · Ⓐ en un ajuste y ◀ ▶ para cambiarlo · Ⓑ volver" : "Ⓐ elegir · ◀ ▶ cambiar · Ⓑ volver")
                : "Toca fuera del panel para volver al juego");
        ayuda.setTextColor(TENUE);
        ayuda.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12 * esc);
        ayuda.setMaxLines(2);
        pie.addView(ayuda, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button reset = boton("↺  Restablecer", false);
        reset.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * esc);
        reset.setSingleLine(true);
        reset.setPadding(px(14), 0, px(14), 0);
        reset.setMinHeight(0); reset.setMinimumHeight(0); reset.setMinWidth(0); reset.setMinimumWidth(0);
        reset.setOnClickListener(v -> {
            Opciones.restablecer(this, Opciones.FILTRO, Opciones.FILTRO_FUERZA, Opciones.FPS, Opciones.VIB_JUEGO, Opciones.VIB_NIVEL, Opciones.CONTADOR_FPS);
            aplicarEnVivo();
            mLayout.removeView(menu);                           // rebuild: every selector shows its default
            menu = null;
            construirMenu();
            menu.setVisibility(View.VISIBLE);
            menu.bringToFront();
            seleccionar(rejilla.size() - 1, 0);
        });
        resaltarFoco(reset);
        pie.addView(reset, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(38)));
        java.util.List<View> filaReset = new java.util.ArrayList<>();
        filaReset.add(reset);
        rejilla.add(filaReset);

        ScrollView sv = new ScrollView(this);                   // only scrolls if even the smallest scale does not fit
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(p);
        FrameLayout.LayoutParams lpm = new FrameLayout.LayoutParams(dp(panelDp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lpm.topMargin = dp(8); lpm.bottomMargin = dp(8);
        menu.addView(sv, lpm);
        menuPanel = sv;
        menu.setVisibility(View.GONE);
        mLayout.addView(menu, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Log.i("Mewgenics", String.format(Locale.ROOT, "quick menu for %.0fx%.0f dp: panel %.0f dp, %d per row, %d columns, scale %.2f",
                wDp, hDp, panelDp, porFila, columnas, esc));
    }

    /** A settings cell: name | selector (half of a row with two columns). */
    private void ajuste(LinearLayout fila, String nombre, LinearLayout selector, boolean primera, int columnas) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = new TextView(this);
        l.setText(nombre);
        l.setTextColor(TEXTO);
        l.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14 * esc);
        l.setMaxLines(2);
        l.setPadding(px(4), 0, px(6), 0);
        f.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        f.addView(selector, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, columnas > 1 ? 1.25f : 1.6f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!primera) lp.leftMargin = px(14);
        fila.addView(f, lp);
    }

    /** The screen changed size (rotation lock off, split screen, a foldable): the menu is built again. */
    private void alCambiarTamano() {
        if (mLayout == null) return;
        if (menu != null && (menuAncho != mLayout.getWidth() || menuAlto != mLayout.getHeight())) {
            boolean visible = menu.getVisibility() == View.VISIBLE;
            UiMando.terminarEdicion();
            UiMando.marcar(null);
            mLayout.removeView(menu);
            menu = null;
            if (visible) {
                construirMenu();
                menu.setVisibility(View.VISIBLE);
                menu.bringToFront();
                if (abiertoConMando || hayMando()) seleccionar(Math.min(selR, rejilla.size() - 1), 0);
            }
        }
        actualizarBotonMenu();
    }

    // ---------------------------------------------------------------- on-screen quick-menu button
    /** A small round button in a corner (in the black bars when the screen has them) for touch-only
     * devices: it opens the quick menu. Drag it to move it; the place is remembered. */
    private TextView botonMenu;
    private float bmX0, bmY0, bmDx, bmDy;
    private boolean bmArrastre;
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void crearBotonMenu() {
        if (mLayout == null || botonMenu != null) return;
        botonMenu = new TextView(this);
        botonMenu.setText("☰");
        botonMenu.setGravity(Gravity.CENTER);
        botonMenu.setTextColor(TEXTO);
        botonMenu.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        botonMenu.setTypeface(Typeface.DEFAULT_BOLD);
        botonMenu.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.argb(160, 24, 18, 22));
        g.setStroke(dp(1.5f), Color.argb(190, 255, 196, 92));
        botonMenu.setBackground(g);
        botonMenu.setAlpha(0.7f);
        botonMenu.setContentDescription("Menú rápido");
        botonMenu.setVisibility(View.GONE);
        botonMenu.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    bmX0 = ev.getRawX(); bmY0 = ev.getRawY();
                    bmDx = v.getX() - bmX0; bmDy = v.getY() - bmY0;
                    bmArrastre = false;
                    v.setAlpha(1f);
                    v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(80).start();
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!bmArrastre && Math.hypot(ev.getRawX() - bmX0, ev.getRawY() - bmY0) > dp(12)) bmArrastre = true;
                    if (bmArrastre) situarBotonMenu(ev.getRawX() + bmDx, ev.getRawY() + bmDy);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(80).start();
                    v.setAlpha(0.7f);
                    if (bmArrastre) {
                        int[] a = area();
                        int t = v.getWidth();
                        Opciones.prefs(this).edit()
                                .putFloat("boton_menu_x", v.getX() / Math.max(1, a[4] - t))
                                .putFloat("boton_menu_y", v.getY() / Math.max(1, a[5] - t)).apply();
                        evitarFps();
                    } else if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                        Logros.vibrar(this, Opciones.vibracion(this), 15);
                        abiertoConMando = false;
                        alternarMenu();
                    }
                    return true;
            }
            return false;
        });
        int t = dp(42);
        mLayout.addView(botonMenu, new RelativeLayout.LayoutParams(t, t));
        // controllers plugged in or out: the button follows
        android.hardware.input.InputManager im = (android.hardware.input.InputManager) getSystemService(INPUT_SERVICE);
        if (im != null) {
            oyenteMandos = new android.hardware.input.InputManager.InputDeviceListener() {
                @Override public void onInputDeviceAdded(int id) { actualizarBotonMenu(); }
                @Override public void onInputDeviceRemoved(int id) { actualizarBotonMenu(); }
                @Override public void onInputDeviceChanged(int id) { actualizarBotonMenu(); }
            };
            im.registerInputDeviceListener(oyenteMandos, ui);
        }
    }
    private android.hardware.input.InputManager.InputDeviceListener oyenteMandos;

    private void situarBotonMenu(float x, float y) {
        int[] a = area();
        int t = dp(42);
        botonMenu.setX(Math.max(a[0], Math.min(x, a[4] - a[2] - t)));
        botonMenu.setY(Math.max(a[1], Math.min(y, a[5] - a[3] - t)));
    }

    /** Default place: the top of the left black bar on long phones, the right end of the top bar on
     * 4:3 / 16:10 screens, the top left corner on 16:9; a place the player dragged it to wins. */
    private void colocarBotonMenu() {
        if (botonMenu == null) return;
        int[] a = area();
        int w = a[4], h = a[5], t = dp(42), m = dp(8);
        float fx = Opciones.prefs(this).getFloat("boton_menu_x", -1f), fy = Opciones.prefs(this).getFloat("boton_menu_y", -1f);
        float x, y;
        if (fx >= 0 && fy >= 0) { x = fx * (w - t); y = fy * (h - t); }
        else {
            float asp = (float) w / h, juego = 16f / 9f;
            if (asp > juego + 0.03f) {
                float barra = (w - h * juego) / 2f;
                x = barra >= t + m ? Math.max(a[0] + m / 2f, (barra - t) / 2f) : a[0] + m;
                y = a[1] + m;
            } else if (asp < juego - 0.03f) {
                float barra = (h - w / juego) / 2f;
                x = w - a[2] - m - t;
                y = barra >= t + m / 2f ? Math.max(a[1], (barra - t) / 2f) : a[1] + m;
            } else { x = a[0] + m; y = a[1] + m; }
        }
        situarBotonMenu(x, y);
        evitarFps();
    }

    /** The FPS counter (top left) moves below the button when they would overlap. */
    private void evitarFps() {
        if (fpsView == null) return;
        boolean choca = botonMenu != null && botonMenu.getVisibility() == View.VISIBLE
                && botonMenu.getX() < dp(120) && botonMenu.getY() < dp(36);
        fpsView.setTranslationY(choca ? botonMenu.getY() + dp(42) + dp(4) - dp(8) : 0);
    }

    /** A real controller (with A/B buttons) is connected: built-in pads of handhelds count too. */
    private static boolean hayMandoReal() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int s = d.getSources();
            if ((s & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD && (s & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) continue;
            boolean[] k = d.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B);
            if (k[0] || k[1]) return true;
        }
        return false;
    }

    private void actualizarBotonMenu() {
        if (botonMenu == null) return;
        int modo = Opciones.clamp(Opciones.get(this, Opciones.BOTON_MENU), Opciones.BOTON_MENU_NOMBRES.length);
        boolean abierto = menu != null && menu.getVisibility() == View.VISIBLE;
        boolean ver = !abierto && (modo == 1 || (modo == 0 && !hayMandoReal()));
        botonMenu.setVisibility(ver ? View.VISIBLE : View.GONE);
        if (ver) { botonMenu.bringToFront(); colocarBotonMenu(); }
        else evitarFps();
    }

    // ------------------------------------------------------------------ trucos
    /** One cheat: a command of the game's own developer console (runtime/src/trucos.c). */
    private static final class Truco {
        final String grupo, nombre, desc, cmd, aviso;
        Truco(String grupo, String nombre, String desc, String cmd, String aviso) {
            this.grupo = grupo; this.nombre = nombre; this.desc = desc; this.cmd = cmd; this.aviso = aviso;
        }
    }
    // group -> command the scene registers when the group works (combat, expedition, house, always)
    private static final String[][] GRUPOS = {
        { "⚔  Combate", "killall", "Solo durante un combate" },
        { "🎒  Expedición", "set_mapflag", "Solo durante una expedición (mapa o combate)" },
        { "🏠  Casa", "upgrade_all", "Solo en la casa" },
        { "🔓  Progreso", "UnlockClass", "No disponible ahora" },
    };
    private static final Truco[] TRUCOS = {
        new Truco("⚔  Combate", "Ganar el combate", "Derrota a todos los enemigos al momento.", "win", null),
        new Truco("⚔  Combate", "Eliminar a los enemigos", "Acaba con todos los enemigos del tablero.", "killall", null),
        new Truco("⚔  Combate", "Recargar acciones", "Tus gatos recuperan sus acciones del turno.", "refresh_turns", null),
        new Truco("⚔  Combate", "Equipo aleatorio", "Equipa al gato seleccionado con objetos al azar.", "swagout", null),
        new Truco("⚔  Combate", "Ocultar / mostrar interfaz", "Para capturas limpias. Vuelve a pulsarlo para recuperarla.", "nohud", null),
        new Truco("🎒  Expedición", "+100 monedas", "Monedas para la expedición en curso.", "ObtainCoins 100", null),
        new Truco("🎒  Expedición", "+50 comida", "Comida para la expedición en curso.", "ObtainFood 50", null),
        new Truco("🎒  Expedición", "Objetos aleatorios", "Añade objetos al azar al inventario de la expedición.", "ObtainRandomItems", null),
        new Truco("🏠  Casa", "Mueble aleatorio", "Recibes un mueble al azar.", "get_furniture random", null),
        new Truco("🏠  Casa", "Mueble raro", "Recibes un mueble raro al azar.", "get_rare_furniture random", null),
        new Truco("🏠  Casa", "Amistad máxima", "Máximo favor con todos los personajes.", "max_npc_favor all", null),
        new Truco("🏠  Casa", "Casa al máximo", "Termina todas las mejoras de la casa.",
                "upgrade_all", "Las mejoras se completan pasando el día: se termina el día actual."),
        new Truco("🔓  Progreso", "Todas las clases", "Desbloquea todas las clases de gato.", "UnlockClass all",
                "No se puede deshacer en esta partida."),
        new Truco("🔓  Progreso", "Todo el contenido", "Desbloquea todas las zonas y el contenido de las expediciones.",
                "UnlockAllAdventureContent", "No se puede deshacer. Termina el día y cuenta como logros."),
        new Truco("🔓  Progreso", "Todos los desbloqueos", "Activa todos los desbloqueos de progreso del juego.",
                "TriggerAllProgressionUnlocks", "No se puede deshacer. Termina el día y desbloquea casi todos los logros."),
        new Truco("🔓  Progreso", "Saltar el tutorial", "Da el tutorial por completado.", "skip_tutorial",
                "No se puede deshacer en esta partida."),
    };

    private void mostrarTrucos() {
        String hay = "";
        try { hay = nativeTrucos(); } catch (UnsatisfiedLinkError ignored) { }
        java.util.Set<String> cmds = new java.util.HashSet<>(java.util.Arrays.asList(hay == null ? new String[0] : hay.split(" ")));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(8), dp(16), dp(8));
        android.app.AlertDialog[] dlg = new android.app.AlertDialog[1];
        View primero = null;
        for (String[] gr : GRUPOS) {
            boolean ok = cmds.contains(gr[1]);
            TextView h = new TextView(this);
            h.setText(gr[0] + (ok ? "" : "   ·  " + gr[2]));
            h.setTextColor(ok ? ACENTO : TENUE);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(dp(2), dp(12), 0, dp(4));
            l.addView(h);
            for (Truco t : TRUCOS) {
                if (!t.grupo.equals(gr[0])) continue;
                boolean disp = ok && cmds.contains(t.cmd.split(" ")[0]);
                Button b = boton(t.nombre, false);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                b.setPadding(dp(14), dp(6), dp(14), dp(6));
                b.setText(t.nombre + "\n" + t.desc);
                b.setEnabled(disp);
                b.setAlpha(disp ? 1f : 0.4f);
                b.setOnClickListener(v -> {
                    if (t.aviso == null) { aplicarTruco(t, dlg[0]); return; }
                    new android.app.AlertDialog.Builder(this)
                            .setTitle(t.nombre)
                            .setMessage(t.desc + "\n\n⚠ " + t.aviso)
                            .setPositiveButton("Aplicar", (d, w) -> aplicarTruco(t, dlg[0]))
                            .setNegativeButton("Cancelar", null)
                            .show();
                });
                resaltarFoco(b);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(5);
                l.addView(b, lp);
                if (disp && primero == null) primero = b;
            }
        }
        TextView n = new TextView(this);
        n.setText("Son los comandos de desarrollo del propio juego. Se aplican al volver a la partida.");
        n.setTextColor(TENUE);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        n.setPadding(dp(2), dp(12), 0, 0);
        l.addView(n);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(TARJETA);
        sv.addView(l);
        dlg[0] = new android.app.AlertDialog.Builder(this).setTitle("🎲 Trucos").setView(sv).setPositiveButton("Cerrar", null).show();
        if (primero != null) primero.requestFocus();
    }

    private void aplicarTruco(Truco t, android.app.AlertDialog dlg) {
        try { nativeTruco(t.cmd); } catch (UnsatisfiedLinkError e) { return; }
        if (dlg != null) dlg.dismiss();
        cerrarMenu();                                           // the game thread runs it on the next frame
        android.widget.Toast.makeText(this, "🎲 " + t.nombre, android.widget.Toast.LENGTH_SHORT).show();
        Logros.vibrar(this, Opciones.vibracion(this), 30);
    }

    private void mostrarLogros() {
        Logros.dialogo(this, Color.rgb(24, 18, 22), TEXTO, TENUE, ACENTO);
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
