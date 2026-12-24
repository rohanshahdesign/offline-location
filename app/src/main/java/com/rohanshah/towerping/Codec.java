package com.rohanshah.towerping;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Packs a trail into one 160-character SMS. Pure Java, see PRD.md, "Message format".
 * text = "TP1:" + base64( tag[8] + encrypted(body) )
 * body = battery[1] time[4] lat[4] lon[4], then per point varints: dt, dLat, dLon
 */
public final class Codec {
    public static final String PREFIX = "TP1:";
    private static final int TAG = 8, MAX_BODY = (160 - 4) / 4 * 3 - TAG; // 109 bytes

    public static final class Packet {
        public final int battery; public final List<Point> points;
        Packet(int battery, List<Point> points) { this.battery = battery; this.points = points; }
    }

    private final byte[] macKey, encKey;

    /** Slow by design (key stretching): create once and reuse. */
    public Codec(String code) {
        try {
            String clean = normalizeCode(code);
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
                new PBEKeySpec(clean.toCharArray(), "towerping-v1".getBytes(StandardCharsets.UTF_8), 100_000, 384)).getEncoded();
            macKey = Arrays.copyOfRange(k, 0, 32);
            encKey = Arrays.copyOfRange(k, 32, 48);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static String normalizeCode(String s) { return s.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", ""); }

    /** Fits all points if possible; otherwise thins them evenly, always keeping first and newest. */
    public String encode(List<Point> pts, int battery) {
        if (pts.isEmpty()) throw new IllegalArgumentException("no points");
        for (int n = pts.size(); ; n--) {
            byte[] body = pack(thin(pts, n), battery);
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

    private static byte[] pack(List<Point> pts, int battery) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Point a = pts.get(0);
        byte[] head = ByteBuffer.allocate(13).put((byte) battery).putInt((int) a.time).putInt(a.lat).putInt(a.lon).array();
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
            if (text == null || !text.startsWith(PREFIX)) return null;
            byte[] raw = Base64.getDecoder().decode(text.substring(PREFIX.length()).trim());
            if (raw.length < TAG + 13) return null;
            byte[] tag = Arrays.copyOf(raw, TAG);
            byte[] body = crypt(Arrays.copyOfRange(raw, TAG, raw.length), tag);
            if (!java.security.MessageDigest.isEqual(tag, tag(body))) return null;
            ByteBuffer b = ByteBuffer.wrap(body);
            int battery = b.get() & 0xff;
            long t = b.getInt() & 0xffffffffL; int lat = b.getInt(), lon = b.getInt();
            List<Point> out = new ArrayList<>();
            out.add(new Point(t, lat, lon));
            while (b.hasRemaining()) {
                t += unzig(varint(b)); lat += (int) unzig(varint(b)); lon += (int) unzig(varint(b));
                out.add(new Point(t, lat, lon));
            }
            return new Packet(battery, out);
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
