package io.github.dbuedenbender.radiotrail.export;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** GPX 1.1: envelope, waypoints and escaping. */
public final class Gpx {

    /** A waypoint; element order according to the GPX schema: time, name, desc, type. */
    public record Waypoint(double latitude, double longitude, Instant time, String name, String description,
            String type) {
    }

    public static final String HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<gpx version=\"1.1\" creator=\"RadioTrail\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n";
    public static final String FOOTER = "</gpx>\n";

    private Gpx() {
    }

    public static void writeWaypoints(Path file, List<Waypoint> waypoints) throws IOException {
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(HEADER);
            for (Waypoint p : waypoints) {
                w.write(String.format(Locale.ROOT, "  <wpt lat=\"%.8f\" lon=\"%.8f\">", p.latitude(), p.longitude()));
                w.write("<time>" + p.time() + "</time>");
                w.write("<name>" + xml(p.name()) + "</name>");
                w.write("<desc>" + xml(p.description()) + "</desc>");
                w.write("<type>" + xml(p.type()) + "</type>");
                w.write("</wpt>\n");
            }
            w.write(FOOTER);
        }
    }

    /** Escaping for text in XML; characters not allowed by XML 1.0 (control characters from radio names) are dropped. */
    public static String xml(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(c -> {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                default -> {
                    if (allowedInXml(c)) {
                        out.appendCodePoint(c);
                    }
                }
            }
        });
        return out.toString();
    }

    private static boolean allowedInXml(int c) {
        return c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD)
                || (c >= 0x10000 && c <= 0x10FFFF);
    }
}
