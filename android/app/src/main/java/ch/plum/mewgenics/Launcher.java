package ch.plum.mewgenics;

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
    private LinearLayout opciones;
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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(FONDO);

        // ---------------------------------------------------- columna izquierda: juego
        LinearLayout izq = new LinearLayout(this);
        izq.setOrientation(LinearLayout.VERTICAL);
        izq.setPadding(dp(28), dp(24), dp(16), dp(24));
        TextView title = text("MEWGENICS", 36, ACENTO, true);
        izq.addView(title);
        TextView sub = text("Port para Android · recompilación estática", 14, TENUE, false);
        sub.setPadding(0, 0, 0, dp(18));
        izq.addView(sub);

        status = text("", 15, TEXTO, false);
        status.setPadding(0, 0, 0, dp(10));
        izq.addView(status);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        bar.setProgressTintList(ColorStateList.valueOf(ACENTO));
        izq.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)));

        play = boton("▶  Jugar", true);
        play.setOnClickListener(v -> startGame());
        LinearLayout.LayoutParams lpPlay = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpPlay.topMargin = dp(14);
        izq.addView(play, lpPlay);
        importBtn = boton("Importar datos del juego (elegir carpeta)", false);
        importBtn.setOnClickListener(v -> pickFolder());
        LinearLayout.LayoutParams lpImp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpImp.topMargin = dp(10);
        izq.addView(importBtn, lpImp);

        TextView help = text("", 12, TENUE, false);
        help.setPadding(0, dp(18), 0, 0);
        help.setText("Necesitas Mewgenics.exe y resources.gpak (unos 5,1 GB) de tu propia copia de Steam. "
                + "Usa «Importar datos del juego» y elige la carpeta de Mewgenics, o copia los dos archivos por USB a\n"
                + importDir(this).getAbsolutePath() + "\no a la carpeta OBB\n"
                + (obbDir(this) != null ? obbDir(this).getAbsolutePath() : "Android/obb/ch.plum.mewgenics")
                + "\n\nPartidas guardadas: " + userDir(this).getAbsolutePath()
                + "\n\nControles: toque = clic · arrastrar = arrastrar · toque con dos dedos = clic derecho · "
                + "botón Atrás = menú de pausa. En combate, el primer toque en una casilla muestra el camino y el segundo lo confirma.");
        izq.addView(help);

        ScrollView svIzq = new ScrollView(this);
        svIzq.addView(izq);
        root.addView(svIzq, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f));

        // ---------------------------------------------------- columna derecha: opciones
        opciones = new LinearLayout(this);
        opciones.setOrientation(LinearLayout.VERTICAL);
        opciones.setPadding(dp(16), dp(20), dp(28), dp(28));
        construirOpciones();
        ScrollView svDer = new ScrollView(this);
        svDer.addView(opciones);
        root.addView(svDer, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f));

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
        sp.setSelection(Opciones.clamp(Opciones.get(this, key), nombres.length));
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

    private void construirOpciones() {
        opciones.removeAllViews();
        TextView cab = text("Opciones", 24, TEXTO, true);
        cab.setPadding(0, 0, 0, dp(10));
        opciones.addView(cab);

        LinearLayout pant = seccion("Pantalla");
        selector(pant, "Resolución de renderizado", Opciones.RES_NOMBRES, Opciones.RES);
        nota(pant, "Menos resolución = más FPS y menos calor. La imagen se escala a toda la pantalla.");
        selector(pant, "Relación de aspecto", Opciones.ASPECTO_NOMBRES, Opciones.ASPECTO);
        nota(pant, "4:3, 3:2 o 16:9 dejan bandas negras en pantallas más anchas.");
        selector(pant, "Límite de FPS", Opciones.FPS_NOMBRES, Opciones.FPS);
        nota(pant, "La lógica del juego va a 60 por segundo: más de 60 FPS solo gasta batería.");

        LinearLayout graf = seccion("Gráficos");
        selector(graf, "Calidad de texturas", Opciones.TEXTURAS_NOMBRES, Opciones.TEXTURAS);
        selector(graf, "Calidad de formas vectoriales", Opciones.VECTORES_NOMBRES, Opciones.VECTORES);
        selector(graf, "Antialiasing del juego", Opciones.AA_NOMBRES, Opciones.AA);
        nota(graf, "Calidad alta usa bastante más memoria: con menos de 12 GB de RAM el sistema puede cerrar el juego.");

        LinearLayout filt = seccion("Filtros de imagen");
        selector(filt, "Filtro", Opciones.FILTRO_NOMBRES, Opciones.FILTRO);
        deslizador(filt, "Intensidad", Opciones.FILTRO_FUERZA);
        nota(filt, "Los filtros cuestan muy poco rendimiento. «Nitidez» compensa una resolución reducida.");

        LinearLayout ctrl = seccion("Controles táctiles");
        selector(ctrl, "Zona muerta del toque", Opciones.ZONA_NOMBRES, Opciones.ZONA_MUERTA);
        nota(ctrl, "Si el dedo se mueve menos que esto, cuenta como toque justo donde lo pusiste (evita marcar la casilla de al lado).");
        selector(ctrl, "Asistente de confirmación", Opciones.ASISTENTE_NOMBRES, Opciones.ASISTENTE);
        nota(ctrl, "El segundo toque para confirmar un movimiento cae exactamente en la casilla del primero si está cerca.");
        casilla(ctrl, "Mantener pulsado = clic derecho", Opciones.PULSACION_LARGA);
        casilla(ctrl, "Vibrar al tocar", Opciones.VIBRACION);

        LinearLayout rend = seccion("Rendimiento");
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
        TextView aviso = text("Los cambios se aplican la próxima vez que pulses «Jugar». Si el juego ya está abierto, "
                + "ciérralo desde su menú («Guardar y salir al escritorio»).", 12, TENUE, false);
        aviso.setPadding(0, dp(10), 0, 0);
        aviso.setGravity(Gravity.START);
        opciones.addView(aviso);
    }

    // -------------------------------------------------------------------- estado / importar
    @Override protected void onResume() {
        super.onResume();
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
