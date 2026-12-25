package com.rohanshah.towerping;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The map files offered, the area each one covers, and places to search. Pure Java, no Android imports. */
public final class Region {
    private static final String FOLDER = "https://ftp.gwdg.de/pub/misc/openstreetmap/openandromaps/mapsV5/asia/";

    public final String id, name, about, size;
    /** Bytes the unpacked map takes on the phone. */
    public final long bytes;
    /** Bytes of the download, as measured in December 2026. The files are updated now and then, so this is approximate. */
    public final long zipBytes;
    /** Outline as lat, lon pairs. OpenAndroMaps publishes it only as a picture, so it is good to about 0.2 degrees. */
    private final double[] outline;

    private Region(String id, String name, String about, String size, long zipBytes, long bytes, double... outline) {
        this.id = id; this.name = name; this.about = about; this.size = size; this.zipBytes = zipBytes; this.bytes = bytes; this.outline = outline;
    }
    public String url() { return FOLDER + id + ".zip"; }

    /** Where two overlap, the earlier one is suggested. */
    public static final Region[] ALL = {
        new Region("India-North-West", "India North-West", "Mumbai, Delhi, Gujarat, Rajasthan, Himachal, Uttarakhand, Kashmir, Ladakh", "1.1 GB", 1_110_907_116L, 1_475_291_284L,
            36, 73.5, 36, 79.95, 31.4, 79.95, 30.3, 81.29, 28.9, 80.45, 18, 80.45, 18, 67, 23.1, 67, 27.2, 68.9, 31.1, 73.5),
        new Region("India-North-East", "India North-East", "Kolkata, Varanasi, Bihar, Jharkhand, Odisha, Sikkim, Assam, Meghalaya", "1.3 GB", 1_298_170_551L, 1_740_790_072L,
            29, 79, 29, 80.3, 27.6, 83.15, 26.6, 87.8, 28.1, 88.27, 28.25, 89.2, 27, 89.2, 27, 91.7, 27.85, 91.7, 29.5, 94.55, 29.5, 96.4, 28.1, 97.7, 27, 97.4, 26.4, 95.6, 18, 91.3, 18, 79),
        new Region("India-South", "India South", "Bengaluru, Chennai, Hyderabad, Goa, Kerala, Andaman, Lakshadweep", "0.8 GB", 789_619_170L, 1_105_908_616L,
            20, 67, 20, 92.5, 15.5, 93.5, 13.7, 96, 5, 96, 5, 67),
    };

    public static Region byId(String id) { for (Region r : ALL) if (r.id.equals(id)) return r; return null; }
    /** The first file covering this position, or null when none does. */
    public static Region covering(double lat, double lon) { for (Region r : ALL) if (r.covers(lat, lon)) return r; return null; }

    public boolean covers(double lat, double lon) {
        boolean in = false; int n = outline.length;
        for (int i = 0, j = n - 2; i < n; j = i, i += 2) {
            double a = outline[i], b = outline[j];
            if (a > lat != b > lat && lon < (outline[j + 1] - outline[i + 1]) * (lat - a) / (b - a) + outline[i + 1]) in = !in;
        }
        return in;
    }

    public static final class Place {
        public final String name; public final double lat, lon;
        Place(String name, double lat, double lon) { this.name = name; this.lat = lat; this.lon = lon; }
    }
    /** Places where any word starts with the text; names that start with it come first. */
    public static List<Place> search(String text, int max) {
        String q = text.trim().toLowerCase(Locale.ROOT); List<Place> first = new ArrayList<>(), rest = new ArrayList<>();
        if (q.isEmpty()) return first;
        for (Place p : PLACES) {
            String n = p.name.toLowerCase(Locale.ROOT);
            if (n.startsWith(q)) first.add(p); else if (n.contains(" " + q) || n.contains("(" + q)) rest.add(p);
        }
        first.addAll(rest);
        return first.size() > max ? first.subList(0, max) : first;
    }

