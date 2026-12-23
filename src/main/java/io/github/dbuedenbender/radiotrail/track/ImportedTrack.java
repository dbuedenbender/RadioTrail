package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Function;

/** Collects the points of a file being read and completes what the file does not contain. */
final class ImportedTrack {

    /** Longer texts are cut off; no real note comes close to it. */
    static final int MAX_TEXT_LENGTH = 10_000;

    /** The speed over a longer gap would be an average that says nothing about the point. */
    private static final double MAX_SPEED_GAP_S = 120.0;
    /** Faster than an airliner: a jump of the position. */
    private static final double MAX_SPEED_KMH = 1500.0;
    /** Times outside are errors and count as missing. */
    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("2200-01-01T00:00:00Z");

    /** {@code sample.receivedAt()} is null until the track is complete; distance and speed are NaN if missing. */
    private record Point(int segment, Sample sample) {
    }

    private final String name;
    private final int maxPoints;
    private final List<Point> points = new ArrayList<>();
    private final List<Waypoint> waypoints = new ArrayList<>();
    private Instant fileTime;
    private boolean speedKnown;

    ImportedTrack(String name, int maxPoints) {
        this.name = name;
        this.maxPoints = maxPoints;
    }

    String name() {
        return name;
    }

    boolean hasSamples() {
        return !points.isEmpty();
    }

    /** Time of the whole file according to its metadata; null is ignored. */
    void fileTime(Instant time) {
        if (time != null) {
            fileTime = time;
        }
    }

    /** The file states the speed, so that an empty value means unknown and is not calculated. */
    void speedKnown() {
        speedKnown = true;
    }

    /** @param segment points of different segments are not connected with each other */
    void add(int segment, Fix fix, double distanceMeters, double speedKmh, int accessPoints, double rssi)
            throws IOException {
        if (validPosition(fix.latitude(), fix.longitude())) {
            checkLimit();
            speedKnown |= !Double.isNaN(speedKmh);
            points.add(new Point(segment, new Sample(null, fix, distanceMeters, speedKmh, accessPoints, rssi)));
        }
    }

    /** @param time null if unknown */
    void addWaypoint(Instant time, double latitude, double longitude, double accuracy, String note) throws IOException {
        if (validPosition(latitude, longitude)) {
            checkLimit();
            waypoints.add(new Waypoint(time, latitude, longitude, accuracy, note));
        }
    }

    private void checkLimit() throws IOException {
        if (points.size() + waypoints.size() >= maxPoints) {
            throw new TrackImport.ImportException(I18n.t("import.error.tooManyPoints", name, maxPoints));
        }
    }

