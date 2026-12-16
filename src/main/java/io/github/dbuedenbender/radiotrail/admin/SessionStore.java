package io.github.dbuedenbender.radiotrail.admin;

import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Backs up the measurement data (samples, Bluetooth and cellular sightings) so that they survive a restart
 * with admin rights. The file is stored in the user's temp folder and is deleted after it has been read.
 */
public final class SessionStore {

    /** Contents of the backup. */
    public record Session(List<Sample> samples, List<Sighting> bleSightings, List<Sighting> cellSightings)
            implements Serializable {
    }

    /**
     * Only these classes may be created while reading. The new instance runs with admin rights,
     * so do not create arbitrary objects from a file.
     */
    private static final Set<String> ALLOWED = Set.of(
            Session.class.getName(), Sample.class.getName(), Sighting.class.getName(),
            "io.github.dbuedenbender.radiotrail.location.Fix", "io.github.dbuedenbender.radiotrail.location.PositionSource",
            "io.github.dbuedenbender.radiotrail.i18n.Text", "io.github.dbuedenbender.radiotrail.i18n.Text$Kind",
            "java.lang.Integer", "java.lang.Long",
            "io.github.dbuedenbender.radiotrail.location.AltitudeReference",
            "java.time.Instant", "java.time.Ser", "java.lang.Enum", "java.lang.Number", "java.lang.Double",
            "java.util.ArrayList", "java.util.ImmutableCollections$ListN", "java.util.ImmutableCollections$List12",
            "java.util.CollSer", "java.lang.Object");
    private static final long MAX_BYTES = 50L * 1024 * 1024;
    /** Far above the real maximums (7200 samples, 2000 sightings each); prevents huge arrays. */
    static final int MAX_ARRAY_LENGTH = 100_000;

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
                new ArrayList<>(cellular.sightings().all()));
        Path file = Files.createTempFile("radiotrail-session-", ".bin");
        try (OutputStream out = Files.newOutputStream(file); ObjectOutputStream oos = new ObjectOutputStream(out)) {
            oos.writeObject(session);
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
        position.restore(session.samples());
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

    static Session read(Path file) throws IOException {
        return read(readLimited(file));
    }

    private static Session read(byte[] data) throws IOException {
        try (InputStream in = new ByteArrayInputStream(data); ObjectInputStream ois = new ObjectInputStream(in)) {
            ois.setObjectInputFilter(SessionStore::check);
            Object o = ois.readObject();
            if (!(o instanceof Session session)) {
                throw new IOException("Not a RadioTrail backup");
            }
            return session;
        } catch (ClassNotFoundException e) {
            throw new IOException(e);
        }
    }

    private static ObjectInputFilter.Status check(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > 20 || info.references() > 2_000_000 || info.arrayLength() > MAX_ARRAY_LENGTH) {
            return ObjectInputFilter.Status.REJECTED;
        }
        Class<?> type = info.serialClass();
        if (type == null) {
            return ObjectInputFilter.Status.UNDECIDED;
        }
        while (type.isArray()) {
            type = type.getComponentType();
        }
        return type.isPrimitive() || ALLOWED.contains(type.getName())
                ? ObjectInputFilter.Status.ALLOWED : ObjectInputFilter.Status.REJECTED;
    }
}