    /** Rough centres: they only have to land in the right file. */
    static final Place[] PLACES = parse(
        "Mumbai (Bombay),19.08,72.88;Delhi,28.61,77.21;Bengaluru (Bangalore),12.97,77.59;Hyderabad,17.38,78.48;Chennai (Madras),13.08,80.27;"
        + "Kolkata (Calcutta),22.57,88.36;Pune,18.52,73.86;Ahmedabad,23.02,72.57;Surat,21.17,72.83;Jaipur,26.91,75.79;Lucknow,26.85,80.95;"
        + "Kanpur,26.45,80.33;Nagpur,21.15,79.09;Indore,22.72,75.86;Bhopal,23.26,77.41;Patna,25.59,85.14;Vadodara,22.31,73.18;Agra,27.18,78.01;"
        + "Nashik,20.00,73.79;Varanasi,25.32,82.97;Prayagraj (Allahabad),25.44,81.85;Amritsar,31.63,74.87;Ludhiana,30.90,75.86;Chandigarh,30.73,76.78;"
        + "Ranchi,23.34,85.31;Raipur,21.25,81.63;Bhubaneswar,20.30,85.82;Puri,19.81,85.83;Visakhapatnam (Vizag),17.69,83.22;Vijayawada,16.51,80.65;"
        + "Tirupati,13.63,79.42;Mysuru (Mysore),12.30,76.64;Mangaluru (Mangalore),12.91,74.86;Kochi (Cochin),9.93,76.27;Thiruvananthapuram (Trivandrum),8.52,76.94;"
        + "Coimbatore,11.02,76.96;Madurai,9.93,78.12;Puducherry (Pondicherry),11.94,79.81;Rameswaram,9.29,79.31;Kanyakumari,8.09,77.55;Guwahati,26.14,91.74;"
        + "Goa,15.40,74.01;Kerala,10.35,76.51;Karnataka,14.50,75.72;Tamil Nadu,11.13,78.66;Telangana,17.60,79.02;Andhra Pradesh,15.91,79.74;Odisha,20.95,85.10;"
        + "Bihar,25.10,85.31;Jharkhand,23.61,85.28;West Bengal,23.50,87.70;Assam,26.20,92.94;Meghalaya,25.47,91.37;Nagaland,26.10,94.30;Manipur,24.66,93.91;"
        + "Mizoram,23.16,92.94;Tripura,23.80,91.50;Sikkim,27.50,88.50;Arunachal Pradesh,27.90,94.50;Punjab,31.10,75.34;Haryana,29.06,76.09;Rajasthan,27.02,74.22;"
        + "Gujarat,22.60,71.60;Himachal Pradesh,31.80,77.20;Uttarakhand,30.20,79.10;Kashmir,34.08,74.80;Jammu,32.73,74.86;Ladakh,34.20,77.60;"
        + "Manali,32.24,77.19;Hampta Pass,32.27,77.36;Shimla,31.10,77.17;Kullu,31.96,77.11;Kasol,32.01,77.31;Kheerganga,31.99,77.51;Triund,32.26,76.35;"
        + "Dharamshala (McLeod Ganj),32.22,76.32;Bir Billing,32.04,76.72;Dalhousie,32.54,75.97;Spiti (Kaza),32.23,78.07;Kinnaur (Kalpa),31.54,78.26;"
        + "Bhrigu Lake,32.30,77.24;Beas Kund,32.36,77.09;Pin Parvati Pass,31.83,77.80;Leh,34.15,77.58;Pangong Lake,33.75,78.65;Nubra Valley,34.60,77.60;"
        + "Zanskar (Chadar),33.47,76.88;Kargil,34.56,76.13;Srinagar,34.08,74.80;Gulmarg,34.05,74.38;Pahalgam,34.01,75.32;Sonamarg,34.30,75.29;"
        + "Kashmir Great Lakes,34.40,75.10;Tarsar Marsar,34.14,75.13;Amarnath,34.21,75.50;Vaishno Devi (Katra),33.03,74.95;Rishikesh,30.09,78.27;Haridwar,29.95,78.16;"
        + "Dehradun,30.32,78.03;Mussoorie,30.46,78.07;Nainital,29.38,79.46;Auli (Joshimath),30.55,79.56;Kedarnath,30.73,79.07;Badrinath,30.74,79.49;"
        + "Gangotri (Gaumukh),30.99,78.94;Yamunotri,31.01,78.46;Valley of Flowers,30.73,79.61;Hemkund,30.70,79.62;Kedarkantha,31.02,78.17;Har Ki Dun,31.15,78.43;"
        + "Roopkund,30.26,79.73;Brahmatal,30.10,79.57;Kuari Pass,30.46,79.58;Tungnath (Chandrashila),30.49,79.22;Rupin Pass,31.35,78.15;Pindari Glacier,30.26,80.00;"
        + "Munsiyari,30.07,80.24;Adi Kailash (Om Parvat),30.32,80.64;Udaipur,24.59,73.71;Jodhpur,26.24,73.02;Jaisalmer,26.92,70.91;Mount Abu,24.59,72.71;Rann of Kutch,23.85,69.75;"
        + "Dwarka,22.24,68.97;Somnath (Gir),20.90,70.37;Lonavala,18.75,73.41;Mahabaleshwar,17.92,73.66;Harishchandragad,19.39,73.78;Rajmachi,18.83,73.40;"
        + "Kalsubai,19.60,73.71;Alibag,18.64,72.87;Ratnagiri,16.99,73.31;Aurangabad (Ellora),19.88,75.34;Shirdi,19.77,74.48;Hampi,15.34,76.46;Gokarna,14.55,74.32;"
        + "Coorg (Madikeri),12.42,75.74;Chikmagalur,13.32,75.77;Kudremukh,13.13,75.27;Kumara Parvatha,12.66,75.69;Ooty,11.41,76.69;Kodaikanal,10.24,77.49;"
        + "Munnar,10.09,77.06;Wayanad,11.69,76.13;Agasthyakoodam,8.62,77.25;Andaman (Port Blair),11.62,92.73;Havelock Island,11.97,92.99;Lakshadweep (Kavaratti),10.57,72.64;"
        + "Darjeeling,27.04,88.26;Sandakphu,27.11,88.00;Gangtok,27.33,88.61;Goechala (Yuksom),27.49,88.19;Shillong,25.58,91.89;Cherrapunji (Sohra),25.27,91.73;"
        + "Kaziranga,26.58,93.17;Tawang,27.59,91.87;Ziro,27.59,93.83;Kohima (Dzukou Valley),25.66,94.11;Imphal,24.82,93.94;Aizawl,23.73,92.72;Agartala,23.83,91.29;"
        + "Bodh Gaya,24.70,84.99;Sundarbans,21.95,88.90;Khajuraho,24.83,79.92;Kanha,22.33,80.61;Pachmarhi,22.47,78.43");

    private static Place[] parse(String s) {
        String[] rows = s.split(";"); Place[] out = new Place[rows.length];
        for (int i = 0; i < rows.length; i++) {
            String[] f = rows[i].split(","); out[i] = new Place(f[0], Double.parseDouble(f[1]), Double.parseDouble(f[2]));
        }
        return out;
    }
}
