package ch.plum.mewgenics;

import android.app.ActivityManager;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Partidas del PC (Steam) <-> Android.
 *
 * En Windows el juego guarda en %APPDATA%\Glaiel Games\Mewgenics\<SteamID64>\saves\steamcampaign01..03.sav;
 * cada archivo es una base SQLite (tablas cats, furniture, files, properties…). Aquí el juego se ve con el
 * SteamID falso del runtime (runtime/src/steam.c), así que al importar se pone ese ID en
 * properties.owner_steamid: el juego solo carga partidas cuyo dueño es el jugador actual.
 */
final class PartidasPc {
    private PartidasPc() {}

    static final String STEAM_ID = "76561197960265729";       // 0x0110000100000001, el de steam.c
    static final int HUECOS = 3;
    /** SteamID64 of the player's PC account, learnt from the first imported save */
    static final String STEAM_PC = "steamid_pc";

    static File carpeta(File user) { return new File(user, "pref/Glaiel Games/Mewgenics/" + STEAM_ID + "/saves"); }
    static File archivo(File user, int hueco) {
        return new File(carpeta(user), String.format(Locale.ROOT, "steamcampaign%02d.sav", hueco + 1));
    }

    /** «Partida 1 · 2,3 MB · 05/12 18:40» o «Partida 1 · vacía». */
    static String resumen(File user, int hueco) {
        File f = archivo(user, hueco);
        if (!f.isFile() || f.length() == 0) return "Partida " + (hueco + 1) + " · vacía";
        return String.format(Locale.getDefault(), "Partida %d · %.1f MB · %s", hueco + 1, f.length() / 1048576.0,
                new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(f.lastModified())));
    }

    static String nombre(Context c, Uri u) {
        try (Cursor k = c.getContentResolver().query(u, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0);
        } catch (Exception ignored) { }
        String s = u.getLastPathSegment();
        return s != null ? s : "partida.sav";
    }

    /** steamcampaign02.sav -> 1 (la partida 2); sin número reconocible, la 1. */
    static int huecoDe(String nombre) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d)\\D*\\.sav$").matcher(nombre.toLowerCase(Locale.ROOT));
        if (m.find()) { int n = m.group(1).charAt(0) - '1'; if (n >= 0 && n < HUECOS) return n; }
        return 0;
    }

    /** El juego corre en su propio proceso («:game»): su pid, o 0 si no está abierto. */
    static int pidJuego(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null || am.getRunningAppProcesses() == null) return 0;
        for (ActivityManager.RunningAppProcessInfo p : am.getRunningAppProcesses())
            if (p.processName != null && p.processName.endsWith(":game")) return p.pid;
        return 0;
    }

    /**
     * Copia el .sav del PC en la partida «hueco». Lo que hubiera en ese hueco se guarda antes en
     * saves/backups/. Devuelve un texto para el jugador; lanza IOException si el archivo no sirve.
     */
    static String importar(Context c, File user, Uri origen, int hueco) throws IOException {
        File dir = carpeta(user);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no se puede crear la carpeta de partidas");
        File destino = archivo(user, hueco), tmp = new File(dir, destino.getName() + ".importando");
        try (InputStream in = c.getContentResolver().openInputStream(origen); OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("no se puede leer el archivo");
            byte[] buf = new byte[1 << 16];
            int k, total = 0;
            while ((k = in.read(buf)) > 0) { out.write(buf, 0, k); total += k; }
            if (total < 100) throw new IOException("el archivo está vacío");
        } catch (IOException e) { tmp.delete(); throw e; }
        byte[] cab = new byte[16];
        try (InputStream in = new FileInputStream(tmp)) {
            if (in.read(cab) != 16 || !new String(cab, 0, 15, "US-ASCII").equals("SQLite format 3")) {
                tmp.delete();
                throw new IOException("no es una partida de Mewgenics (busca steamcampaign01.sav, 02 o 03)");
            }
        }
        String antiguoDueno = null;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(tmp.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            if (!tabla(db, "cats") || !tabla(db, "properties")) throw new IOException("no es una partida de Mewgenics (le faltan tablas)");
            try (Cursor k = db.rawQuery("SELECT data FROM properties WHERE key = 'owner_steamid'", null)) {
                if (k.moveToFirst()) antiguoDueno = k.getString(0);
            } catch (Exception ignored) { }
            db.execSQL("INSERT OR REPLACE INTO properties(key, data) VALUES('owner_steamid', ?)", new Object[] { STEAM_ID });
        } catch (IOException e) { tmp.delete(); throw e; }
        catch (Exception e) { tmp.delete(); throw new IOException("la partida está dañada (" + e.getMessage() + ")"); }
        for (String ext : new String[] { "-journal", "-wal", "-shm" }) new File(tmp.getPath() + ext).delete();
        // the player's real Steam account, for exporting back to the PC later
        if (antiguoDueno != null && antiguoDueno.matches("7656\\d{13}") && !antiguoDueno.equals(STEAM_ID))
            Opciones.prefs(c).edit().putString(STEAM_PC, antiguoDueno).apply();

        String apartada = "";
        if (destino.isFile() && destino.length() > 0) {
            File copias = new File(dir, "backups");
            copias.mkdirs();
            File vieja = new File(copias, destino.getName().replace(".sav", "") + "-antes-de-importar-"
                    + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".sav");
            if (!destino.renameTo(vieja)) { tmp.delete(); throw new IOException("no se puede apartar la partida actual"); }
            apartada = "\nLa que había se ha guardado en saves/backups.";
        }
        // restos de la base anterior: con un -wal ajeno el juego vería una mezcla de las dos partidas
        for (String ext : new String[] { "-journal", "-wal", "-shm" }) new File(destino.getPath() + ext).delete();
        if (!tmp.renameTo(destino)) throw new IOException("no se puede colocar la partida");
        return "✔ Partida del PC importada en la partida " + (hueco + 1) + "."
                + (antiguoDueno != null && !antiguoDueno.equals(STEAM_ID) ? "\nCuenta de Steam adaptada a Android." : "") + apartada;
    }

    /**
     * Copia la partida «hueco» a un .sav para el PC. Si ya se importó alguna partida del PC, se le pone de
     * nuevo la cuenta de Steam de esa partida (el juego en el PC solo carga las de su jugador).
     */
    static String exportar(Context c, File user, int hueco, Uri destino) throws IOException {
        File f = archivo(user, hueco);
        if (!f.isFile() || f.length() == 0) throw new IOException("la partida " + (hueco + 1) + " está vacía");
        File tmp = new File(c.getCacheDir(), "exportar.sav");
        tmp.delete();
        for (String ext : new String[] { "-journal", "-wal", "-shm" }) new File(tmp.getPath() + ext).delete();
        copiar(new FileInputStream(f), new FileOutputStream(tmp));
        // un -wal al lado del .sav tiene los últimos cambios aún no escritos en él: va con la copia
        File wal = new File(f.getPath() + "-wal");
        if (wal.isFile() && wal.length() > 0) copiar(new FileInputStream(wal), new FileOutputStream(tmp.getPath() + "-wal"));
        String cuenta = Opciones.prefs(c).getString(STEAM_PC, null);
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(tmp.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).close();
            try (Cursor k = db.rawQuery("PRAGMA journal_mode = DELETE", null)) { k.moveToFirst(); }
            if (cuenta != null) db.execSQL("INSERT OR REPLACE INTO properties(key, data) VALUES('owner_steamid', ?)", new Object[] { cuenta });
        } catch (Exception e) {
            throw new IOException("no se pudo preparar la partida (" + e.getMessage() + ")");
        }
        OutputStream out = c.getContentResolver().openOutputStream(destino);
        if (out == null) throw new IOException("no se puede escribir el archivo");
        copiar(new FileInputStream(tmp), out);
        tmp.delete();
        for (String ext : new String[] { "-journal", "-wal", "-shm" }) new File(tmp.getPath() + ext).delete();
        return "✔ Partida " + (hueco + 1) + " guardada como .sav para el PC."
                + (cuenta != null ? "\nCon tu cuenta de Steam del PC." : "\nOjo: aún no se conoce tu cuenta de Steam del PC (se aprende al importar una partida de allí); puede que el juego en el PC no la cargue.");
    }

    private static void copiar(InputStream in, OutputStream out) throws IOException {
        try (InputStream i = in; OutputStream o = out) {
            byte[] buf = new byte[1 << 16];
            int k;
            while ((k = i.read(buf)) > 0) o.write(buf, 0, k);
        }
    }

    private static boolean tabla(SQLiteDatabase db, String t) {
        try (Cursor k = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", new String[] { t })) {
            return k.moveToFirst();
        }
    }
}
