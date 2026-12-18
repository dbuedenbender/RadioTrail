package io.github.dbuedenbender.radiotrail.map;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * Stores viewed tiles on disk (dir/z/x/y.tile) so that the map also works without
 * internet. When {@code maxBytes} is exceeded, the least recently used tiles
 * are deleted.
 */
public final class TileCache {

    /** Cached tile; {@code fresh} = younger than maxAge. */
    public record Entry(byte[] data, boolean fresh) {
        public Entry {
            data = data == null ? null : data.clone();
        }

        @Override
        public byte[] data() {
            return data == null ? null : data.clone();
        }
    }

    private static final String SUFFIX = ".tile";

    private final Path dir;
    private final long maxBytes;
    private final Duration maxAge;
    private final Clock clock;
    private final AtomicLong bytes = new AtomicLong();
    /** Initial size calculation; runs in the background because a full cache has tens of thousands of files. */
    private final CompletableFuture<Void> scanned;

    public TileCache(Path dir, long maxBytes, Duration maxAge) {
        this(dir, maxBytes, maxAge, Clock.systemUTC());
    }

    TileCache(Path dir, long maxBytes, Duration maxAge, Clock clock) {
        this.dir = dir;
        this.maxBytes = maxBytes;
        this.maxAge = maxAge;
        this.clock = clock;
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        scanned = CompletableFuture.runAsync(() -> bytes.set(files().stream().mapToLong(f -> f.size).sum()),
                runnable -> {
                    Thread t = new Thread(runnable, "tile-cache-scan");
                    t.setDaemon(true);
                    t.start();
                });
    }

    public Path directory() {
        return dir;
    }

    /** Space used; on the first call, waits until the cache has been counted. */
    public long sizeBytes() {
        scanned.join();
        return bytes.get();
    }

    public int count() {
        return files().size();
    }

    public Optional<Entry> get(Tile tile) {
        Path file = path(tile);
        try {
            byte[] data = Files.readAllBytes(file);
            FileTime written = Files.getLastModifiedTime(file);
            boolean fresh = Duration.between(written.toInstant(), clock.instant()).compareTo(maxAge) <= 0;
            touch(file);
            return Optional.of(new Entry(data, fresh));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Writes atomically (temp file first, then rename) so that a partial tile is never read. */
    public void put(Tile tile, byte[] data) {
        Path file = path(tile);
        // write only after counting, otherwise the new tile would be counted twice
        scanned.join();
        try {
            Path parent = file.getParent();
            if (parent == null) {
                throw new IOException("Invalid tile path: " + file);
            }
            Files.createDirectories(parent);
            long old = Files.exists(file) ? Files.size(file) : 0;
            Path tmp = Files.createTempFile(parent, "t", ".tmp");
            try {
                Files.write(tmp, data);
                Files.setLastModifiedTime(tmp, FileTime.from(clock.instant()));
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                // after a failed write (disk full) the temp file would otherwise stay behind, invisible to prune()
                Files.deleteIfExists(tmp);
            }
            touch(file);
            if (bytes.addAndGet(data.length - old) > maxBytes) {
                prune();
            }
        } catch (IOException e) {
            // The cache is optional: write errors (disk full, permissions) must not disturb the map.
        }
    }

    /** Deletes the least recently used tiles until 80 % of maxBytes is reached. */
    public synchronized void prune() {
        // Several tile threads can cross the limit at once; the first one has already made room
        if (bytes.get() <= maxBytes) {
            return;
        }
        List<CachedFile> all = files();
        long total = all.stream().mapToLong(f -> f.size).sum();
        long deleted = 0;
        long target = maxBytes * 8 / 10;
        all.sort(Comparator.comparing((CachedFile f) -> f.lastAccess));
        for (CachedFile f : all) {
            if (total <= target) {
                break;
            }
            try {
                if (Files.deleteIfExists(f.path)) {
                    deleted += f.size;
                }
                total -= f.size;
            } catch (IOException e) {
                // try the next file
            }
        }
        // Relative update keeps the sizes of tiles that other threads wrote during the walk
        bytes.addAndGet(-deleted);
    }

    Path path(Tile tile) {
        return dir.resolve(Integer.toString(tile.z())).resolve(Integer.toString(tile.x())).resolve(tile.y() + SUFFIX);
    }

    /** Records the access time for LRU; Windows does not update lastAccessTime reliably. */
    private void touch(Path file) {
        try {
            Files.setAttribute(file, "lastAccessTime", FileTime.from(clock.instant()));
        } catch (IOException | UnsupportedOperationException e) {
            // then only the write date counts
        }
    }

    private record CachedFile(Path path, long size, FileTime lastAccess) {
    }

    private List<CachedFile> files() {
        List<CachedFile> result = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.filter(p -> {
                Path name = p.getFileName();
                return name != null && name.toString().endsWith(SUFFIX);
            }).forEach(p -> {
                try {
                    BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                    FileTime access = a.lastAccessTime().compareTo(a.lastModifiedTime()) > 0
                            ? a.lastAccessTime() : a.lastModifiedTime();
                    result.add(new CachedFile(p, a.size(), access));
                } catch (IOException e) {
                    // deleted during the walk
                }
            });
        } catch (IOException | UncheckedIOException e) {
            // empty cache
        }
        return result;
    }
}
