package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

/** Reverse of {@link TrackExport#writeCsv}, for every UI language and regional format. */
final class CsvTrackReader {

    /** Same order as {@code csv.samples.header}. */
    enum Column {
        TIME, LOCAL_TIME, LATITUDE, LONGITUDE, ACCURACY, ALTITUDE, ALTITUDE_REFERENCE, ALTITUDE_ACCURACY, SOURCE,
        PDOP, HDOP, VDOP, SPEED, HEADING, DISTANCE, ACCESS_POINTS, RSSI, GDOP, TDOP, WAYPOINT
    }

    private static final Map<String, AltitudeReference> REFERENCES =
            ImportedTrack.byLabel(AltitudeReference.values(), AltitudeReference::label);
    private static final Map<String, PositionSource> SOURCES =
            ImportedTrack.byLabel(PositionSource.values(), PositionSource::label);

    private final ImportedTrack track;
    private final Map<Column, Integer> index = new EnumMap<>(Column.class);
    private List<String> row = List.of();

    private CsvTrackReader(ImportedTrack track) {
        this.track = track;
    }

    static void read(InputStream in, ImportedTrack track) throws IOException {
        // The reader replaces malformed bytes instead of failing: a crash can cut a character in half
        new CsvTrackReader(track).read(new Rows(new InputStreamReader(in, StandardCharsets.UTF_8)));
    }

    private void read(Rows rows) throws IOException {
        List<String> header = rows.next();
        mapColumns(header);
        if (!index.containsKey(Column.TIME) || !index.containsKey(Column.LATITUDE)
                || !index.containsKey(Column.LONGITUDE)) {
            throw new TrackImport.ImportException(I18n.t("import.error.unknownFormat", track.name()));
        }
        if (index.containsKey(Column.SPEED)) {
            track.speedKnown();
        }
        for (row = rows.next(); !row.isEmpty(); row = rows.next()) {
            if (!rows.terminated() && isTruncated(header.size())) {
                return;
            }
            addRow();
        }
    }

    /** Files of older versions have fewer columns, therefore the titles count and not the positions. */
    private void mapColumns(List<String> header) {
        Map<String, Column> titles = new HashMap<>();
        for (ResourceBundle bundle : ImportedTrack.bundles()) {
            String[] names = bundle.getString("csv.samples.header").split(";");
            for (Column column : Column.values()) {
                titles.put(names[column.ordinal()], column);
            }
        }
        for (int i = 0; i < header.size(); i++) {
            Column column = titles.get(header.get(i).strip());
            if (column != null) {
                index.putIfAbsent(column, i);
            }
        }
    }

    /**
     * The app was interrupted while writing the last row, so its last number may be cut off. A row that ends exactly
     * before the note of a waypoint has all columns, but unlike a sample no distance.
     */
    private boolean isTruncated(int columns) {
        return row.size() < columns
                || index.containsKey(Column.WAYPOINT) && text(Column.WAYPOINT).isEmpty() && get(Column.DISTANCE).isEmpty();
    }

    private void addRow() throws IOException {
        String waypoint = text(Column.WAYPOINT);
        if (!waypoint.isEmpty()) {
            track.addWaypoint(ImportedTrack.time(get(Column.TIME)), number(Column.LATITUDE), number(Column.LONGITUDE),
                    nonNegative(Column.ACCURACY), ImportedTrack.note(waypoint));
            return;
        }
        Fix fix = Fix.of(number(Column.LATITUDE), number(Column.LONGITUDE), nonNegative(Column.ACCURACY),
                number(Column.ALTITUDE), nonNegative(Column.ALTITUDE_ACCURACY), ImportedTrack.time(get(Column.TIME)),
                REFERENCES.get(text(Column.ALTITUDE_REFERENCE)), Double.NaN, number(Column.HEADING),
                SOURCES.get(text(Column.SOURCE)), nonNegative(Column.PDOP), nonNegative(Column.HDOP),
                nonNegative(Column.VDOP), nonNegative(Column.GDOP), nonNegative(Column.TDOP));
        track.add(0, fix, nonNegative(Column.DISTANCE), nonNegative(Column.SPEED),
                ImportedTrack.count(get(Column.ACCESS_POINTS)), number(Column.RSSI));
    }

    private String get(Column column) {
        int i = index.getOrDefault(column, Integer.MAX_VALUE);
        return i < row.size() ? row.get(i) : "";
    }

    private String text(Column column) {
        return Csv.original(get(column)).strip();
    }

    private double number(Column column) {
        return ImportedTrack.number(get(column));
    }

    private double nonNegative(Column column) {
        return ImportedTrack.nonNegative(get(column));
    }

    /** Splits the text into rows and fields; line breaks and separators in quotes belong to the field. */
    static final class Rows {

        /** Far more than the export writes; protects the memory against a file that is no table. */
        private static final int MAX_FIELDS = 100;

        private final PushbackReader in;
        /** 0 until the end of the first title: no title contains one of the two separators. */
        private char separator;
        private boolean terminated;

        Rows(Reader in) throws IOException {
            this.in = new PushbackReader(in);
            followedBy('\uFEFF');
        }

        /** Whether the last row ended with a line break and not with the end of the file. */
        boolean terminated() {
            return terminated;
        }

        /** Fields of the next row, a blank line has one; empty at the end of the file. */
        List<String> next() throws IOException {
            List<String> fields = new ArrayList<>();
            int c = in.read();
            if (c < 0) {
                return fields;
            }
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            boolean atStart = true;
            for (; c >= 0 && (quoted || c != '\n' && c != '\r'); c = in.read()) {
                if (!quoted && isSeparator(c)) {
                    add(fields, field);
                    atStart = true;
                    continue;
                }
                if (c == '"' && atStart) {
                    quoted = true;
                } else if (c == '"' && quoted && !followedBy('"')) {
                    quoted = false;
                } else if (field.length() < ImportedTrack.MAX_TEXT_LENGTH) {
                    field.append((char) c);
                }
                atStart = false;
            }
            terminated = c >= 0;
            if (c == '\r') {
                followedBy('\n');
            }
            add(fields, field);
            return fields;
        }

        private boolean isSeparator(int c) {
            if (separator == 0 && (c == ';' || c == ',')) {
                separator = (char) c;
            }
            return separator != 0 && c == separator;
        }

        /** Consumes the next character if it is the given one. */
        private boolean followedBy(char expected) throws IOException {
            int c = in.read();
            if (c != expected && c >= 0) {
                in.unread(c);
            }
            return c == expected;
        }

        private static void add(List<String> fields, StringBuilder field) {
            if (fields.size() < MAX_FIELDS) {
                fields.add(field.toString());
            }
            field.setLength(0);
        }
    }
}