    static boolean validPosition(double latitude, double longitude) {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    /** @param modified time for points without one if the file does not contain any time */
    Recording toRecording(Instant modified) throws IOException {
        if (points.isEmpty() && waypoints.isEmpty()) {
            throw new TrackImport.ImportException(I18n.t("import.error.noPositions", name));
        }
        Instant fallback = fileTime != null ? fileTime : modified;
        List<Point> timed = withTimes(fallback);
        Instant start = timed.isEmpty() ? fallback : timed.getFirst().sample().time();
        List<Waypoint> marked = waypoints.stream()
                .map(p -> p.time() != null ? p
                        : new Waypoint(start, p.latitude(), p.longitude(), p.accuracyMeters(), p.note(), false))
                .sorted(Comparator.comparing(Waypoint::time))
                .toList();
        return new Recording(name, withDistanceAndSpeed(timed), marked);
    }

    /** Oldest first; points with the same time stay in the order of the file. */
    private List<Point> withTimes(Instant fallback) {
        Instant last = points.stream().map(p -> p.sample().fix().timestamp()).filter(Objects::nonNull)
                .findFirst().orElse(fallback);
        List<Point> timed = new ArrayList<>(points.size());
        for (Point p : points) {
            Sample s = p.sample();
            if (s.fix().timestamp() != null) {
                last = s.fix().timestamp();
            }
            timed.add(new Point(p.segment(), new Sample(last, s.fix(), s.distanceMeters(), s.speedKmh(),
                    s.wifiAccessPoints(), s.wifiRssi(), s.fix().timestamp() != null)));
        }
        timed.sort(Comparator.comparing(p -> p.sample().time()));
        return timed;
    }

    private List<Sample> withDistanceAndSpeed(List<Point> timed) {
        // per segment, because the times of several tracks in one file can overlap
        Map<Integer, Fix> lastOfSegment = new HashMap<>();
        List<Sample> samples = new ArrayList<>(timed.size());
        double total = 0;
        for (Point p : timed) {
            Sample s = p.sample();
            Fix previous = lastOfSegment.put(p.segment(), s.fix());
            double step = previous == null ? 0 : TrackCalculator.distance(previous.latitude(), previous.longitude(),
                    s.fix().latitude(), s.fix().longitude());
            total = Double.isNaN(s.distanceMeters()) ? total + step : s.distanceMeters();
            double speed = speedKnown || previous == null ? s.speedKmh() : speedKmh(previous, s.fix(), step);
            samples.add(new Sample(s.receivedAt(), s.fix(), total, speed, s.wifiAccessPoints(), s.wifiRssi(),
                    s.timeKnown()));
        }
        return samples;
    }

    private static double speedKmh(Fix from, Fix to, double meters) {
        if (from.timestamp() == null || to.timestamp() == null) {
            return Double.NaN;
        }
        double seconds = Duration.between(from.timestamp(), to.timestamp()).toMillis() / 1e3;
        double kmh = meters / seconds * 3.6;
        return seconds > 0 && seconds <= MAX_SPEED_GAP_S && kmh <= MAX_SPEED_KMH ? kmh : Double.NaN;
    }

    /** Number with decimal point or comma and any digits (the export uses those of the region); NaN if there is none. */
    static double number(String text) {
        if (text == null || text.isBlank()) {
            return Double.NaN;
        }
        StringBuilder ascii = new StringBuilder(text.length());
        for (char c : text.strip().toCharArray()) {
            int digit = Character.digit(c, 10);
            ascii.append(digit >= 0 ? (char) ('0' + digit) : c == ',' || c == '\u066B' ? '.' : c);
        }
        try {
            double value = Double.parseDouble(ascii.toString());
            return Double.isFinite(value) ? value : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Like {@link #number}, for quantities that cannot be negative. */
    static double nonNegative(String text) {
        double value = number(text);
        return value >= 0 ? value : Double.NaN;
    }

    /** Number of access points, -1 if unknown. */
    static int count(String text) {
        double value = number(text);
        return value >= 0 && value <= Integer.MAX_VALUE ? (int) value : -1;
    }

    /** ISO 8601, without a zone as UTC; null if missing or implausible. */
    static Instant time(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            TemporalAccessor parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(text.strip(),
                    OffsetDateTime::from, LocalDateTime::from);
            Instant time = parsed instanceof OffsetDateTime zoned ? zoned.toInstant()
                    : LocalDateTime.from(parsed).toInstant(ZoneOffset.UTC);
            return time.isBefore(EARLIEST) || time.isAfter(LATEST) ? null : time;
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** The exports give a waypoint without a note a name in the UI language; it becomes an empty note again. */
    static String note(String text) {
        String note = text == null ? "" : Csv.withoutControlCharacters(text).strip();
        return bundles().stream().anyMatch(b -> b.getString("waypoint.unnamed").equals(note)) ? "" : note;
    }

    /** The values of an enumeration by their label in every UI language. */
    static <E extends Enum<E>> Map<String, E> byLabel(E[] values, Function<E, Text> label) {
        Map<String, E> result = new HashMap<>();
        for (ResourceBundle bundle : bundles()) {
            for (E value : values) {
                result.put(bundle.getString(label.apply(value).key()), value);
            }
        }
        return result;
    }

    /** The texts of all UI languages: a file can come from an app that was set to another one. */
    static List<ResourceBundle> bundles() {
        return I18n.SUPPORTED.stream().map(ImportedTrack::bundle).toList();
    }

    private static ResourceBundle bundle(Locale locale) {
        return ResourceBundle.getBundle(I18n.class.getPackageName() + ".messages", locale);
    }
}
