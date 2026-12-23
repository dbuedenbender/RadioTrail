package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The CSV file of one recording. A failed write leaves only complete rows behind, so the same rows can be written
 * again later. Not thread-safe: belongs to the writer thread of {@link TrackRecorder}.
 */
class RecordingFile {

    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm", Locale.ROOT);

    private final Path folder;
    private FileChannel channel;
    private Path path;
    /** End of the last complete row. */
    private long length;
    /** Up to here a failed write may have left remains. */
    private long dirtyLength;

    RecordingFile(Path folder) {
        this.folder = folder;
    }

    Path folder() {
        return folder;
    }

    /** The file as soon as it contains rows, otherwise null. */
    Path path() {
        return length > 0 ? path : null;
    }

    /**
     * Writes all rows or none and hands them over to the operating system.
     *
     * @param rows      complete rows including line breaks
     * @param startedAt local time for the name in case a new file is needed
     */
    void append(String rows, LocalDateTime startedAt) throws IOException {
        try {
            open(startedAt);
            String text = length == 0 ? Csv.head(I18n.t("csv.samples.header")) + rows : rows;
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            dirtyLength = length + bytes.length;
            write(channel, ByteBuffer.wrap(bytes), length);
            length += bytes.length;
        } catch (IOException | RuntimeException | Error e) {
            rollBack();
            throw e;
        }
    }

    /** Overridden in tests to simulate a full disk. */
    void write(FileChannel target, ByteBuffer bytes, long position) throws IOException {
        long next = position;
        while (bytes.hasRemaining()) {
            next += target.write(bytes, next);
        }
    }

    /** Ends the recording; the next {@link #append} starts a new file. */
    void close() {
        closeChannel();
        path = null;
        length = 0;
        dirtyLength = 0;
    }

    private void open(LocalDateTime startedAt) throws IOException {
        if (channel != null && Files.notExists(path)) {
            // Windows keeps accepting writes to a deleted file, they would be lost silently
            closeChannel();
        }
        if (channel != null && channel.size() != length) {
            close();
        }
        if (channel != null) {
            return;
        }
        if (!Files.isDirectory(folder)) {
            Files.createDirectories(folder);
        }
        if (path != null) {
            reopen();
        }
        if (channel == null) {
            create(startedAt);
        }
    }

    /** Continues after an interruption, unless the file was deleted or changed by someone else in the meantime. */
    private void reopen() throws IOException {
        try {
            channel = FileChannel.open(path, StandardOpenOption.WRITE);
        } catch (NoSuchFileException e) {
            close();
            return;
        }
        long size = channel.size();
        if (size < length || size > dirtyLength) {
            close();
        } else {
            channel.truncate(length);
        }
    }

    private void create(LocalDateTime startedAt) throws IOException {
        String name = "radiotrail_" + NAME.format(startedAt);
        for (int i = 1; channel == null; i++) {
            Path candidate = folder.resolve(name + (i == 1 ? "" : "_" + i) + ".csv");
            try {
                channel = FileChannel.open(candidate, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                path = candidate;
            } catch (FileAlreadyExistsException e) {
                // an earlier recording: never touch it, try the next name
            }
        }
    }

    /** Best effort; whatever fails here is made up for by {@link #reopen}. */
    private void rollBack() {
        if (channel != null) {
            try {
                channel.truncate(length);
            } catch (IOException ignored) {
                // the disk is still not available
            }
            closeChannel();
        }
        if (path != null && length == 0) {
            try {
                Files.deleteIfExists(path);
                close();
            } catch (IOException ignored) {
                // keep the path so that the retry uses this file instead of leaving it behind empty
            }
        }
    }

    private void closeChannel() {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException e) {
                Diagnostics.error("Closing the recording failed", e);
            }
            channel = null;
        }
    }
}
