package com.rohanshah.towerping;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.mapsforge.core.model.BoundingBox;
import org.mapsforge.map.reader.MapFile;

/** Map files kept on this phone, and the one import that can run at a time. */
final class Maps {
    private static final byte[] MAGIC = "mapsforge binary OSM".getBytes();
    private static final Map<String, BoundingBox> boxes = new HashMap<>();

    static volatile boolean busy;
    static volatile int percent;
    /** Result of the last import: one is set when it ends. */
    static volatile String error, added;
    /** Whether that import was the app's own download, and whether it only lacked space. */
    static volatile boolean downloaded, noSpace;

    private static File dir(Context c) { File d = new File(c.getFilesDir(), "maps"); d.mkdirs(); return d; }
    static File file(Context c, String id) { return new File(dir(c), id + ".map"); }
    static boolean has(Context c, String id) { return file(c, id).exists(); }
    static boolean delete(Context c, String id) { boxes.remove(id); return file(c, id).delete(); }

    /** Frees the space of an import that was cut off when the app was killed. */
    static void tidy(Context c) { if (!busy) new File(dir(c), "import.part").delete(); }

    static List<String> installed(Context c) {
        List<String> out = new ArrayList<>(); String[] all = dir(c).list();
        if (all != null) for (String n : all) if (n.endsWith(".map")) out.add(n.substring(0, n.length() - 4));
        Collections.sort(out); return out;
    }
    static String name(String id) { Region r = Region.byId(id); return r != null ? r.name : id.replace('-', ' '); }

    /** Id of a map on this phone that covers the position, preferring the one already on screen, or null. */
    static String covering(Context c, double lat, double lon, String prefer) {
        if (prefer != null && has(c, prefer) && covers(c, prefer, lat, lon)) return prefer;
        for (String id : installed(c)) if (covers(c, id, lat, lon)) return id;
        return null;
    }
    private static boolean covers(Context c, String id, double lat, double lon) {
        Region r = Region.byId(id); if (r != null) return r.covers(lat, lon);
        BoundingBox b = boxes.get(id); // a map of another country: use the bounds in its own header
        if (b == null) {
            try { b = bounds(file(c, id)); } catch (RuntimeException e) { return false; }
            boxes.put(id, b);
        }
        return b.contains(lat, lon);
    }
    private static BoundingBox bounds(File f) { MapFile m = new MapFile(f); try { return m.boundingBox(); } finally { m.close(); } }

    /** Unpacks straight from the chosen file, so the phone never needs room for a second copy of the download. */
    static void add(Context activity, Uri from) {
        if (busy) return;
        Context c = activity.getApplicationContext();
        busy = true; percent = 0; error = added = null; noSpace = false; downloaded = "file".equals(from.getScheme());
        new Thread(() -> {
            File part = new File(dir(c), "import.part");
            try { added = unpack(c, from, part); }
            catch (Problem e) { error = e.getMessage(); }
            catch (EOFException | ZipException e) { error = "That file is incomplete or damaged. Let the download finish, or download it again."; }
            catch (Exception e) { noSpace = dir(c).getUsableSpace() < 50_000_000; error = noSpace ? "There isn't enough free space on this phone." : "Couldn't read that file. Try choosing it again."; }
            finally { part.delete(); busy = false; }
        }, "map-import").start();
    }
    private static final class Problem extends Exception { Problem(String s) { super(s); } }
    private static final String NOT_A_MAP = "That isn't a map file. Choose the .zip you downloaded, usually in Downloads.";

    private static String unpack(Context c, Uri from, File part) throws Exception {
        long total = -1;
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(from, "r")) { if (f != null) total = f.getStatSize(); }
        long[] read = {0};
        InputStream raw = c.getContentResolver().openInputStream(from); if (raw == null) throw new IOException();
        try (BufferedInputStream in = new BufferedInputStream(new FilterInputStream(raw) {
            @Override public int read() throws IOException { int b = super.read(); if (b >= 0) read[0]++; return b; }
            @Override public int read(byte[] b, int o, int l) throws IOException { int n = super.read(b, o, l); if (n > 0) read[0] += n; return n; }
        }, 1 << 16)) {
            in.mark(4); boolean zip = in.read() == 'P' && in.read() == 'K'; in.reset();
            InputStream data = in; String name = from.getLastPathSegment(); long size = total;
            if (zip) {
                ZipInputStream z = new ZipInputStream(in); ZipEntry e;
                do { e = z.getNextEntry(); if (e == null) throw new Problem(NOT_A_MAP); } while (!e.getName().endsWith(".map"));
                data = z; name = e.getName(); size = e.getSize();
            }
            byte[] buf = new byte[1 << 16]; int n = 0;
            while (n < MAGIC.length) { int k = data.read(buf, n, MAGIC.length - n); if (k < 0) throw new Problem(NOT_A_MAP); n += k; }
            for (int i = 0; i < MAGIC.length; i++) if (buf[i] != MAGIC[i]) throw new Problem(NOT_A_MAP);
            if (size > 0 && size + 100_000_000 > dir(c).getUsableSpace())
                { noSpace = true; throw new Problem(String.format(Locale.ROOT, "This map needs %.1f GB of free space on this phone.", (size + 100_000_000) / 1e9)); }
            try (FileOutputStream out = new FileOutputStream(part)) {
                do { out.write(buf, 0, n); if (total > 0) percent = (int) Math.min(99, read[0] * 100 / total); } while ((n = data.read(buf)) >= 0);
                out.getFD().sync();
            }
            String id = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf(':')) + 1).replaceFirst("(_oam)?(\\.osm)?\\.map$", "").replaceAll("[^A-Za-z0-9-]", "-");
            // The map's header records its own full length, so opening it also catches a file cut short.
            try { bounds(part); } catch (RuntimeException e) { throw new Problem("That map file is incomplete or damaged. Download it again."); }
            boxes.remove(id);
            if (!part.renameTo(file(c, id))) throw new IOException();
            return id;
        }
    }
}
