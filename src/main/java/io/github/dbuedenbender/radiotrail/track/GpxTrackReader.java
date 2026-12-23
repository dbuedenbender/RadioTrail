package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * GPX 1.0 and 1.1 from any program. Elements count by their name, because some files declare no or a wrong namespace.
 * Only the {@link TrackExport#GPX_NAMESPACE extensions of this app} are evaluated, those of others are skipped.
 */
final class GpxTrackReader {

    private static final Set<String> VALUES = Set.of("ele", "time", "name", "desc", "src", "hdop", "vdop", "pdop",
            "speed", "course");
    private static final Set<String> OWN_VALUES = Set.of("accuracy", "speed", "heading", "distance",
            "altitudeReference", "altitudeAccuracy", "accessPoints", "rssi", "gdop", "tdop");
    /** Prefix of the own values in {@link #values}; no XML name contains this character. */
    private static final String OWN = "/";

    private static final Map<String, PositionSource> SOURCES =
            ImportedTrack.byLabel(PositionSource.values(), PositionSource::label);

    private final XMLStreamReader xml;
    private final ImportedTrack track;
    private final Deque<String> path = new ArrayDeque<>();
    private final StringBuilder text = new StringBuilder();
    private int segment;

    /** The point being read, null outside of one, and its depth in the document. */
    private String point;
    private int pointDepth;
    private double latitude;
    private double longitude;
    private final Map<String, String> values = new HashMap<>();

    /** Points of a route only count if the file has no track. */
    private final List<RoutePoint> route = new ArrayList<>();

    private record RoutePoint(int segment, Fix fix, double speedKmh) {
    }

    private GpxTrackReader(XMLStreamReader xml, ImportedTrack track) {
        this.xml = xml;
        this.track = track;
    }

    static void read(InputStream in, ImportedTrack track) throws IOException, XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        // The JDK counts escaped characters like &amp; as entities and would reject larger files because of them;
        // without a DTD no entity can expand, and the size of the file is limited anyway
        factory.setProperty("jdk.xml.maxGeneralEntitySizeLimit", 0);
        factory.setProperty("jdk.xml.totalEntitySizeLimit", 0);
        XMLStreamReader xml = factory.createXMLStreamReader(in);
        try {
            new GpxTrackReader(xml, track).read();
        } finally {
            xml.close();
        }
    }

    private void read() throws IOException, XMLStreamException {
        while (xml.hasNext()) {
            switch (xml.next()) {
                case XMLStreamConstants.DTD ->
                    throw new TrackImport.ImportException(I18n.t("import.error.dtd", track.name()));
                case XMLStreamConstants.START_ELEMENT -> start(xml.getLocalName());
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> characters();
                case XMLStreamConstants.END_ELEMENT -> end(xml.getLocalName());
                default -> { }
            }
        }
        if (!track.hasSamples()) {
            for (RoutePoint p : route) {
                track.add(p.segment(), p.fix(), Double.NaN, p.speedKmh(), -1, Double.NaN);
            }
        }
    }

    private void start(String element) throws IOException {
        if (path.isEmpty() && !element.equals("gpx")) {
            throw new TrackImport.ImportException(I18n.t("import.error.unknownFormat", track.name()));
        }
        String parent = path.peek();
        path.push(element);
        text.setLength(0);
        if (point != null) {
            return;
        }
        if (element.equals("trkseg") || element.equals("rte")) {
            segment++;
        } else if (element.equals("wpt") && "gpx".equals(parent) || element.equals("trkpt") && "trkseg".equals(parent)
                || element.equals("rtept") && "rte".equals(parent)) {
            point = element;
            pointDepth = path.size();
            latitude = ImportedTrack.number(xml.getAttributeValue(null, "lat"));
            longitude = ImportedTrack.number(xml.getAttributeValue(null, "lon"));
            values.clear();
        }
    }

    private void characters() {
        int free = ImportedTrack.MAX_TEXT_LENGTH - text.length();
        if (free > 0) {
            text.append(xml.getTextCharacters(), xml.getTextStart(), Math.min(free, xml.getTextLength()));
        }
    }

    private void end(String element) throws IOException {
        int depth = path.size();
        path.pop();
        if (point == null) {
            // GPX 1.1 has the time in <metadata>, 1.0 directly in <gpx>
            if (element.equals("time") && (depth == 2 || depth == 3 && "metadata".equals(path.peek()))) {
                track.fileTime(ImportedTrack.time(text.toString()));
            }
        } else if (depth == pointDepth) {
            addPoint();
            point = null;
        } else if (TrackExport.GPX_NAMESPACE.equals(xml.getNamespaceURI())) {
            if (OWN_VALUES.contains(element)) {
                values.putIfAbsent(OWN + element, text.toString());
            }
        } else if (depth == pointDepth + 1 && VALUES.contains(element)) {
            values.putIfAbsent(element, text.toString());
        }
    }

    private void addPoint() throws IOException {
        if (point.equals("wpt")) {
            String name = values.getOrDefault("name", "");
            track.addWaypoint(ImportedTrack.time(values.get("time")), latitude, longitude, nonNegative(OWN + "accuracy"),
                    ImportedTrack.note(name.isBlank() ? values.get("desc") : name));
            return;
        }
        // GPX 1.0 has the speed in m/s
        double speed = values.containsKey(OWN + "speed") ? nonNegative(OWN + "speed") : nonNegative("speed") * 3.6;
        if (point.equals("rtept")) {
            // One more than allowed, so that the track reports the excess if the route counts
            if (route.size() <= TrackImport.MAX_POINTS && ImportedTrack.validPosition(latitude, longitude)) {
                route.add(new RoutePoint(segment, fix(), speed));
            }
            return;
        }
        if (values.containsKey(OWN + "distance")) {
            track.speedKnown();
        }
        track.add(segment, fix(), nonNegative(OWN + "distance"), speed,
                ImportedTrack.count(values.get(OWN + "accessPoints")), ImportedTrack.number(values.get(OWN + "rssi")));
    }

    private Fix fix() {
        double altitude = ImportedTrack.number(values.get("ele"));
        String heading = values.getOrDefault(OWN + "heading", values.get("course"));
        return Fix.of(latitude, longitude, nonNegative(OWN + "accuracy"),
                altitude, nonNegative(OWN + "altitudeAccuracy"), ImportedTrack.time(values.get("time")),
                reference(altitude), Double.NaN, ImportedTrack.number(heading),
                SOURCES.get(values.getOrDefault("src", "").strip()), nonNegative("pdop"), nonNegative("hdop"),
                nonNegative("vdop"), nonNegative(OWN + "gdop"), nonNegative(OWN + "tdop"));
    }

    private AltitudeReference reference(double altitude) {
        String name = values.getOrDefault(OWN + "altitudeReference", "").strip();
        for (AltitudeReference reference : AltitudeReference.values()) {
            if (reference.name().equals(name)) {
                return reference;
            }
        }
        return Double.isNaN(altitude) ? null : AltitudeReference.UNSPECIFIED;
    }

    private double nonNegative(String value) {
        return ImportedTrack.nonNegative(values.get(value));
    }
}
