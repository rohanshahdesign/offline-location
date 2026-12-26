package com.rohanshah.towerping;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Packs a trail into one 160-character SMS. Pure Java, see PRD.md, "Message format".
 * text = "TP2:" + base64( tag[8] + encrypted(body) )
 * body = battery[1], top bit set when sharing was turned off; time[4] lat[4] lon[4], then per point varints: dt, dLat, dLon
 */
public final class Codec {
    public static final String PREFIX = "TP2:";
    /** TP1 is the same without the turned-off bit, so texts from version 0.1 can still be read. */
    private static final Pattern MESSAGE = Pattern.compile("TP[12]:[A-Za-z0-9+/]{28,}");
    private static final int STOPPED = 0x80;
    private static final int TAG = 8, MAX_BODY = (160 - 4) / 4 * 3 - TAG; // 109 bytes

    public static final class Packet {
        public final int battery; public final boolean stopped; public final List<Point> points;
        Packet(int battery, boolean stopped, List<Point> points) { this.battery = battery; this.stopped = stopped; this.points = points; }
    }

    private final byte[] key, macKey, encKey;

    /** Slow by design (key stretching): do it once and keep key(). */
    public Codec(String code) { this(stretch(code)); }
    public Codec(byte[] key) { this.key = key; macKey = Arrays.copyOfRange(key, 0, 32); encKey = Arrays.copyOfRange(key, 32, 48); }
    public byte[] key() { return key.clone(); }

    private static byte[] stretch(String code) {
        try {
            String clean = normalizeCode(code);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
                new PBEKeySpec(clean.toCharArray(), "towerping-v1".getBytes(StandardCharsets.UTF_8), 100_000, 384)).getEncoded();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static String normalizeCode(String s) { return s.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", ""); }

    public static boolean isMessage(String text) { return MESSAGE.matcher(text).lookingAt(); }
    /** Every TowerPing message inside a longer text, such as several texts copied together. */
    public static List<String> find(String text) {
        List<String> out = new ArrayList<>(); Matcher m = MESSAGE.matcher(text);
        while (m.find() && out.size() < 500) out.add(m.group());
        return out;
    }

    /** Fits all points if possible; otherwise thins them evenly, always keeping first and newest. */
    public String encode(List<Point> pts, int battery, boolean stopped) {
        if (pts.isEmpty()) throw new IllegalArgumentException("no points");
        for (int n = pts.size(); ; n--) {
            byte[] body = pack(thin(pts, n), Math.max(0, Math.min(100, battery)) | (stopped ? STOPPED : 0));
            if (body.length <= MAX_BODY) return seal(body);
        }
    }

    static List<Point> thin(List<Point> p, int n) {
        if (n >= p.size()) return p;
        if (n <= 1) return p.subList(p.size() - 1, p.size());
        List<Point> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(p.get((int) ((long) i * (p.size() - 1) / (n - 1))));
        return out;
    }

    private static byte[] pack(List<Point> pts, int first) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Point a = pts.get(0);
        byte[] head = ByteBuffer.allocate(13).put((byte) first).putInt((int) a.time).putInt(a.lat).putInt(a.lon).array();
        o.write(head, 0, head.length);
        for (int i = 1; i < pts.size(); i++) {
            Point b = pts.get(i);
            varint(o, zig(b.time - a.time)); varint(o, zig((long) b.lat - a.lat)); varint(o, zig((long) b.lon - a.lon));
            a = b;
        }
        return o.toByteArray();
    }

    /** Returns null for anything that is not a genuine packet made with this code. */
    public Packet decode(String text) {
        try {
            if (text == null || !isMessage(text)) return null;
            byte[] raw = Base64.getDecoder().decode(text.substring(PREFIX.length()).trim());
            if (raw.length < TAG + 13) return null;
            byte[] tag = Arrays.copyOf(raw, TAG);
            byte[] body = crypt(Arrays.copyOfRange(raw, TAG, raw.length), tag);
            if (!java.security.MessageDigest.isEqual(tag, tag(body))) return null;
            ByteBuffer b = ByteBuffer.wrap(body);
            int first = b.get() & 0xff;
            long t = b.getInt() & 0xffffffffL; int lat = b.getInt(), lon = b.getInt();
            List<Point> out = new ArrayList<>();
            out.add(new Point(t, lat, lon));
            while (b.hasRemaining()) {
                t += unzig(varint(b)); lat += (int) unzig(varint(b)); lon += (int) unzig(varint(b));
                out.add(new Point(t, lat, lon));
            }
            return new Packet(first & ~STOPPED, (first & STOPPED) != 0, out);
        } catch (Exception e) { return null; }
    }

    private String seal(byte[] body) {
        try {
            byte[] tag = tag(body);
            byte[] enc = crypt(body, tag);
            return PREFIX + Base64.getEncoder().withoutPadding().encodeToString(
                ByteBuffer.allocate(TAG + enc.length).put(tag).put(enc).array());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private byte[] tag(byte[] body) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(macKey, "HmacSHA256"));
        return Arrays.copyOf(m.doFinal(body), TAG);
    }
    private byte[] crypt(byte[] in, byte[] tag) throws Exception {
        Cipher c = Cipher.getInstance("AES/CTR/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"), new IvParameterSpec(Arrays.copyOf(tag, 16)));
        return c.doFinal(in);
    }
    private static long zig(long v) { return (v << 1) ^ (v >> 63); }
    private static long unzig(long v) { return (v >>> 1) ^ -(v & 1); }
    private static void varint(ByteArrayOutputStream o, long v) {
        while ((v & ~0x7fL) != 0) { o.write((int) (v & 0x7f) | 0x80); v >>>= 7; }
        o.write((int) v);
    }
    private static long varint(ByteBuffer b) {
        long v = 0;
        for (int s = 0; s < 64; s += 7) { int x = b.get(); v |= (long) (x & 0x7f) << s; if (x >= 0) return v; }
        throw new IllegalArgumentException("bad varint");
    }
}
