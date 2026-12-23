package io.github.dbuedenbender.radiotrail.admin;

import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * Backs up the measurement data (samples, waypoints, Bluetooth and cellular sightings) so that they survive a
 * restart with admin rights. The file is stored in the user's temp folder and is deleted after it has been read.
 *
 * <p>The backup uses a small versioned binary format instead of Java serialization: the file starts with a
 * magic number and {@link #FORMAT_VERSION}, and all values are written explicitly. A future format change can
 * therefore be recognized and migrated without depending on Java class descriptors or serialVersionUIDs.
 */
public final class SessionStore {

    /** Contents of the backup. */
    public record Session(List<Sample> samples, List<Sighting> bleSightings, List<Sighting> cellSightings,
            List<Waypoint> waypoints) {
        public Session {
            samples = List.copyOf(samples);
            bleSightings = List.copyOf(bleSightings);
            cellSightings = List.copyOf(cellSightings);
            waypoints = List.copyOf(waypoints);
        }
    }

    /** Magic number at the start of every backup ("RTSS"). */
    private static final int MAGIC = 0x52545353;
    /** Incremented whenever the binary layout changes. */
    static final int FORMAT_VERSION = 2;
    private static final long MAX_BYTES = 50L * 1024 * 1024;
    /** Far above the real maximums (7200 samples, 2000 sightings each, 1000 waypoints); prevents huge allocations. */
    static final int MAX_ARRAY_LENGTH = 100_000;
    private static final int MAX_STRING_BYTES = 1024 * 1024;
    private static final int MAX_TEXT_ARGS = 1_000;
    private static final int MAX_TEXT_DEPTH = 20;

    private static final byte ARG_NULL = 0;
    private static final byte ARG_STRING = 1;
    private static final byte ARG_INTEGER = 2;
    private static final byte ARG_LONG = 3;
    private static final byte ARG_DOUBLE = 4;
    private static final byte ARG_FLOAT = 5;
    private static final byte ARG_BOOLEAN = 6;
    private static final byte ARG_SHORT = 7;
    private static final byte ARG_BYTE = 8;
    private static final byte ARG_CHAR = 9;
    private static final byte ARG_TEXT = 10;
    private static final byte ARG_INSTANT = 11;

    private final GeoPositionService position;
    private final BluetoothService bluetooth;
    private final CellularService cellular;

    public SessionStore(GeoPositionService position, BluetoothService bluetooth, CellularService cellular) {
        this.position = position;
        this.bluetooth = bluetooth;
        this.cellular = cellular;
    }

    /** Writes the current state to a temp file. */
    public Path save() throws IOException {
        Session session = new Session(new ArrayList<>(position.history()), new ArrayList<>(bluetooth.sightings().all()),
                new ArrayList<>(cellular.sightings().all()), position.waypoints());
        Path file = Files.createTempFile("radiotrail-session-", ".bin");
        try (OutputStream out = Files.newOutputStream(file);
                DataOutputStream data = new DataOutputStream(new BufferedOutputStream(out))) {
            writeSession(data, session);
        } catch (IOException | RuntimeException e) {
            // contains positions, so do not leave a partial backup behind
            Files.deleteIfExists(file);
            throw e;
        }
        return file;
    }

    /**
     * Reads a backup, restores it into the services and deletes the file. The file lies in the user's
     * temp folder, so any process of the user could swap it while the UAC prompt is open: it is only
     * read if its SHA-256 matches the hash the original instance passed on the (unforgeable) command line.
     */
    public int restore(Path file, String expectedSha256) throws IOException {
        Session session;
        try {
            byte[] data = readLimited(file);
            if (expectedSha256 == null || !MessageDigest.isEqual(
                    HexFormat.of().parseHex(expectedSha256.toLowerCase()), sha256(data))) {
                throw new IOException("Backup was modified: " + file);
            }
            session = read(data);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid backup checksum", e);
        } finally {
            // do not leave even an unreadable backup in the temp folder
            Files.deleteIfExists(file);
        }
        position.restore(session.samples(), session.waypoints());
        bluetooth.restoreSightings(session.bleSightings());
        cellular.restoreSightings(session.cellSightings());
        return session.samples().size();
    }

    /** Hex SHA-256 of a backup file, passed to the elevated instance together with its path. */
    public static String sha256(Path file) throws IOException {
        return HexFormat.of().formatHex(sha256(readLimited(file)));
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] readLimited(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) {
            throw new IOException("Backup too large: " + file);
        }
        return Files.readAllBytes(file);
    }

    /** Writes a session in the versioned backup format (also used by tests). */
    static void write(Session session, Path file) throws IOException {
        try (OutputStream out = Files.newOutputStream(file);
                DataOutputStream data = new DataOutputStream(new BufferedOutputStream(out))) {
            writeSession(data, session);
        }
    }

    static Session read(Path file) throws IOException {
        return read(readLimited(file));
    }

    private static Session read(byte[] data) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            Session session = readSession(in);
            if (in.read() != -1) {
                throw new IOException("Trailing data in backup");
            }
            return session;
        } catch (EOFException e) {
            throw new IOException("Truncated backup", e);
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            // e.g. an invalid enum name or date; never expose a corrupted file as a valid session
            throw new IOException("Invalid backup", e);
        }
    }

    private static void writeSession(DataOutputStream out, Session session) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(FORMAT_VERSION);
        writeList(out, session.samples(), SessionStore::writeSample);
        writeList(out, session.bleSightings(), SessionStore::writeSighting);
        writeList(out, session.cellSightings(), SessionStore::writeSighting);
        writeList(out, session.waypoints(), SessionStore::writeWaypoint);
    }

    private static Session readSession(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) {
            throw new IOException("Not a RadioTrail backup");
        }
        int version = in.readInt();
        if (version != FORMAT_VERSION) {
            throw new IOException("Unsupported backup version: " + version);
        }
        List<Sample> samples = readList(in, SessionStore::readSample);
        List<Sighting> bleSightings = readList(in, SessionStore::readSighting);
        List<Sighting> cellSightings = readList(in, SessionStore::readSighting);
        List<Waypoint> waypoints = readList(in, SessionStore::readWaypoint);
        return new Session(samples, bleSightings, cellSightings, waypoints);
    }

    @FunctionalInterface
    private interface ElementWriter<T> {
        void write(DataOutputStream out, T value) throws IOException;
    }

    @FunctionalInterface
    private interface ElementReader<T> {
        T read(DataInputStream in) throws IOException;
    }

    private static <T> void writeList(DataOutputStream out, List<T> values, ElementWriter<T> writer)
            throws IOException {
        if (values == null) {
            throw new IOException("Missing list in backup");
        }
        if (values.size() > MAX_ARRAY_LENGTH) {
            throw new IOException("Too many entries in backup: " + values.size());
        }
        out.writeInt(values.size());
        for (T value : values) {
            if (value == null) {
                throw new IOException("Missing entry in backup");
            }
            writer.write(out, value);
        }
    }

    private static <T> List<T> readList(DataInputStream in, ElementReader<T> reader) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > MAX_ARRAY_LENGTH) {
            throw new IOException("Invalid entry count: " + count);
        }
        List<T> values = new ArrayList<>(Math.min(count, 1024));
        for (int i = 0; i < count; i++) {
            values.add(reader.read(in));
        }
        return values;
    }

    private static void writeSample(DataOutputStream out, Sample sample) throws IOException {
        writeInstant(out, sample.receivedAt());
        writeFix(out, sample.fix());
        out.writeDouble(sample.distanceMeters());
        out.writeDouble(sample.speedKmh());
        out.writeInt(sample.wifiAccessPoints());
        out.writeDouble(sample.wifiRssi());
    }

    private static Sample readSample(DataInputStream in) throws IOException {
        Instant receivedAt = readInstant(in);
        Fix fix = readFix(in);
        return new Sample(receivedAt, fix, in.readDouble(), in.readDouble(), in.readInt(), in.readDouble());
    }

    private static void writeFix(DataOutputStream out, Fix fix) throws IOException {
        if (fix == null) {
            throw new IOException("Missing position in backup");
        }
        out.writeDouble(fix.latitude());
        out.writeDouble(fix.longitude());
        out.writeDouble(fix.errorRadiusMeters());
        out.writeDouble(fix.altitude());
        out.writeDouble(fix.altitudeErrorMeters());
        writeNullableInstant(out, fix.timestamp());
        writeNullableEnum(out, fix.altitudeReference());
        out.writeDouble(fix.speedMps());
        out.writeDouble(fix.headingDegrees());
        writeNullableEnum(out, fix.positionSource());
        out.writeDouble(fix.pdop());
        out.writeDouble(fix.hdop());
        out.writeDouble(fix.vdop());
        out.writeDouble(fix.gdop());
        out.writeDouble(fix.tdop());
    }

    private static Fix readFix(DataInputStream in) throws IOException {
        double latitude = in.readDouble();
        double longitude = in.readDouble();
        double errorRadiusMeters = in.readDouble();
        double altitude = in.readDouble();
        double altitudeErrorMeters = in.readDouble();
        Instant timestamp = readNullableInstant(in);
        AltitudeReference altitudeReference = readNullableEnum(in, AltitudeReference.class);
        double speedMps = in.readDouble();
        double headingDegrees = in.readDouble();
        PositionSource positionSource = readNullableEnum(in, PositionSource.class);
        double pdop = in.readDouble();
        double hdop = in.readDouble();
        double vdop = in.readDouble();
        double gdop = in.readDouble();
        double tdop = in.readDouble();
        return Fix.of(latitude, longitude, errorRadiusMeters, altitude, altitudeErrorMeters, timestamp,
                altitudeReference, speedMps, headingDegrees, positionSource, pdop, hdop, vdop, gdop, tdop);
    }

    private static void writeSighting(DataOutputStream out, Sighting sighting) throws IOException {
        writeString(out, sighting.key());
        writeText(out, sighting.label());
        writeText(out, sighting.kind());
        out.writeBoolean(sighting.flagged());
        out.writeDouble(sighting.bestSignal());
        out.writeDouble(sighting.latitude());
        out.writeDouble(sighting.longitude());
        out.writeDouble(sighting.accuracyMeters());
        writeInstant(out, sighting.bestTime());
        writeInstant(out, sighting.firstSeen());
        writeInstant(out, sighting.lastSeen());
    }

    private static Sighting readSighting(DataInputStream in) throws IOException {
        return new Sighting(readString(in), readText(in), readText(in), in.readBoolean(), in.readDouble(),
                in.readDouble(), in.readDouble(), in.readDouble(), readInstant(in), readInstant(in), readInstant(in));
    }

    private static void writeWaypoint(DataOutputStream out, Waypoint waypoint) throws IOException {
        writeInstant(out, waypoint.time());
        out.writeDouble(waypoint.latitude());
        out.writeDouble(waypoint.longitude());
        out.writeDouble(waypoint.accuracyMeters());
        writeString(out, waypoint.note());
    }

    private static Waypoint readWaypoint(DataInputStream in) throws IOException {
        return new Waypoint(readInstant(in), in.readDouble(), in.readDouble(), in.readDouble(), readString(in));
    }

    private static void writeInstant(DataOutputStream out, Instant value) throws IOException {
        if (value == null) {
            throw new IOException("Missing timestamp in backup");
        }
        out.writeLong(value.getEpochSecond());
        out.writeInt(value.getNano());
    }

    private static Instant readInstant(DataInputStream in) throws IOException {
        long seconds = in.readLong();
        int nanos = in.readInt();
        if (nanos < 0 || nanos > 999_999_999) {
            throw new IOException("Invalid timestamp in backup");
        }
        return Instant.ofEpochSecond(seconds, nanos);
    }

    private static void writeNullableInstant(DataOutputStream out, Instant value) throws IOException {
        out.writeBoolean(value != null);
        if (value != null) {
            writeInstant(out, value);
        }
    }

    private static Instant readNullableInstant(DataInputStream in) throws IOException {
        return in.readBoolean() ? readInstant(in) : null;
    }

    private static <E extends Enum<E>> void writeNullableEnum(DataOutputStream out, E value) throws IOException {
        out.writeBoolean(value != null);
        if (value != null) {
            writeString(out, value.name());
        }
    }

    private static <E extends Enum<E>> E readNullableEnum(DataInputStream in, Class<E> type) throws IOException {
        if (!in.readBoolean()) {
            return null;
        }
        String name = readString(in);
        if (name == null) {
            throw new IOException("Missing enum name in backup");
        }
        return Enum.valueOf(type, name);
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        if (value == null) {
            out.writeInt(-1);
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            throw new IOException("String too long in backup");
        }
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length == -1) {
            return null;
        }
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw new IOException("Invalid string length in backup: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void writeText(DataOutputStream out, Text value) throws IOException {
        writeText(out, value, 0);
    }

    private static void writeText(DataOutputStream out, Text value, int depth) throws IOException {
        if (value == null) {
            out.writeBoolean(false);
            return;
        }
        if (depth > MAX_TEXT_DEPTH) {
            throw new IOException("Text nested too deeply in backup");
        }
        if (value.kind() == null) {
            throw new IOException("Missing text kind in backup");
        }
        out.writeBoolean(true);
        writeNullableEnum(out, value.kind());
        writeString(out, value.key());
        List<Serializable> args = value.args();
        if (args == null || args.size() > MAX_TEXT_ARGS) {
            throw new IOException("Invalid text arguments in backup");
        }
        out.writeInt(args.size());
        for (Serializable arg : args) {
            writeTextArg(out, arg, depth);
        }
    }

    private static Text readText(DataInputStream in) throws IOException {
        if (!in.readBoolean()) {
            return null;
        }
        return readTextBody(in, 0);
    }

    private static Text readTextBody(DataInputStream in, int depth) throws IOException {
        if (depth > MAX_TEXT_DEPTH) {
            throw new IOException("Text nested too deeply in backup");
        }
        Text.Kind kind = readNullableEnum(in, Text.Kind.class);
        if (kind == null) {
            throw new IOException("Missing text kind in backup");
        }
        String key = readString(in);
        int count = in.readInt();
        if (count < 0 || count > MAX_TEXT_ARGS) {
            throw new IOException("Invalid text argument count in backup: " + count);
        }
        List<Serializable> args = new ArrayList<>(Math.min(count, 16));
        for (int i = 0; i < count; i++) {
            args.add(readTextArg(in, depth));
        }
        return new Text(kind, key, args);
    }

    private static void writeTextArg(DataOutputStream out, Serializable arg, int depth) throws IOException {
        if (arg == null) {
            out.writeByte(ARG_NULL);
        } else if (arg instanceof String s) {
            out.writeByte(ARG_STRING);
            writeString(out, s);
        } else if (arg instanceof Integer i) {
            out.writeByte(ARG_INTEGER);
            out.writeInt(i);
        } else if (arg instanceof Long l) {
            out.writeByte(ARG_LONG);
            out.writeLong(l);
        } else if (arg instanceof Double d) {
            out.writeByte(ARG_DOUBLE);
            out.writeDouble(d);
        } else if (arg instanceof Float f) {
            out.writeByte(ARG_FLOAT);
            out.writeFloat(f);
        } else if (arg instanceof Boolean b) {
            out.writeByte(ARG_BOOLEAN);
            out.writeBoolean(b);
        } else if (arg instanceof Short s) {
            out.writeByte(ARG_SHORT);
            out.writeShort(s);
        } else if (arg instanceof Byte b) {
            out.writeByte(ARG_BYTE);
            out.writeByte(b);
        } else if (arg instanceof Character c) {
            out.writeByte(ARG_CHAR);
            out.writeChar(c);
        } else if (arg instanceof Text t) {
            out.writeByte(ARG_TEXT);
            writeText(out, t, depth + 1);
        } else if (arg instanceof Instant instant) {
            out.writeByte(ARG_INSTANT);
            writeInstant(out, instant);
        } else {
            throw new IOException("Unsupported text argument in backup: " + arg.getClass().getName());
        }
    }

    private static Serializable readTextArg(DataInputStream in, int depth) throws IOException {
        byte tag = in.readByte();
        return switch (tag) {
            case ARG_NULL -> throw new IOException("Null text argument in backup");
            case ARG_STRING -> readString(in);
            case ARG_INTEGER -> in.readInt();
            case ARG_LONG -> in.readLong();
            case ARG_DOUBLE -> in.readDouble();
            case ARG_FLOAT -> in.readFloat();
            case ARG_BOOLEAN -> in.readBoolean();
            case ARG_SHORT -> in.readShort();
            case ARG_BYTE -> in.readByte();
            case ARG_CHAR -> in.readChar();
            case ARG_TEXT -> readNestedText(in, depth);
            case ARG_INSTANT -> readInstant(in);
            default -> throw new IOException("Unknown text argument type in backup: " + tag);
        };
    }

    private static Text readNestedText(DataInputStream in, int depth) throws IOException {
        if (!in.readBoolean()) {
            return null;
        }
        return readTextBody(in, depth + 1);
    }
}
