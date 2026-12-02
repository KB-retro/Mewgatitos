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
        Opciones.asegurar(this);                               // primera vez: valores recomendados

        // ---------------------------------------------------- fondo: ilustración que respira (zoom y paneo lentos)
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(FONDO);
        ImageView arte = new ImageView(this);
        arte.setImageResource(R.drawable.launcher_fondo);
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
        play.setElevation(dp(8));
        fila.addView(play, new LinearLayout.LayoutParams(dp(230), dp(70)));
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
        for (Button x : new Button[] { opcionesBtn, partidas, logros, importBtn, ayuda }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(70));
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

        // ---------------------------------------------------- panel de opciones con pestañas (entra deslizando)
        LinearLayout panelCol = new LinearLayout(this);
        panelCol.setOrientation(LinearLayout.VERTICAL);
        panelCol.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Color.argb(235, 24, 18, 22), Color.argb(250, 18, 13, 17) }));
        panelCol.setClickable(true);
        LinearLayout cabFila = new LinearLayout(this);
        cabFila.setGravity(Gravity.CENTER_VERTICAL);
        cabFila.setPadding(dp(18), dp(14), dp(12), dp(6));
        TextView cab = text("Opciones", 24, ACENTO, true);
        cabFila.addView(cab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button cerrar = boton("✕", false);
        cerrar.setOnClickListener(v -> { if (cerrarPanel != null) cerrarPanel.run(); });
        cabFila.addView(cerrar, new LinearLayout.LayoutParams(dp(48), dp(44)));
        panelCol.addView(cabFila);
        pestanas = new LinearLayout(this);
        pestanas.setOrientation(LinearLayout.HORIZONTAL);
        pestanas.setPadding(dp(12), dp(2), dp(12), dp(8));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(pestanas);
        panelCol.addView(hs);
        opciones = new LinearLayout(this);
        opciones.setOrientation(LinearLayout.VERTICAL);
        opciones.setPadding(dp(16), dp(4), dp(16), dp(24));
        ScrollView sc = new ScrollView(this);
        sc.addView(opciones);
        panelCol.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        construirOpciones();

        int ancho = Math.min(dp(560), (int) (getResources().getDisplayMetrics().widthPixels * 0.66f));
        View fuera = new View(this);                            // tocar fuera del panel lo cierra
        fuera.setBackgroundColor(Color.argb(110, 0, 0, 0));
        fuera.setVisibility(View.GONE);
        root.addView(fuera, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panelCol.setVisibility(View.GONE);
        root.addView(panelCol, new FrameLayout.LayoutParams(ancho, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        cerrarPanel = () -> {
            fuera.animate().alpha(0f).setDuration(180).withEndAction(() -> fuera.setVisibility(View.GONE)).start();
            panelCol.animate().translationX(ancho).setDuration(220).withEndAction(() -> panelCol.setVisibility(View.GONE)).start();
        };
        fuera.setOnClickListener(v -> cerrarPanel.run());
        opcionesBtn.setOnClickListener(v -> {
            if (panelCol.getVisibility() == View.VISIBLE) { cerrarPanel.run(); return; }
            fuera.setAlpha(0f); fuera.setVisibility(View.VISIBLE); fuera.animate().alpha(1f).setDuration(200).start();
            panelCol.setTranslationX(ancho); panelCol.setVisibility(View.VISIBLE);
            panelCol.animate().translationX(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        });
        panelVisible = () -> panelCol.getVisibility() == View.VISIBLE;

        // entrada: los botones suben y aparecen
        abajo.setAlpha(0f); abajo.setTranslationY(dp(30));
        abajo.animate().alpha(1f).translationY(0f).setDuration(700).setStartDelay(250).setInterpolator(new DecelerateInterpolator()).start();

        setContentView(root);
        refresh();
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

    /** Lista desplegable con texto claro sobre fondo oscuro. */
    private void selector(LinearLayout card, String etiqueta, String[] nombres, String key) {
        TextView l = text(etiqueta, 14, TEXTO, false);
        l.setPadding(0, dp(8), 0, 0);
        card.addView(l);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, nombres) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(TEXTO);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                return t;
            }
            @Override public View getDropDownView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, cv, parent);
                t.setTextColor(TEXTO);
                t.setBackgroundColor(TARJETA);
                t.setPadding(dp(14), dp(12), dp(14), dp(12));
                return t;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        Spinner sp = new Spinner(this, Spinner.MODE_DROPDOWN);
        sp.setAdapter(ad);
        sp.setPopupBackgroundDrawable(fondo(TARJETA, 10));
        sp.setBackground(fondo(Color.rgb(52, 42, 66), 10));
        sp.setPadding(dp(8), dp(6), dp(8), dp(6));
        sp.setSelection(Opciones.clamp(Opciones.VIB_NIVEL.equals(key) ? Opciones.vibracion(this) : Opciones.get(this, key), nombres.length));
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                Opciones.prefs(Launcher.this).edit().putInt(key, pos).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        card.addView(sp, lp);
    }

    private void casilla(LinearLayout card, String etiqueta, String key) {
        CheckBox cb = new CheckBox(this);
        cb.setText(etiqueta);
        cb.setTextColor(TEXTO);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cb.setButtonTintList(ColorStateList.valueOf(ACENTO));
        cb.setPadding(dp(4), dp(8), 0, dp(4));
        cb.setChecked(Opciones.flag(this, key));
        cb.setOnCheckedChangeListener((v, on) -> Opciones.prefs(this).edit().putBoolean(key, on).apply());
        card.addView(cb);
    }

    private void deslizador(LinearLayout card, String etiqueta, String key) {
        TextView l = text("", 14, TEXTO, false);
        l.setPadding(0, dp(10), 0, 0);
        card.addView(l);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(Opciones.get(this, key));
        sb.setProgressTintList(ColorStateList.valueOf(ACENTO));
        sb.setThumbTintList(ColorStateList.valueOf(ACENTO));
        l.setText(etiqueta + ": " + sb.getProgress() + " %");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                l.setText(etiqueta + ": " + p + " %");
                if (user) Opciones.prefs(Launcher.this).edit().putInt(key, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        card.addView(sb);
    }

    private static final String[] PESTANAS = { "🎮 Juego", "🖥 Pantalla", "🎨 Gráficos", "👆 Controles", "🕹 Mando", "⚡ Rendimiento" };
    private int pestana;

    private void construirOpciones() {
        pestanas.removeAllViews();
        for (int i = 0; i < PESTANAS.length; i++) {
            final int k = i;
            TextView t = text(PESTANAS[i], 14, i == pestana ? Color.rgb(30, 20, 10) : TEXTO, true);
            t.setPadding(dp(14), dp(8), dp(14), dp(8));
            t.setBackground(fondo(i == pestana ? ACENTO : Color.argb(120, 70, 56, 60), 18));
            t.setOnClickListener(v -> { pestana = k; construirOpciones(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            pestanas.addView(t, lp);
        }
        opciones.removeAllViews();
        switch (pestana) {
            case 0: {
                LinearLayout juego = seccion("Idioma");
                selector(juego, "Idioma del juego", Opciones.IDIOMA_NOMBRES, Opciones.IDIOMA);
                nota(juego, "«Automático» usa el idioma del teléfono. «Elegir dentro del juego» respeta el que pongas en sus ajustes.");
                LinearLayout menu = seccion("Durante la partida");
                selector(menu, "Botón Atrás", Opciones.ATRAS_NOMBRES, Opciones.BOTON_ATRAS);
                nota(menu, "El menú rápido cambia filtro, FPS, vibración y más al momento, y guarda copias de tus partidas.");
                casilla(menu, "Mostrar contador de FPS", Opciones.CONTADOR_FPS);
                LinearLayout logr = seccion("Logros y partidas");
                Button verLogros = boton("🏆  Ver logros desbloqueados", false);
                verLogros.setOnClickListener(v -> mostrarLogros());
                logr.addView(verLogros);
                Button part = boton("💾  Copias de seguridad de partidas", false);
                part.setOnClickListener(v -> mostrarPartidas());
                LinearLayout.LayoutParams lpp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lpp.topMargin = dp(8);
                logr.addView(part, lpp);
                break;
            }
            case 1: {
                LinearLayout pant = seccion("Imagen");
                selector(pant, "Resolución de renderizado", Opciones.RES_NOMBRES, Opciones.RES);
                nota(pant, "Menos resolución = más FPS y menos calor. La imagen se escala a toda la pantalla.");
                casilla(pant, "Llenar la pantalla sin franjas negras", Opciones.SIN_FRANJAS);
                nota(pant, "El juego original encaja la imagen en 16:9 con franjas. Activado, dibuja con la forma real de tu pantalla.");
                LinearLayout prop = seccion("Proporción");
                selector(prop, "Relación de aspecto", Opciones.ASPECTO_NOMBRES, Opciones.ASPECTO);
                selector(prop, "Si la proporción no es la de la pantalla", Opciones.AJUSTE_NOMBRES, Opciones.AJUSTE);
                nota(prop, "«Automática» se adapta a cualquier pantalla sin estirar ni recortar.");
                LinearLayout fps = seccion("Fotogramas");
                selector(fps, "Límite de FPS", Opciones.FPS_NOMBRES, Opciones.FPS);
                nota(fps, "La lógica del juego va a 60 por segundo: más de 60 FPS solo gasta batería.");
                break;
            }
            case 2: {
                LinearLayout filt = seccion("Filtros de imagen");
                selector(filt, "Filtro", Opciones.FILTRO_NOMBRES, Opciones.FILTRO);
                deslizador(filt, "Intensidad", Opciones.FILTRO_FUERZA);
                nota(filt, "También se cambian en el menú rápido durante la partida.");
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
            case 3: {
                LinearLayout ctrl = seccion("Precisión");
                selector(ctrl, "Zona muerta del toque", Opciones.ZONA_NOMBRES, Opciones.ZONA_MUERTA);
                selector(ctrl, "Asistente de confirmación", Opciones.ASISTENTE_NOMBRES, Opciones.ASISTENTE);
                nota(ctrl, "El segundo toque para confirmar un movimiento cae en la casilla del primero si está cerca.");
                LinearLayout ges = seccion("Gestos");
                casilla(ges, "Pellizcar con dos dedos = zoom", Opciones.GESTO_ZOOM);
                casilla(ges, "Arrastrar con dos dedos = mover la cámara", Opciones.GESTO_CAMARA);
                casilla(ges, "Mantener pulsado = clic derecho", Opciones.PULSACION_LARGA);
                nota(ges, "Tocar con dos dedos sin moverlos sigue siendo clic derecho.");
                LinearLayout bot = seccion("Botones en pantalla");
                casilla(bot, "Mostrar botones: clic derecho, vista táctica y terminar turno", Opciones.BOTONES);
                nota(bot, "«Terminar turno» usa la tecla F8, que se asigna sola en los controles del juego.");
                LinearLayout vib = seccion("Vibración");
                selector(vib, "Intensidad (al tocar y al desbloquear logros)", Opciones.VIB_NOMBRES, Opciones.VIB_NIVEL);
                casilla(vib, "Vibrar al desbloquear un logro", Opciones.VIB_LOGROS);
                break;
            }
            case 4: {
                LinearLayout mando = seccion("Mando");
                nota(mando, "El juego se puede jugar con mando (Bluetooth o USB): el stick izquierdo mueve el cursor y el derecho la cámara.");
                selector(mando, "Sensibilidad del cursor (stick izquierdo)", Opciones.SENS_NOMBRES, Opciones.SENS_STICK);
                selector(mando, "Sensibilidad de la cámara (stick derecho)", Opciones.SENS_NOMBRES, Opciones.SENS_CAMARA);
                selector(mando, "Zona muerta de los sticks", Opciones.ZONA_STICK_NOMBRES, Opciones.ZONA_STICK);
                break;
            }
            default: {
                LinearLayout ah = seccion("Batería");
                selector(ah, "Ahorro de batería", Opciones.AHORRO_NOMBRES, Opciones.AHORRO);
                nota(ah, "Baja los FPS mientras no tocas la pantalla (pensando un turno, leyendo) y vuelve al instante al tocar.");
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
        TextView aviso = text("Filtro, FPS, contador y vibración cambian al volver al juego. Lo demás necesita reiniciarlo "
                + "(ciérralo desde su menú «Guardar y salir»).", 11, TENUE, false);
        aviso.setPadding(dp(4), dp(8), dp(4), 0);
        opciones.addView(aviso);
        // la pestaña entra con un pequeño fundido
        opciones.setAlpha(0f);
        opciones.animate().alpha(1f).setDuration(180).start();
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
        return b;
    }

    // -------------------------------------------------------------------- copias de partidas
    private static final int EXPORTAR = 2, RESTAURAR = 3;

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
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(14), dp(20), dp(8));
        Logros.rellenar(this, l, TEXTO, TENUE, ACENTO);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(TARJETA);
        sv.addView(l);
        new AlertDialog.Builder(this)
                .setTitle("Logros")
                .setView(sv)
                .setPositiveButton("Cerrar", null)
                .show();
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
        if (play != null && importer == null) refresh();   // p. ej. después de que una tienda bajara los datos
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
