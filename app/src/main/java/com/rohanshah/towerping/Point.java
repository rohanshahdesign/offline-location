package com.rohanshah.towerping;

/** One GPS fix. Coordinates are degrees * 100000, about 1.1 m per step. */
public final class Point {
    public final long time; // unix seconds
    public final int lat, lon;

    public Point(long time, int lat, int lon) { this.time = time; this.lat = lat; this.lon = lon; }

    public static Point of(long time, double lat, double lon) {
        return new Point(time, (int) Math.round(lat * 1e5), (int) Math.round(lon * 1e5));
    }
    public double latDeg() { return lat / 1e5; }
    public double lonDeg() { return lon / 1e5; }
}
