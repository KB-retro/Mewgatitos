package ch.plum.mewgenics;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.Toast;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

/** Pantalla de inicio: datos del juego, importación, opciones y botón de jugar. */
public class Launcher extends Activity {
    private static final int PICK_FOLDER = 1;
    static final String PREFS = Opciones.PREFS;

    private static final int FONDO = Color.rgb(22, 17, 29), TARJETA = Color.rgb(36, 28, 47), ACENTO = Color.rgb(255, 196, 92),
            TEXTO = Color.rgb(236, 232, 242), TENUE = Color.rgb(165, 155, 180);

    private TextView status;
    private ProgressBar bar;
    private Button play, importBtn;
    private GameImporter importer;
    private LinearLayout opciones, pestanas;
    private ScrollView scOpciones;
    private final java.util.List<View> filaInicio = new java.util.ArrayList<>();
    private View btnCerrar;
    private AnimatorSet animFondo;
    private ObjectAnimator animJugar;
    private Brasas brasas;
    private Runnable cerrarPanel;
    private java.util.function.BooleanSupplier panelVisible;
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** Donde se importan los datos del juego (importar / copia por USB). */
    static File importDir(Activity a) { return new File(a.getExternalFilesDir(null), "game"); }
    /** Carpeta OBB de la app (donde una tienda deja los archivos adicionales). */
    static File obbDir(Activity a) { return a.getObbDir(); }
    /** Los datos con los que arranca el juego: la copia importada, si no la carpeta OBB. */
    static File gameDir(Activity a) {
        File imp = importDir(a);
        if (GameImporter.installed(imp)) return imp;
        File obb = obbDir(a);
        if (obb != null && GameImporter.installed(obb)) return obb;
        return imp;
    }
    static File userDir(Activity a) { return new File(a.getExternalFilesDir(null), "user"); }

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable fondo(int color, float radio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radio));
        return g;
    }

    private Button boton(String s, boolean principal) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, principal ? 20 : 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(principal ? Color.rgb(30, 20, 10) : TEXTO);
        b.setBackground(fondo(principal ? ACENTO : Color.rgb(60, 48, 78), 14));
        b.setPadding(dp(18), dp(principal ? 14 : 10), dp(18), dp(principal ? 14 : 10));
        UiMando.foco(b, 14);
        return b;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Relanzado desde el escritorio mientras el juego corre en la misma tarea: mostrar el juego.
        if (!isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && getIntent().hasCategory(Intent.CATEGORY_LAUNCHER)) {
            finish();
            return;
        }
        importDir(this).mkdirs();
        userDir(this).mkdirs();
        registrarFallos(this);
        Opciones.asegurar(this);                               // primera vez: valores recomendados

        // ---------------------------------------------------- fondo: ilustración que respira (zoom y paneo lentos)
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(FONDO);
        ImageView arte = new ImageView(this);
        arte.setImageResource(fondoSegunPantalla());
        arte.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(arte, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        arte.setScaleX(1.06f); arte.setScaleY(1.06f);
        animFondo = new AnimatorSet();
        ObjectAnimator zx = ObjectAnimator.ofFloat(arte, View.SCALE_X, 1.06f, 1.16f);
        ObjectAnimator zy = ObjectAnimator.ofFloat(arte, View.SCALE_Y, 1.06f, 1.16f);
        ObjectAnimator px = ObjectAnimator.ofFloat(arte, View.TRANSLATION_X, -dp(14), dp(14));
        ObjectAnimator py = ObjectAnimator.ofFloat(arte, View.TRANSLATION_Y, dp(6), -dp(8));
        for (ObjectAnimator o : new ObjectAnimator[] { zx, zy, px, py }) {
            o.setRepeatMode(ValueAnimator.REVERSE);
            o.setRepeatCount(ValueAnimator.INFINITE);
            o.setInterpolator(new AccelerateDecelerateInterpolator());
        }
        zx.setDuration(26000); zy.setDuration(26000); px.setDuration(19000); py.setDuration(23000);
        animFondo.playTogether(zx, zy, px, py);

        brasas = new Brasas(this);
        root.addView(brasas, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View sombra = new View(this);                           // degradado para leer lo de abajo
        sombra.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] { Color.argb(240, 12, 9, 14), Color.argb(120, 12, 9, 14), Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0) }));
        root.addView(sombra, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---------------------------------------------------- abajo: estado, Jugar y accesos
        LinearLayout abajo = new LinearLayout(this);
        abajo.setOrientation(LinearLayout.VERTICAL);
        abajo.setPadding(dp(28), dp(12), dp(28), dp(18));
        status = text("", 14, TEXTO, true);
        status.setShadowLayer(dp(3), 0, dp(1), Color.BLACK);
        status.setPadding(0, 0, 0, dp(6));
        abajo.addView(status);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        bar.setProgressTintList(ColorStateList.valueOf(ACENTO));
        abajo.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));

        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(8), 0, 0);
        play = boton("▶  JUGAR", true);
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        play.setLetterSpacing(0.08f);
        play.setOnClickListener(v -> startGame());
        play.setFocusableInTouchMode(false);
        play.setElevation(dp(8));
        fila.addView(play, new LinearLayout.LayoutParams(dp(210), dp(70)));
        // el botón Jugar late suavemente
        animJugar = ObjectAnimator.ofPropertyValuesHolder(play,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.05f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.05f));
        animJugar.setDuration(1100);
        animJugar.setRepeatMode(ValueAnimator.REVERSE);
        animJugar.setRepeatCount(ValueAnimator.INFINITE);
        animJugar.setInterpolator(new AccelerateDecelerateInterpolator());

        View hueco = new View(this);
        fila.addView(hueco, new LinearLayout.LayoutParams(0, 1, 1f));
        Button opcionesBtn = icono("⚙", "Opciones");
        Button partidas = icono("💾", "Partidas");
        Button logros = icono("🏆", "Logros");
        importBtn = icono("📂", "Importar");
        Button ayuda = icono("❔", "Ayuda");
        Button salirBtn = icono("✕", "Salir");
        salirBtn.setOnClickListener(v -> salir(this));
        filaInicio.clear();
        filaInicio.add(play);
        for (Button x : new Button[] { opcionesBtn, partidas, logros, importBtn, ayuda, salirBtn }) filaInicio.add(x);
        for (Button x : new Button[] { opcionesBtn, partidas, logros, importBtn, ayuda, salirBtn }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(70), dp(70));
            lp.leftMargin = dp(8);
            fila.addView(x, lp);
        }
        abajo.addView(fila);
        logros.setOnClickListener(v -> mostrarLogros());
        partidas.setOnClickListener(v -> mostrarPartidas());
        importBtn.setOnClickListener(v -> pickFolder());
        ayuda.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Ayuda")
                .setMessage("Necesitas Mewgenics.exe y resources.gpak (unos 5,1 GB) de tu propia copia de Steam. "
                        + "Usa «Importar» y elige la carpeta de Mewgenics, o copia los dos archivos por USB a\n"
                        + importDir(this).getAbsolutePath() + "\no a la carpeta OBB\n"
                        + (obbDir(this) != null ? obbDir(this).getAbsolutePath() : "Android/obb/ch.plum.mewgenics")
                        + "\n\nControles: toque = clic · arrastrar = arrastrar · toque con dos dedos = clic derecho · "
                        + "pellizcar = zoom · arrastrar con dos dedos = mover la cámara · botón Atrás = menú rápido. "
                        + "En combate, el primer toque en una casilla muestra el camino y el segundo lo confirma.")
                .setPositiveButton("Vale", null)
                .show());
        root.addView(abajo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        // ---------------------------------------------------- opciones a pantalla completa: secciones a la izquierda
        LinearLayout panelCol = new LinearLayout(this);
        panelCol.setOrientation(LinearLayout.HORIZONTAL);
        panelCol.setBackgroundColor(Color.argb(246, 18, 13, 16));
        panelCol.setClickable(true);
        LinearLayout lado = new LinearLayout(this);
        lado.setOrientation(LinearLayout.VERTICAL);
        lado.setPadding(dp(16), dp(16), dp(10), dp(12));
        lado.setBackgroundColor(Color.argb(255, 28, 20, 22));
        TextView cab = text("Opciones", 24, ACENTO, true);
        cab.setPadding(dp(4), 0, 0, dp(10));
        lado.addView(cab);
        pestanas = new LinearLayout(this);
        pestanas.setOrientation(LinearLayout.VERTICAL);
        ScrollView scPest = new ScrollView(this);               // 8 sections do not fit a landscape phone
        scPest.setVerticalScrollBarEnabled(false);
        scPest.addView(pestanas);
        lado.addView(scPest, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Button cerrar = boton("✕  Cerrar", false);
        btnCerrar = cerrar;
        cerrar.setOnClickListener(v -> { if (cerrarPanel != null) cerrarPanel.run(); });
        lado.addView(cerrar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        panelCol.addView(lado, new LinearLayout.LayoutParams(dp(210), ViewGroup.LayoutParams.MATCH_PARENT));
        opciones = new LinearLayout(this);
        opciones.setOrientation(LinearLayout.VERTICAL);
        opciones.setPadding(dp(18), dp(16), dp(22), dp(24));
        ScrollView sc = new ScrollView(this);
        scOpciones = sc;
        sc.addView(opciones);
        panelCol.addView(sc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        construirOpciones();

        int ancho = getResources().getDisplayMetrics().widthPixels;
        View fuera = new View(this);                            // tocar fuera del panel lo cierra
        fuera.setBackgroundColor(Color.argb(110, 0, 0, 0));
        fuera.setVisibility(View.GONE);
        root.addView(fuera, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panelCol.setVisibility(View.GONE);
        root.addView(panelCol, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cerrarPanel = () -> {
            fuera.animate().alpha(0f).setDuration(180).withEndAction(() -> fuera.setVisibility(View.GONE)).start();
            if (filaInicio.size() > 1) filaInicio.get(1).requestFocus();
            panelCol.animate().translationX(ancho).setDuration(220).withEndAction(() -> panelCol.setVisibility(View.GONE)).start();
        };
        fuera.setOnClickListener(v -> cerrarPanel.run());
        opcionesBtn.setOnClickListener(v -> {
            if (panelCol.getVisibility() == View.VISIBLE) { cerrarPanel.run(); return; }
            fuera.setAlpha(0f); fuera.setVisibility(View.VISIBLE); fuera.animate().alpha(1f).setDuration(200).start();
            panelCol.setTranslationX(ancho); panelCol.setVisibility(View.VISIBLE);
            panelCol.animate().translationX(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
            View t0 = pestanas.getChildAt(pestana);
            if (t0 != null) t0.requestFocus();
        });
        panelVisible = () -> panelCol.getVisibility() == View.VISIBLE;

        // entrada: los botones suben y aparecen
        abajo.setAlpha(0f); abajo.setTranslationY(dp(30));
        abajo.animate().alpha(1f).translationY(0f).setDuration(700).setStartDelay(250).setInterpolator(new DecelerateInterpolator()).start();

        setContentView(root);
        refresh();
        mostrarFalloAnterior();
    }

    // -------------------------------------------------------------------- opciones
    private LinearLayout seccion(String titulo) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(fondo(TARJETA, 16));
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        TextView t = text(titulo, 17, ACENTO, true);
        t.setPadding(0, 0, 0, dp(4));
        card.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        opciones.addView(card, lp);
        return card;
    }

    private void nota(LinearLayout card, String s) {
        TextView t = text(s, 12, TENUE, false);
        t.setPadding(0, dp(2), 0, dp(4));
        card.addView(t);
    }

    /** Selector «◀ valor ▶» (táctil y mando). */
    private void selector(LinearLayout card, String etiqueta, String[] nombres, String key) {
        TextView l = text(etiqueta, 14, TEXTO, false);
        l.setPadding(0, dp(8), 0, 0);
        card.addView(l);
        int sel = Opciones.clamp(Opciones.VIB_NIVEL.equals(key) ? Opciones.vibracion(this) : Opciones.get(this, key), nombres.length);
        LinearLayout c = UiMando.ciclo(this, nombres, sel, TEXTO, Color.rgb(52, 42, 66),
                pos -> Opciones.prefs(Launcher.this).edit().putInt(key, pos).apply());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        card.addView(c, lp);
    }

    private void casilla(LinearLayout card, String etiqueta, String key) {
        CheckBox cb = new CheckBox(this);
        cb.setText(etiqueta);
        cb.setTextColor(TEXTO);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cb.setButtonTintList(ColorStateList.valueOf(ACENTO));
        cb.setPadding(dp(4), dp(8), 0, dp(4));
        cb.setChecked(Opciones.flag(this, key));
        UiMando.foco(cb, 10);
        cb.setOnCheckedChangeListener((v, on) -> Opciones.prefs(this).edit().putBoolean(key, on).apply());
        card.addView(cb);
    }

    private void deslizador(LinearLayout card, String etiqueta, String key) {
        TextView l = text(etiqueta, 14, TEXTO, false);
        l.setPadding(0, dp(10), 0, 0);
        card.addView(l);
        card.addView(UiMando.ciclo(this, UiMando.porcentajes(), Math.round(Opciones.get(this, key) / 10f), TEXTO, Color.rgb(52, 42, 66),
                pos -> Opciones.prefs(Launcher.this).edit().putInt(key, pos * 10).apply()));
    }

    /** the illustration drawn for the screen's shape: 4:3 (handhelds), 16:9, or 21:9 (long phones) */
    private int fondoSegunPantalla() {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        float r = (float) Math.max(dm.widthPixels, dm.heightPixels) / Math.max(1, Math.min(dm.widthPixels, dm.heightPixels));
        if (r < 1.55f) return R.drawable.launcher_fondo_43;
        if (r >= 2.05f) return R.drawable.launcher_fondo_ancho;
        return R.drawable.launcher_fondo;
    }

    private static final String[] PESTANAS = { "🎮 Juego", "🖼 Imagen", "👆 Táctil", "🕹 Mando", "📳 Vibración", "⚡ Rendimiento", "🏆 Logros", "❤ Créditos" };
    private static final int LOGROS = 6, CREDITOS = 7;
    private int pestana;

    private void construirOpciones() {
        pestanas.removeAllViews();
        for (int i = 0; i < PESTANAS.length; i++) {
            final int k = i;
            TextView t = text(PESTANAS[i], 15, i == pestana ? Color.rgb(30, 20, 10) : TEXTO, true);
            t.setPadding(dp(14), dp(9), dp(10), dp(9));
            t.setBackground(fondo(i == pestana ? ACENTO : Color.argb(90, 70, 56, 60), 12));
            t.setOnClickListener(v -> { pestana = k; construirOpciones(); arriba(); if (pestanas.getChildAt(k) != null) pestanas.getChildAt(k).requestFocus(); });
            UiMando.foco(t, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            pestanas.addView(t, lp);
        }
        opciones.removeAllViews();
        if (pestana == CREDITOS) { construirCreditos(); return; }
        if (pestana == LOGROS) {
            opciones.removeAllViews();
            Logros.rellenar(this, opciones, TEXTO, TENUE, ACENTO);
            TextView pista = text("Toca un logro (o pulsa A) para ver cómo se consigue.", 12, TENUE, false);
            pista.setPadding(dp(6), dp(8), dp(6), 0);
            opciones.addView(pista);
            opciones.setAlpha(0f);
            opciones.animate().alpha(1f).setDuration(180).start();
            return;
        }
        switch (pestana) {
            case 0: {
                LinearLayout inicio = seccion("Inicio");
                casilla(inicio, "Saltar el vídeo de introducción", Opciones.SALTAR_INTRO);
                LinearLayout juego = seccion("Idioma");
                selector(juego, "Idioma del juego", Opciones.IDIOMA_NOMBRES, Opciones.IDIOMA);
                nota(juego, "«Automático» usa el idioma del teléfono. «Elegir dentro del juego» respeta el que pongas en sus ajustes.");
                LinearLayout menu = seccion("Durante la partida");
                selector(menu, "Botón Atrás", Opciones.ATRAS_NOMBRES, Opciones.BOTON_ATRAS);
                nota(menu, "El menú rápido cambia filtro, FPS, vibración y más al momento, y guarda copias de tus partidas.");
                casilla(menu, "Mostrar contador de FPS", Opciones.CONTADOR_FPS);
                LinearLayout tru = seccion("Trucos");
                casilla(tru, "Activar trucos", Opciones.TRUCOS);
                nota(tru, "Añade «Trucos» al menú rápido: ganar combates, monedas y comida, muebles, desbloqueos… Son los comandos de desarrollo del propio juego. Los desbloqueos cuentan como logros.");
                LinearLayout logr = seccion("Partidas");
                Button part = boton("💾  Copias de seguridad de partidas", false);
                part.setOnClickListener(v -> mostrarPartidas());
                logr.addView(part);
                Button pc = boton("🖥  Partidas del PC (Steam)", false);
                pc.setOnClickListener(v -> mostrarPartidasPc());
                LinearLayout.LayoutParams lpc = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lpc.topMargin = dp(8);
                logr.addView(pc, lpc);
                nota(logr, "Pasa tus partidas del PC al móvil y al revés (archivos steamcampaign01.sav, 02 y 03).");
                LinearLayout ayuda = seccion("Si algo falla");
                Button reg = boton("🧾  Guardar registro técnico", false);
                reg.setOnClickListener(v -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TITLE, "mewgatitos-registro.txt");
                    startActivityForResult(i, REGISTRO);
                });
                ayuda.addView(reg);
                nota(ayuda, "Guarda en un archivo el registro de la última partida (modelo, GPU, errores de gráficos). Envíalo si el juego se ve mal o se cierra.");
                break;
            }
            case 1: {
                LinearLayout per = seccion("Calidad gráfica");
                LinearLayout filaP = new LinearLayout(this);
                filaP.setOrientation(LinearLayout.HORIZONTAL);
                for (int k = 0; k < Opciones.PERFIL_NOMBRES.length; k++) {
                    final int perfil = k;
                    Button pb = boton(Opciones.PERFIL_NOMBRES[k], false);
                    pb.setOnClickListener(v -> {
                        Opciones.aplicarPerfil(this, perfil);
                        construirOpciones();
                        Toast.makeText(this, "Perfil " + Opciones.PERFIL_NOMBRES[perfil] + ": " + Opciones.PERFIL_DESC[perfil], Toast.LENGTH_LONG).show();
                    });
                    LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(0, dp(50), 1f);
                    lpb.rightMargin = dp(6);
                    filaP.addView(pb, lpb);
                }
                LinearLayout.LayoutParams lpf = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lpf.topMargin = dp(6);
                per.addView(filaP, lpf);
                for (int k = 0; k < Opciones.PERFIL_NOMBRES.length; k++) nota(per, Opciones.PERFIL_NOMBRES[k] + ": " + Opciones.PERFIL_DESC[k]);
                nota(per, "Un perfil cambia de golpe todo lo de abajo; luego puedes ajustar cada cosa.");
                LinearLayout pant = seccion("Resolución");
                selector(pant, "Resolución de renderizado", Opciones.RES_NOMBRES, Opciones.RES);
                nota(pant, "Menos resolución = más FPS y menos calor. La imagen se escala a toda la pantalla.");
                nota(pant, "El juego se ve siempre en su proporción original (16:9); en pantallas de otra forma pone él mismo franjas negras, como en PC.");
                LinearLayout fps = seccion("Fotogramas");
                selector(fps, "Límite de FPS", Opciones.FPS_NOMBRES, Opciones.FPS);
                nota(fps, "La lógica del juego va a 60 por segundo: más de 60 FPS solo gasta batería.");
                LinearLayout filt = seccion("Filtros de imagen");
                selector(filt, "Filtro", Opciones.FILTRO_NOMBRES, Opciones.FILTRO);
                deslizador(filt, "Intensidad", Opciones.FILTRO_FUERZA);
                LinearLayout graf = seccion("Calidad");
                selector(graf, "Calidad de texturas", Opciones.TEXTURAS_NOMBRES, Opciones.TEXTURAS);
                selector(graf, "Calidad de formas vectoriales", Opciones.VECTORES_NOMBRES, Opciones.VECTORES);
                selector(graf, "Antialiasing del juego", Opciones.AA_NOMBRES, Opciones.AA);
                nota(graf, "Calidad alta usa bastante más memoria: con menos de 12 GB de RAM el sistema puede cerrar el juego.");
                LinearLayout ef = seccion("Efectos y tamaño de la interfaz");
                selector(ef, "Ruido y grano de película", Opciones.EFECTO_NOMBRES, Opciones.RUIDO);
                selector(ef, "Parpadeo del viñeteado", Opciones.VINETA_NOMBRES, Opciones.VINETA);
                selector(ef, "Tamaño de los textos emergentes", Opciones.ESCALA_NOMBRES, Opciones.ESCALA_TEXTOS);
                selector(ef, "Tamaño de la barra de estado", Opciones.ESCALA_NOMBRES, Opciones.ESCALA_BARRA);
                nota(ef, "Quitar ruido y viñeteado ayuda en GPUs Mali (Dimensity). En móviles, 125–150 % hace más legibles los textos.");
                break;
            }
            case 2: {
                LinearLayout ctrl = seccion("Precisión");
                selector(ctrl, "Zona muerta del toque", Opciones.ZONA_NOMBRES, Opciones.ZONA_MUERTA);
                selector(ctrl, "Asistente de confirmación", Opciones.ASISTENTE_NOMBRES, Opciones.ASISTENTE);
                nota(ctrl, "El segundo toque para confirmar un movimiento cae en la casilla del primero si está muy cerca. Si los toques acaban en un sitio que no es el que tocas, bájalo o desactívalo.");
                LinearLayout ges = seccion("Gestos");
                casilla(ges, "Pellizcar con dos dedos = zoom", Opciones.GESTO_ZOOM);
                casilla(ges, "Arrastrar con dos dedos = mover la cámara", Opciones.GESTO_CAMARA);
                casilla(ges, "Mantener pulsado = clic derecho", Opciones.PULSACION_LARGA);
                nota(ges, "Tocar con dos dedos sin moverlos sigue siendo clic derecho.");
                LinearLayout bot = seccion("Botones en pantalla");
                selector(bot, "Botón del menú rápido", Opciones.BOTON_MENU_NOMBRES, Opciones.BOTON_MENU);
                nota(bot, "Un botón pequeño en una esquina abre el menú rápido. En automático solo aparece si no hay mando; se puede arrastrar a otro sitio.");
                casilla(bot, "Mostrar botones: clic derecho, vista táctica y terminar turno", Opciones.BOTONES);
                nota(bot, "«Terminar turno» usa la tecla F8, que se asigna sola en los controles del juego.");
                break;
            }
            case 3: {
                LinearLayout mando = seccion("Mando");
                nota(mando, "El juego se puede jugar con mando (Bluetooth o USB): el stick izquierdo mueve el cursor y el derecho la cámara.");
                selector(mando, "Sensibilidad del cursor (stick izquierdo)", Opciones.SENS_NOMBRES, Opciones.SENS_STICK);
                selector(mando, "Sensibilidad de la cámara (stick derecho)", Opciones.SENS_NOMBRES, Opciones.SENS_CAMARA);
                selector(mando, "Zona muerta de los sticks", Opciones.ZONA_STICK_NOMBRES, Opciones.ZONA_STICK);
                break;
            }
            case 4: {
                LinearLayout vib = seccion("Vibración");
                selector(vib, "Vibración del juego (golpes, explosiones…)", Opciones.VIB_NOMBRES, Opciones.VIB_JUEGO);
                nota(vib, "Mewgenics no trae vibración propia: el dispositivo vibra con los golpes y explosiones que se oyen en el juego.");
                selector(vib, "Al tocar la pantalla", Opciones.VIB_NOMBRES, Opciones.VIB_NIVEL);
                casilla(vib, "Vibrar al desbloquear un logro", Opciones.VIB_LOGROS);
                break;
            }
            default: {
                LinearLayout ah = seccion("Batería");
                selector(ah, "Ahorro de batería", Opciones.AHORRO_NOMBRES, Opciones.AHORRO);
                nota(ah, "Baja los FPS mientras no tocas la pantalla (pensando un turno, leyendo) y vuelve al instante al tocar.");
                LinearLayout mem = seccion("Memoria");
                selector(mem, "Uso de memoria", Opciones.MEMORIA_NOMBRES, Opciones.MEMORIA);
                LinearLayout rend = seccion("Procesador");
                casilla(rend, "Usar solo los núcleos de alto rendimiento", Opciones.NUCLEOS);
                casilla(rend, "Modo de rendimiento sostenido (menos picos, menos calor)", Opciones.SOSTENIDO);
                nota(rend, "Dispositivo: " + Opciones.nombreSoc() + (Opciones.esMediaTek() ? " · perfil MediaTek / Dimensity" : ""));
                Button rec = boton("Restaurar valores recomendados", false);
                rec.setOnClickListener(v -> new AlertDialog.Builder(this)
                        .setTitle("Valores recomendados")
                        .setMessage("¿Restaurar todas las opciones a los valores recomendados para este dispositivo?")
                        .setPositiveButton("Restaurar", (d, w) -> { Opciones.aplicarRecomendados(this); construirOpciones(); })
                        .setNegativeButton("Cancelar", null)
                        .show());
                opciones.addView(rec, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                break;
            }
        }
        String[][] claves = {
                { Opciones.SALTAR_INTRO, Opciones.IDIOMA, Opciones.BOTON_ATRAS, Opciones.CONTADOR_FPS, Opciones.TRUCOS },
                { Opciones.RES, Opciones.FPS, Opciones.FILTRO, Opciones.FILTRO_FUERZA, Opciones.TEXTURAS, Opciones.VECTORES, Opciones.AA,
                  Opciones.RUIDO, Opciones.VINETA, Opciones.ESCALA_TEXTOS, Opciones.ESCALA_BARRA },
                { Opciones.ZONA_MUERTA, Opciones.ASISTENTE, Opciones.GESTO_ZOOM, Opciones.GESTO_CAMARA,
                  Opciones.PULSACION_LARGA, Opciones.BOTON_MENU, Opciones.BOTONES },
                { Opciones.SENS_STICK, Opciones.SENS_CAMARA, Opciones.ZONA_STICK },
                { Opciones.VIB_JUEGO, Opciones.VIB_NIVEL, Opciones.VIB_LOGROS },
                { Opciones.AHORRO, Opciones.MEMORIA, Opciones.NUCLEOS, Opciones.SOSTENIDO } };
        Button resetSec = boton("↺  Restablecer esta sección", false);
        resetSec.setOnClickListener(v -> {
            Opciones.restablecer(this, claves[Math.min(pestana, claves.length - 1)]);
            construirOpciones();
            Toast.makeText(this, "Sección restablecida", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lpr = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpr.topMargin = dp(6);
        opciones.addView(resetSec, lpr);
        TextView aviso = text("Filtro, FPS, contador y vibración cambian al volver al juego. Lo demás necesita reiniciarlo "
                + "(ciérralo desde su menú «Guardar y salir»).", 11, TENUE, false);
        aviso.setPadding(dp(4), dp(8), dp(4), 0);
        opciones.addView(aviso);
        // la pestaña entra con un pequeño fundido
        opciones.setAlpha(0f);
        opciones.animate().alpha(1f).setDuration(180).start();
    }

    /** Un cierre inesperado de la parte Java (lanzador o juego) se guarda en files/user/fallo.txt y se
     * muestra la próxima vez que se abre el lanzador. */
    static void registrarFallos(Activity a) {
        Thread.UncaughtExceptionHandler previo = Thread.getDefaultUncaughtExceptionHandler();
        if (previo != null && previo.getClass().getName().startsWith(Launcher.class.getName())) return;
        File f = new File(userDir(a), "fallo.txt");
        String ver;
        try { ver = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception e) { ver = "?"; }
        String version = ver;
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try (java.io.PrintWriter w = new java.io.PrintWriter(new java.io.FileWriter(f))) {
                    w.println("Mewgatitos " + version + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL);
                    w.println("Hilo: " + t.getName());
                    e.printStackTrace(w);
                } catch (Exception ignored) { }
                if (previo != null) previo.uncaughtException(t, e);
            }
        });
    }

    private long falloVisto;                                     // fallo.txt already shown (its mtime)
    private void mostrarFalloAnterior() {
        File f = new File(userDir(this), "fallo.txt");
        if (!f.isFile() || f.lastModified() == falloVisto) return;
        falloVisto = f.lastModified();
        String txt;
        try { txt = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8); }
        catch (Exception e) { return; }
        if (txt.length() > 3000) txt = txt.substring(0, 3000) + "…";
        TextView t = text(txt, 11, TEXTO, false);
        t.setTextIsSelectable(true);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this)
                .setTitle("La última vez la app se cerró por un error")
                .setView(sv)
                .setPositiveButton("Copiar", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("fallo", t.getText()));
                    f.delete();
                })
                .setNegativeButton("Cerrar", (d, w) -> f.delete())
                .show();
    }

    /** Cierra la app entera: el juego va en su propio proceso («:game») y el lanzador en el principal. */
    static void salir(Activity a) {
        a.finishAffinity();
        int pid = PartidasPc.pidJuego(a);
        if (pid != 0 && pid != android.os.Process.myPid()) android.os.Process.killProcess(pid);
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    /** Pantalla completa: sin barra de estado ni de navegación (reaparecen un momento deslizando). */
    static void inmersivo(Activity a) {
        android.view.Window w = a.getWindow();
        if (Build.VERSION.SDK_INT >= 28)
            w.getAttributes().layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) inmersivo(this);
    }

    /** Sección Créditos: quién hizo el juego, la recompilación original y este port. */
    private void construirCreditos() {
        LinearLayout juego = seccion("Juego");
        nota(juego, "Mewgenics");
        creditoLinea(juego, "Desarrollado por Edmund McMillen y Tyler Glaiel");
        creditoLinea(juego, "© Glaiel Games");
        LinearLayout rec = seccion("Recompilación original");
        creditoLinea(rec, "zwaetschge");
        nota(rec, "github.com/zwaetschge/mewgenics-android · licencia MIT");
        LinearLayout port = seccion("Port de la versión de Android");
        creditoLinea(port, "@Cerebrosolido");
        nota(port, "Mewgatitos · github.com/KB-retro/Mewgatitos");
        LinearLayout lib = seccion("Herramientas y bibliotecas");
        nota(lib, "pcrecomp (sp00nz) · SDL 3 · glslang y SPIRV-Cross (Khronos) · miniz · stb_dxt · bcdec · registro de OpenGL de Khronos");
        LinearLayout aviso = seccion("Aviso");
        nota(aviso, "Proyecto de aficionados, no afiliado ni respaldado por Glaiel Games. Necesitas tu propia copia del juego de Steam.");
        opciones.setAlpha(0f);
        opciones.animate().alpha(1f).setDuration(180).start();
    }
    private void creditoLinea(LinearLayout card, String txt) {
        TextView t = text(txt, 16, TEXTO, true);
        t.setPadding(0, dp(4), 0, dp(2));
        card.addView(t);
    }

    private Button icono(String emoji, String etiqueta) {
        Button b = new Button(this);
        b.setText(emoji + "\n" + etiqueta);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(TEXTO);
        b.setLineSpacing(dp(2), 1f);
        b.setBackground(fondo(Color.argb(190, 40, 30, 34), 16));
        b.setPadding(dp(2), dp(4), dp(2), dp(4));
        UiMando.foco(b, 16);
        return b;
    }

    // -------------------------------------------------------------------- copias de partidas
    private static final int EXPORTAR = 2, RESTAURAR = 3, REGISTRO = 4, IMPORTAR_PC = 5, EXPORTAR_PC = 6;
    private int huecoPc;

    // -------------------------------------------------------------------- partidas del PC
    private void mostrarPartidasPc() {
        File u = userDir(this);
        StringBuilder estado = new StringBuilder();
        for (int i = 0; i < PartidasPc.HUECOS; i++) estado.append("\n• ").append(PartidasPc.resumen(u, i));
        new AlertDialog.Builder(this)
                .setTitle("🖥 Partidas del PC (Steam)")
                .setMessage("En el PC están en:\n%APPDATA%\\Glaiel Games\\Mewgenics\\<número de Steam>\\saves\\\n"
                        + "Copia steamcampaign01.sav (02, 03 para las otras partidas) al móvil y elígelo aquí. "
                        + "La partida que haya en ese hueco se guarda antes en una copia.\n" + estado)
                .setPositiveButton("Importar del PC", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, IMPORTAR_PC);
                })
                .setNeutralButton("Exportar al PC", (d, w) -> elegirHuecoPc("¿Qué partida exportar?", h -> {
                    huecoPc = h;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/octet-stream");
                    i.putExtra(Intent.EXTRA_TITLE, PartidasPc.archivo(u, h).getName());
                    startActivityForResult(i, EXPORTAR_PC);
                }))
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void elegirHuecoPc(String titulo, java.util.function.IntConsumer al) { elegirHuecoPc(titulo, 0, al); }
    private void elegirHuecoPc(String titulo, int inicial, java.util.function.IntConsumer al) {
        File u = userDir(this);
        String[] op = new String[PartidasPc.HUECOS];
        for (int i = 0; i < op.length; i++) op[i] = PartidasPc.resumen(u, i);
        int[] sel = { inicial };
        new AlertDialog.Builder(this)
                .setTitle(titulo)
                .setSingleChoiceItems(op, inicial, (d, w) -> sel[0] = w)
                .setPositiveButton("Aceptar", (d, w) -> al.accept(sel[0]))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Importar con el juego abierto: el juego volvería a escribir su partida encima. Se cierra antes. */
    private void importarPc(Uri u, int hueco) {
        int pid = PartidasPc.pidJuego(this);
        if (pid != 0) {
            new AlertDialog.Builder(this).setTitle("El juego está abierto")
                    .setMessage("Para importar hay que cerrarlo; lo que no hayas guardado en la partida se pierde. ¿Cerrarlo e importar?")
                    .setPositiveButton("Cerrar e importar", (d, w) -> {
                        android.os.Process.killProcess(pid);
                        ui.postDelayed(() -> importarPc(u, hueco), 600);
                    })
                    .setNegativeButton("Cancelar", null).show();
            return;
        }
        status.setText("Importando la partida del PC…");
        new Thread(() -> {
            String m;
            try { m = PartidasPc.importar(this, userDir(this), u, hueco); }
            catch (Exception e) { m = "✖ No se pudo importar: " + e.getMessage(); }
            String mm = m;
            ui.post(() -> {
                status.setText(mm.split("\n")[0]);
                new AlertDialog.Builder(this).setTitle("Partidas del PC").setMessage(mm).setPositiveButton("Vale", null).show();
            });
        }, "partida-pc").start();
    }

    private void mostrarPartidas() {
        new AlertDialog.Builder(this)
                .setTitle("💾 Copias de seguridad")
                .setMessage("Guarda todas tus partidas, ajustes del juego y logros en un archivo ZIP (por ejemplo en Descargas o en tu nube), "
                        + "o restaura una copia anterior.\n\nAl restaurar, lo que tengas ahora se aparta como «user.anterior-…» por si acaso.")
                .setPositiveButton("Guardar copia", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/zip");
                    i.putExtra(Intent.EXTRA_TITLE, Copias.nombreSugerido());
                    startActivityForResult(i, EXPORTAR);
                })
                .setNeutralButton("Restaurar copia", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/zip", "application/x-zip-compressed", "application/octet-stream" });
                    startActivityForResult(i, RESTAURAR);
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    /** El registro del runtime (files/user/runtime.log) y el debug.log del juego, en un archivo de texto. */
    private void guardarRegistro(Uri uri) {
        new Thread(() -> {
            String msg;
            try (java.io.OutputStream o = getContentResolver().openOutputStream(uri)) {
                String ver;
                try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { ver = "?"; }
                StringBuilder h = new StringBuilder();
                h.append("Mewgatitos ").append(ver).append(" · Android ").append(Build.VERSION.RELEASE)
                 .append(" · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                 .append(" · SoC ").append(Opciones.nombreSoc()).append('\n');
                o.write(h.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                File u = userDir(this);
                volcar(o, new File(u, "runtime.log"), 1500000);
                java.util.ArrayList<File> logs = new java.util.ArrayList<>();
                buscar(new File(u, "pref"), "debug.log", logs, 0);
                for (File f : logs) volcar(o, f, 300000);
                volcar(o, new File(u, "fallo.txt"), 20000);
                volcar(o, new File(u, "mando.log"), 40000);
                File[] diag = u.listFiles((d, n) -> n.startsWith("diag_") && n.endsWith(".ppm"));
                if (diag != null) for (File f : diag) capturaBase64(o, f);
                msg = "✔ Registro guardado.";
            } catch (Exception e) {
                msg = "✖ No se pudo guardar el registro: " + e.getMessage();
            }
            String m = msg;
            ui.post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        }, "registro").start();
    }

    /** A diagnostic screenshot of the runtime (binary PPM) as a base64 PNG between markers. */
    private static void capturaBase64(java.io.OutputStream o, File f) {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(f)))) {
            String[] cab = new String[4];
            int k = 0;
            StringBuilder t = new StringBuilder();
            while (k < 4) {
                int c = in.read();
                if (c < 0) return;
                if (Character.isWhitespace(c)) { if (t.length() > 0) { cab[k++] = t.toString(); t.setLength(0); } }
                else t.append((char) c);
            }
            int w = Integer.parseInt(cab[1]), h = Integer.parseInt(cab[2]);
            byte[] rgb = new byte[w * h * 3];
            in.readFully(rgb);
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++)
                px[i] = 0xFF000000 | ((rgb[i * 3] & 0xFF) << 16) | ((rgb[i * 3 + 1] & 0xFF) << 8) | (rgb[i * 3 + 2] & 0xFF);
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
            java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
            o.write(("\n===== " + f.getName() + " (png base64) =====\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            o.write(android.util.Base64.encode(png.toByteArray(), android.util.Base64.DEFAULT));
            o.write("===== fin =====\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private static void buscar(File d, String nombre, java.util.List<File> out, int prof) {
        File[] l = d.listFiles();
        if (l == null || prof > 6) return;
        for (File f : l) {
            if (f.isDirectory()) buscar(f, nombre, out, prof + 1);
            else if (f.getName().equals(nombre)) out.add(f);
        }
    }

    /** Copia el final (como mucho max bytes) de f con una cabecera. */
    private static void volcar(java.io.OutputStream o, File f, long max) throws java.io.IOException {
        if (!f.isFile()) return;
        o.write(("\n===== " + f.getName() + " (" + f.length() + " bytes) =====\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
            long n = r.length();
            if (n > max) {
                // el principio (contexto GL, límites, extensiones) y el final
                byte[] cab = new byte[(int) Math.min(60000, max / 4)];
                r.readFully(cab);
                o.write(cab);
                o.write("\n[…]\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                r.seek(n - (max - cab.length));
            }
            byte[] b = new byte[65536];
            int k;
            while ((k = r.read(b)) > 0) o.write(b, 0, k);
        }
    }

    private void copiaEnSegundoPlano(boolean exportar, Uri uri) {
        status.setText(exportar ? "Guardando copia de las partidas…" : "Restaurando copia…");
        new Thread(() -> {
            String msg;
            try {
                int n = exportar ? Copias.exportar(this, userDir(this), uri) : Copias.importar(this, userDir(this), uri);
                msg = (exportar ? "✔ Copia guardada (" : "✔ Copia restaurada (") + n + " archivos).";
            } catch (Exception e) {
                msg = "✖ " + (exportar ? "No se pudo guardar la copia: " : "No se pudo restaurar: ") + e.getMessage();
            }
            String m = msg;
            ui.post(() -> { status.setText(m); Toast.makeText(this, m, Toast.LENGTH_LONG).show(); });
        }, "copia").start();
    }

    private void mostrarLogros() {
        Logros.dialogo(this, Color.rgb(24, 18, 22), TEXTO, TENUE, ACENTO);
    }

    // ------------------------------------------------------------------ mando: navegación explícita
    // Up/down: previous/next in the same column, in order. Right from the sections: into the options.
    // Left or B from the options: back to the section. On a «◀ ▶» selector left/right change the value.
    // L1/R1: previous/next section. Moving over the sections opens them. The stick repeats evenly.

    private boolean enPanel() { return panelVisible != null && panelVisible.getAsBoolean(); }

    private static void enfocables(View v, java.util.List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v.isFocusable() && v.isEnabled()) { out.add(v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) enfocables(g.getChildAt(i), out);
        }
    }
    private static boolean dentro(View v, View padre) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == padre) return true;
        return false;
    }
    private void enfocar(View v) {
        if (v == null) return;
        v.requestFocusFromTouch();
        v.requestFocus();
        if (scOpciones != null && dentro(v, opciones)) mostrarEntero(v);
    }
    /** a new section starts at its top */
    private void arriba() { if (scOpciones != null) { scOpciones.scrollTo(0, 0); scOpciones.post(() -> scOpciones.scrollTo(0, 0)); } }
    /** Controller focus in the options column: scroll so the item and the text above it (its title,
     *  the card heading) are on screen, not just the focused view's own rectangle. */
    private void mostrarEntero(View v) {
        scOpciones.post(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            v.getDrawingRect(r);
            opciones.offsetDescendantRectToMyCoords(v, r);
            java.util.List<View> c = new java.util.ArrayList<>();
            enfocables(opciones, c);
            boolean primero = !c.isEmpty() && filaDe(c.get(0)).contains(v);
            int top = primero ? 0 : r.top - dp(96), bottom = r.bottom + dp(48);
            int y = scOpciones.getScrollY(), h = scOpciones.getHeight();
            if (top < y) scOpciones.smoothScrollTo(0, Math.max(0, top));
            else if (bottom > y + h) scOpciones.smoothScrollTo(0, Math.max(0, bottom - h));
        });
    }
    private void irSeccion(int k, boolean foco) {
        k = Math.max(0, Math.min(PESTANAS.length - 1, k));
        if (k != pestana) { pestana = k; construirOpciones(); arriba(); }
        if (foco) enfocar(pestanas.getChildAt(pestana));
    }

    /** One step in direction d (View.FOCUS_*). */
    private void navegar(int d) {
        View f = getCurrentFocus();
        if (!enPanel()) {                                       // main screen: one row of buttons
            int i = Math.max(0, filaInicio.indexOf(f));
            if (f == null || !filaInicio.contains(f)) { enfocar(filaInicio.isEmpty() ? null : filaInicio.get(0)); return; }
            if (d == View.FOCUS_LEFT) i--; else if (d == View.FOCUS_RIGHT) i++; else return;
            if (i >= 0 && i < filaInicio.size()) enfocar(filaInicio.get(i));
            return;
        }
        java.util.List<View> tabs = new java.util.ArrayList<>();
        for (int i = 0; i < pestanas.getChildCount(); i++) tabs.add(pestanas.getChildAt(i));
        if (btnCerrar != null) tabs.add(btnCerrar);
        if (f == null || (!tabs.contains(f) && !dentro(f, opciones))) { enfocar(pestanas.getChildAt(pestana)); return; }
        if (tabs.contains(f)) {
            int i = tabs.indexOf(f);
            if (d == View.FOCUS_UP || d == View.FOCUS_DOWN) {
                i += d == View.FOCUS_DOWN ? 1 : -1;
                if (i < 0 || i >= tabs.size()) return;
                if (i < PESTANAS.length) irSeccion(i, true); else enfocar(tabs.get(i));
            } else if (d == View.FOCUS_RIGHT) {
                java.util.List<View> c = new java.util.ArrayList<>();
                enfocables(opciones, c);
                if (!c.isEmpty()) enfocar(c.get(0));
            }
            return;
        }
        // in the options column: a selector being edited takes left/right, up/down are ignored meanwhile
        if (UiMando.editando == f) {
            if (d == View.FOCUS_LEFT || d == View.FOCUS_RIGHT) UiMando.pasar(f, d == View.FOCUS_RIGHT ? 1 : -1);
            return;
        }
        java.util.List<View> fila = filaDe(f);
        int col = fila.indexOf(f);
        if (d == View.FOCUS_LEFT || d == View.FOCUS_RIGHT) {
            int j = col + (d == View.FOCUS_RIGHT ? 1 : -1);
            if (j >= 0 && j < fila.size()) enfocar(fila.get(j));               // e.g. the four quality profiles
            else if (d == View.FOCUS_LEFT) enfocar(pestanas.getChildAt(pestana));
            return;
        }
        // up/down: the next item outside this row, keeping the column where the next row has several
        java.util.List<View> c = new java.util.ArrayList<>();
        enfocables(opciones, c);
        int i = c.indexOf(f);
        if (d == View.FOCUS_DOWN) { i = c.indexOf(fila.get(fila.size() - 1)) + 1; }
        else { i = c.indexOf(fila.get(0)) - 1; }
        if (i < 0 || i >= c.size()) return;
        java.util.List<View> sig = filaDe(c.get(i));
        enfocar(sig.get(Math.min(Math.max(col, 0), sig.size() - 1)));
    }

    /** The focusable siblings that sit side by side with v (a horizontal row), or just v. */
    private static java.util.List<View> filaDe(View v) {
        java.util.List<View> r = new java.util.ArrayList<>();
        if (v.getParent() instanceof LinearLayout && ((LinearLayout) v.getParent()).getOrientation() == LinearLayout.HORIZONTAL) {
            LinearLayout p = (LinearLayout) v.getParent();
            for (int i = 0; i < p.getChildCount(); i++) {
                View x = p.getChildAt(i);
                if (x.getVisibility() == View.VISIBLE && x.isFocusable() && x.isEnabled()) r.add(x);
            }
        }
        if (!r.contains(v)) { r.clear(); r.add(v); }
        return r;
    }

    private static int direccion(int k) {
        switch (k) {
            case android.view.KeyEvent.KEYCODE_DPAD_UP: return View.FOCUS_UP;
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN: return View.FOCUS_DOWN;
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT: return View.FOCUS_LEFT;
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: return View.FOCUS_RIGHT;
            default: return 0;
        }
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
        int d = direccion(k);
        if (d != 0) { if (down) navegar(d); return true; }
        if (k == android.view.KeyEvent.KEYCODE_BUTTON_L1 || k == android.view.KeyEvent.KEYCODE_BUTTON_R1) {
            if (down && e.getRepeatCount() == 0 && enPanel()) irSeccion(pestana + (k == android.view.KeyEvent.KEYCODE_BUTTON_R1 ? 1 : -1), true);
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_BUTTON_A && UiMando.esSelector(getCurrentFocus())) {
            if (down && e.getRepeatCount() == 0) UiMando.alternarEdicion(getCurrentFocus());
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_BUTTON_B && UiMando.editando != null) {
            if (down) UiMando.terminarEdicion();
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_BUTTON_A)
            e = new android.view.KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    e.getRepeatCount(), e.getMetaState(), e.getDeviceId(), e.getScanCode(), e.getFlags(), android.view.InputDevice.SOURCE_DPAD);
        else if (k == android.view.KeyEvent.KEYCODE_BUTTON_B) {
            if (!down || e.getRepeatCount() != 0) return true;
            View f = getCurrentFocus();
            if (enPanel() && f != null && dentro(f, opciones)) enfocar(pestanas.getChildAt(pestana));   // back to the sections
            else onBackPressed();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Stick / hat: first step at once, then a steady repeat while held. */
    private int ejeDir;
    private long ejeProximo;
    private final Runnable ejeRepetir = new Runnable() {
        @Override public void run() {
            if (ejeDir == 0) return;
            navegar(ejeDir);
            ui.postDelayed(this, 140);
        }
    };
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent ev) {
        if ((ev.getSource() & android.view.InputDevice.SOURCE_JOYSTICK) != android.view.InputDevice.SOURCE_JOYSTICK)
            return super.dispatchGenericMotionEvent(ev);
        float x = ev.getAxisValue(android.view.MotionEvent.AXIS_HAT_X), y = ev.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y);
        if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = ev.getAxisValue(android.view.MotionEvent.AXIS_X); y = ev.getAxisValue(android.view.MotionEvent.AXIS_Y); }
        int d = 0;
        float ax = Math.abs(x), ay = Math.abs(y);
        if (Math.max(ax, ay) > 0.55f) d = ax > ay ? (x > 0 ? View.FOCUS_RIGHT : View.FOCUS_LEFT) : (y > 0 ? View.FOCUS_DOWN : View.FOCUS_UP);
        else if (Math.max(ax, ay) > 0.35f && ejeDir != 0) d = ejeDir;          // hysteresis: no flicker at the edge
        if (d != ejeDir) {
            ui.removeCallbacks(ejeRepetir);
            ejeDir = d;
            if (d != 0) { navegar(d); ui.postDelayed(ejeRepetir, 380); }
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (panelVisible != null && panelVisible.getAsBoolean()) { cerrarPanel.run(); return; }
        super.onBackPressed();
    }

    // -------------------------------------------------------------------- estado / importar
    @Override protected void onPause() {
        super.onPause();
        if (animFondo != null) animFondo.pause();
        if (animJugar != null) animJugar.pause();
        if (brasas != null) brasas.setActivo(false);
    }

    @Override protected void onResume() {
        super.onResume();
        if (animFondo != null) { if (animFondo.isStarted()) animFondo.resume(); else animFondo.start(); }
        if (animJugar != null) { if (animJugar.isStarted()) animJugar.resume(); else animJugar.start(); }
        if (brasas != null) brasas.setActivo(true);
        inmersivo(this);
        if (play != null && importer == null) refresh();   // p. ej. después de que una tienda bajara los datos
        mostrarFalloAnterior();                              // el juego (otro proceso) pudo cerrarse por un fallo
    }

    private void refresh() {
        boolean ok = GameImporter.installed(gameDir(this));
        play.setEnabled(ok);
        play.setAlpha(ok ? 1f : 0.45f);
        if (ok) {
            File g = new File(gameDir(this), "resources.gpak");
            status.setText(String.format(Locale.ROOT, "✔ Datos del juego encontrados (resources.gpak, %.2f GB, %s).", g.length() / 1e9,
                    gameDir(this).equals(importDir(this)) ? "importados" : "carpeta OBB"));
        } else {
            status.setText("Todavía no hay datos del juego. Impórtalos primero.");
        }
    }

    private void startGame() {
        startActivity(new Intent(this, MewActivity.class));
    }

    private void pickFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(i, PICK_FOLDER);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REGISTRO) {
            if (res == RESULT_OK && data != null && data.getData() != null) guardarRegistro(data.getData());
            return;
        }
        if (req == IMPORTAR_PC && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            String n = PartidasPc.nombre(this, u);
            elegirHuecoPc("¿En qué partida meter «" + n + "»?", PartidasPc.huecoDe(n), h -> importarPc(u, h));
            return;
        }
        if (req == EXPORTAR_PC && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            int h = huecoPc;
            new Thread(() -> {
                String m;
                try { m = PartidasPc.exportar(this, userDir(this), h, u); }
                catch (Exception e) { m = "✖ No se pudo exportar: " + e.getMessage(); }
                String mm = m;
                ui.post(() -> new AlertDialog.Builder(this).setTitle("Partidas del PC").setMessage(mm).setPositiveButton("Vale", null).show());
            }, "partida-pc").start();
            return;
        }
        if ((req == EXPORTAR || req == RESTAURAR) && res == RESULT_OK && data != null && data.getData() != null) {
            if (req == RESTAURAR) {
                Uri u = data.getData();
                new AlertDialog.Builder(this).setTitle("Restaurar copia")
                        .setMessage("¿Sustituir las partidas actuales por las de esta copia? Las actuales se apartan, no se borran.")
                        .setPositiveButton("Restaurar", (d, w) -> copiaEnSegundoPlano(false, u))
                        .setNegativeButton("Cancelar", null).show();
            } else copiaEnSegundoPlano(true, data.getData());
            return;
        }
        if (req != PICK_FOLDER || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        play.setEnabled(false);
        importBtn.setEnabled(false);
        bar.setVisibility(View.VISIBLE);
        importer = new GameImporter(getContentResolver(), importDir(this), (file, done, total, bps) -> ui.post(() -> {
            bar.setProgress(total > 0 ? (int) (done * 1000 / total) : 0);
            status.setText(String.format(Locale.ROOT, "Copiando %s… %.2f / %.2f GB%s", file, done / 1e9, total / 1e9,
                    bps > 0 ? String.format(Locale.ROOT, " (%.0f MB/s)", bps / 1e6) : ""));
        }));
        new Thread(() -> {
            GameImporter.Result r = importer.importTree(tree);
            ui.post(() -> {
                importer = null;
                bar.setVisibility(View.GONE);
                importBtn.setEnabled(true);
                refresh();
                if (!r.ok || !GameImporter.installed(gameDir(this))) status.setText(r.message);
                else status.setText(r.message + " ¡Listo para jugar!");
            });
        }, "import").start();
    }
}
