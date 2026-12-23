package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import javax.xml.stream.XMLStreamException;

/**
 * Reads measurements from GPX and CSV files. CSV means files written by {@link TrackExport#writeCsv}, in any UI
 * language and regional format; GPX may come from any program. The content decides about the format, not the name.
 *
 * <p>What other programs leave out stays unknown (NaN or null) where the app allows it. Exceptions:
 * <ul>
 * <li>Time: a sample without a time gets that of the previous one, at the start of the file that of the next one. If
 * no sample has one, the time from the metadata of the file or else its modification time counts.
 * {@code fix().timestamp()} is null for these samples, {@link Sample#time()} never is.
 * <li>Altitude: an altitude without a reference is {@code UNSPECIFIED}.
 * <li>Distance: summed up between consecutive points, but not across the gap between two track segments.
 * <li>Speed: calculated from distance and time, but only if the file contains no speed anywhere. An empty speed in a
 * file of this app means that it was unknown.
 * </ul>
 * Points with invalid coordinates are skipped.
 */
public final class TrackImport {

    /** About 70 hours with one sample per second. */
    static final int MAX_POINTS = 250_000;
    static final long MAX_BYTES = 200L * 1024 * 1024;

    private static final int PROBE_BYTES = 4096;

    /** A problem whose message is already translated for the user. */
    static final class ImportException extends IOException {
        private static final long serialVersionUID = 1L;

        ImportException(String message) {
            super(message);
        }

        ImportException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private TrackImport() {
    }

    /** @throws IOException if the file cannot be read or contains no usable position; the message is translated */
    public static Recording read(Path file) throws IOException {
        return read(file, MAX_BYTES, MAX_POINTS);
    }

    static Recording read(Path file, long maxBytes, int maxPoints) throws IOException {
        String name = String.valueOf(file.getFileName());
        try {
            if (Files.size(file) > maxBytes) {
                throw new ImportException(I18n.t("import.error.tooLarge", name, maxBytes / (1024 * 1024)));
            }
            Instant modified = Files.getLastModifiedTime(file).toInstant();
            ImportedTrack track = new ImportedTrack(name, maxPoints);
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file), 1 << 16)) {
                in.mark(PROBE_BYTES);
                byte[] probe = in.readNBytes(PROBE_BYTES);
                in.reset();
                if (looksLikeXml(probe)) {
                    GpxTrackReader.read(in, track);
                } else {
                    CsvTrackReader.read(in, track);
                }
            }
            return track.toRecording(modified);
        } catch (XMLStreamException e) {
            int line = e.getLocation() == null ? 0 : Math.max(0, e.getLocation().getLineNumber());
            throw new ImportException(I18n.t("import.error.damaged", name, line), e);
        } catch (ImportException e) {
            throw e;
        } catch (IOException e) {
            throw new ImportException(I18n.t("import.error.notReadable", name), e);
        }
    }

    /** Decoded byte by byte and without NUL and byte order marks, so that UTF-16 is recognized as well. */
    private static boolean looksLikeXml(byte[] probe) {
        return new String(probe, StandardCharsets.ISO_8859_1).replaceAll("[\\x00\\xFE\\xFF\\xEF\\xBB\\xBF]", "")
                .stripLeading().startsWith("<");
    }
}
