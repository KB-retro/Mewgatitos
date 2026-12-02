package ch.plum.mewgenics;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Copia de seguridad de las partidas: todo files/user (partidas, ajustes del juego, logros) en un ZIP
 * que el jugador guarda donde quiera, y su restauración.
 */
final class Copias {
    private Copias() {}

    static String nombreSugerido() {
        return "mewgenics-partidas-" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ROOT).format(new Date()) + ".zip";
    }

    /** Guarda la carpeta de usuario en el ZIP de destino. Devuelve el número de archivos. */
    static int exportar(Context c, File user, Uri destino) throws IOException {
        int[] n = { 0 };
        try (OutputStream os = c.getContentResolver().openOutputStream(destino, "w");
             ZipOutputStream zip = new ZipOutputStream(os)) {
            if (os == null) throw new IOException("no se puede escribir el archivo");
            añadir(zip, user, "", n);
        }
        return n[0];
    }

    private static void añadir(ZipOutputStream zip, File dir, String rel, int[] n) throws IOException {
        File[] hijos = dir.listFiles();
        if (hijos == null) return;
        byte[] buf = new byte[1 << 16];
        for (File f : hijos) {
            String nombre = rel.isEmpty() ? f.getName() : rel + "/" + f.getName();
            if (f.isDirectory()) { añadir(zip, f, nombre, n); continue; }
            if (nombre.equals("runtime.log") || nombre.endsWith(".tmp")) continue;
            zip.putNextEntry(new ZipEntry(nombre));
            try (InputStream in = new FileInputStream(f)) {
                int k;
                while ((k = in.read(buf)) > 0) zip.write(buf, 0, k);
            }
            zip.closeEntry();
            n[0]++;
        }
    }

    /**
     * Restaura un ZIP exportado. La carpeta actual se conserva como user.anterior-<fecha> por si acaso.
     * Devuelve el número de archivos restaurados.
     */
    static int importar(Context c, File user, Uri origen) throws IOException {
        File tmp = new File(user.getParentFile(), "user.restaurando");
        borrar(tmp);
        if (!tmp.mkdirs()) throw new IOException("no se puede crear " + tmp);
        int n = 0;
        boolean pareceCopia = false;
        String base = tmp.getCanonicalPath() + File.separator;
        try (InputStream is = c.getContentResolver().openInputStream(origen);
             ZipInputStream zip = new ZipInputStream(is)) {
            if (is == null) throw new IOException("no se puede leer el archivo");
            ZipEntry e;
            byte[] buf = new byte[1 << 16];
            while ((e = zip.getNextEntry()) != null) {
                File out = new File(tmp, e.getName());
                if (!out.getCanonicalPath().startsWith(base)) throw new IOException("ZIP no válido");   // rutas fuera de la carpeta
                if (e.isDirectory()) { out.mkdirs(); continue; }
                if (e.getName().startsWith("pref/") || e.getName().equals("logros.txt")) pareceCopia = true;
                File p = out.getParentFile();
                if (p != null) p.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int k;
                    while ((k = zip.read(buf)) > 0) os.write(buf, 0, k);
                }
                n++;
            }
        } catch (IOException ex) {
            borrar(tmp);
            throw ex;
        }
        if (!pareceCopia) { borrar(tmp); throw new IOException("este ZIP no es una copia de partidas de Mewgenics"); }
        File viejo = new File(user.getParentFile(), "user.anterior-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()));
        if (user.exists() && !user.renameTo(viejo)) { borrar(tmp); throw new IOException("no se puede apartar la carpeta actual"); }
        if (!tmp.renameTo(user)) { viejo.renameTo(user); throw new IOException("no se puede colocar la copia"); }
        return n;
    }

    static void borrar(File f) {
        if (f == null || !f.exists()) return;
        File[] h = f.listFiles();
        if (h != null) for (File x : h) borrar(x);
        f.delete();
    }
}
