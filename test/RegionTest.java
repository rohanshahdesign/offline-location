import com.rohanshah.towerping.Region;

public class RegionTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); System.out.println("ok  " + what); }
    static String at(double lat, double lon) { Region r = Region.covering(lat, lon); return r == null ? "none" : r.id; }
    static String find(String q) { Region.Place p = Region.search(q, 4).get(0); return at(p.lat, p.lon); }

    public static void main(String[] a) {
        check(find("mumbai").equals("India-North-West"), "Mumbai suggests North-West");
        check(Region.byId("India-South").covers(19.08, 72.88), "South also covers Mumbai");
        check(find("bangalore").equals("India-South"), "Bengaluru is found by its old name, in South");
        check(find("delhi").equals("India-North-West") && find("manali").equals("India-North-West") && find("leh").equals("India-North-West"), "Delhi, Manali and Leh are in North-West");
        check(find("sikkim").equals("India-North-East") && find("tawang").equals("India-North-East") && find("kolkata").equals("India-North-East"), "Sikkim, Tawang and Kolkata are in North-East");
        check(find("port bl").equals("India-South") && find("lakshad").equals("India-South"), "Islands are in South");
        check(at(27.71, 85.32).equals("none") && at(48.85, 2.35).equals("none"), "Kathmandu and Paris have no India map");
        for (String l : "abcdefghijklmnopqrstuvwxyz".split(""))
            for (Region.Place p : Region.search(l, 999)) if (at(p.lat, p.lon).equals("none")) throw new AssertionError(p.name + " has no map");
        check(true, "every listed place has a map");
        check(Region.search("zzz", 4).isEmpty() && Region.search(" ", 4).isEmpty(), "no match and empty search give nothing");
        check(Region.search("ma", 4).size() == 4, "suggestions are limited");
    }
}
