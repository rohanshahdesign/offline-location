import com.rohanshah.towerping.*;
import java.util.*;

public class CodecTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); System.out.println("ok  " + what); }
    static List<Point> walk(int n, int step, long seed) {
        Random r = new Random(seed); List<Point> p = new ArrayList<>(); double lat = 32.2461, lon = 78.0349;
        for (int i = 0; i < n; i++) { p.add(Point.of(1798000000L + i * 60L, lat, lon)); lat += r.nextGaussian() * step / 1e5; lon += r.nextGaussian() * step / 1e5; }
        return p;
    }
    static boolean same(List<Point> a, List<Point> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) { Point x = a.get(i), y = b.get(i); if (x.time != y.time || x.lat != y.lat || x.lon != y.lon) return false; }
        return true;
    }
    public static void main(String[] a) {
        Codec c = new Codec("ABCD-EFGH-JKLM");
        List<Point> ten = walk(10, 60, 1); String s = c.encode(ten, 87, false); Codec.Packet p = c.decode(s);
        check(same(ten, p.points) && p.battery == 87 && !p.stopped && s.startsWith("TP2:"), "10 walking points survive the round trip (" + s.length() + " chars)");
        Codec.Packet off = c.decode(c.encode(ten, 100, true));
        check(off.stopped && off.battery == 100 && same(ten, off.points), "turning sharing off survives the round trip");
        // Made with version 0.1, before the turned-off bit.
        Codec.Packet old = c.decode("TP1:6dwbsfE/+7is92ZgLykawQNdlwlmN/7l03dzfVSbvNkiEZN/yPMnWS63kfJNhTiRMwIZ+rw");
        check(old != null && !old.stopped && old.battery == 87 && same(ten, old.points), "texts from version 0.1 can still be read");
        String two = "Mum: " + s + "\n" + c.encode(walk(3, 60, 2), 5, false) + " sent 4:52 PM";
        check(Codec.find(two).size() == 2 && c.decode(Codec.find(two).get(0)) != null && c.decode(Codec.find(two).get(1)) != null, "texts are found inside copied or shared text");
        check(Codec.find("hello TP2:short").isEmpty() && !Codec.isMessage("hi " + s), "other text is not mistaken for one");
        check(new Codec("abcdefghjklm").decode(s) != null, "code works without dashes or capitals");
        check(new Codec(c.key()).decode(s) != null && new Codec(c.key()).encode(ten, 87, false).equals(s), "a saved key works like the code");
        check(new Codec("ABCD-EFGH-JKLN").decode(s) == null, "wrong code is rejected");
        int bad = 0; for (int i = 4; i < s.length() - 1; i++) { char[] t = s.toCharArray(); t[i] = t[i] == 'A' ? 'B' : 'A'; if (c.decode(new String(t)) != null) bad++; }
        check(bad == 0, "changing any character is detected");
        for (String j : new String[]{"", "hello", "TP2:", "TP2:!!!!", "TP2:AAAA"}) if (c.decode(j) != null) throw new AssertionError(j);
        check(c.decode(null) == null, "ordinary texts are ignored");
        int min = 999;
        for (int k = 0; k < 500; k++) {
            List<Point> w = walk(600, 60, k); String m = c.encode(w, 50, k % 2 == 0); List<Point> d = c.decode(m).points; min = Math.min(min, d.size());
            if (m.length() > 160 || d.get(0).time != w.get(0).time || d.get(d.size() - 1).time != w.get(599).time) throw new AssertionError("backlog");
        }
        check(true, "10-hour backlog always fits one SMS, keeping at least " + min + " points");
        int most = 0; for (int n = 1; n < 60; n++) if (c.decode(c.encode(walk(n, 60, 3), 5, true)).points.size() == n) most = n;
        System.out.println("    one SMS carries " + most + " one-minute walking points");
        List<Point> far = Arrays.asList(new Point(1, -9000000, -18000000), new Point(4000000000L, 9000000, 18000000));
        check(same(far, c.decode(c.encode(far, 0, false)).points), "extreme coordinates survive");
    }
}
