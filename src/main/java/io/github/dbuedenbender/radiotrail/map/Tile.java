package io.github.dbuedenbender.radiotrail.map;

/** Map tile in the Web Mercator scheme (z/x/y as in OpenStreetMap). */
public record Tile(int z, int x, int y) {

    public static final int MAX_ZOOM = 19;

    public Tile {
        if (z < 0 || z > MAX_ZOOM) {
            throw new IllegalArgumentException("zoom out of range: " + z);
        }
        int size = 1 << z;
        if (x < 0 || x >= size || y < 0 || y >= size) {
            throw new IllegalArgumentException("tile out of range: " + z + "/" + x + "/" + y);
        }
    }

    /**
     * Parses "/tiles/z/x/y" (optionally with a file extension). Returns {@code null} for an invalid path
     * so that the server can respond with 400 instead of throwing an exception.
     */
    public static Tile parse(String path) {
        if (path == null) {
            return null;
        }
        String[] parts = path.split("/");
        if (parts.length != 5 || !parts[0].isEmpty() || !parts[1].equals("tiles")) {
            return null;
        }
        String last = parts[4];
        int dot = last.indexOf('.');
        if (dot >= 0) {
            last = last.substring(0, dot);
        }
        try {
            return new Tile(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(last));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public String toString() {
        return z + "/" + x + "/" + y;
    }
}
