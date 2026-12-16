package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.sightings.SightingLog;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Continuously collects BLE devices in the background and reports the result to the listeners every 3 s.
 * In addition: live signal of a selected device, sighting locations with position, and GATT queries.
 */
public final class BluetoothService extends BackgroundService<BluetoothSnapshot, BluetoothSample> {

    /** A single received advertisement for the tracked device. */
    public record RssiSample(Instant time, int rssi) {
    }

    private static final long INTERVAL_MS = 3_000;
    /** Devices with no advertisement for this long are considered no longer visible. */
    public static final Duration VISIBLE_FOR = Duration.ofSeconds(30);
    /** 1 h of history at a 3 s interval. */
    private static final int MAX_HISTORY = 1200;
    /** Live signal: individual values are kept for this long. */
    public static final Duration TRACK_WINDOW = Duration.ofSeconds(120);
    private static final int MAX_TRACK_SAMPLES = 5_000;

    private final Function<BleSource.Listener, BleSource> sources;
    private final GattSource gatt;
    private final Supplier<Fix> position;
    private final SightingLog sightings = new SightingLog();
    private final Deque<RssiSample> trackSamples = new ArrayDeque<>();
    private final ExecutorService gattExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bluetooth-gatt");
        t.setDaemon(true);
        return t;
    });
    private volatile long trackedAddress;

    /**
     * @param sources  creates the BLE source; the listener receives every advertisement (for the live signal)
     * @param gatt     reads device information over a connection
     * @param position current position for the sighting locations, null if none
     */
    public BluetoothService(Function<BleSource.Listener, BleSource> sources, GattSource gatt, Supplier<Fix> position) {
        super("bluetooth-scanner", MAX_HISTORY);
        this.sources = sources;
        this.gatt = gatt;
        this.position = position;
    }

    /** Sighting locations; thread-safe. */
    public SightingLog sightings() {
        return sightings;
    }

    /** Restore saved sighting locations (after a restart). */
    public void restoreSightings(Collection<Sighting> restored) {
        sightings.restore(restored);
    }

    /** Discards the devices collected so far and collects anew. */
    public void rescan() {
        wake();
    }

    /** From now on records every advertisement of this device (0 = none). */
    public void track(long address) {
        synchronized (trackSamples) {
            if (address != trackedAddress) {
                trackSamples.clear();
                trackedAddress = address;
            }
        }
    }

    public long trackedAddress() {
        return trackedAddress;
    }

    /** Individual values of the tracked device, oldest first. */
    public List<RssiSample> trackSamples() {
        synchronized (trackSamples) {
            return new ArrayList<>(trackSamples);
        }
    }

    /** Reads device information via GATT; runs in the background, one query after another. */
    public CompletableFuture<GattReader.GattInfo> readGatt(BleDevice device) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return gatt.read(device.rawAddress(), device.randomAddress());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new GattReader.GattInfo(null, Map.of(), List.of(), Text.of("gatt.err.cancelled"));
            } catch (RuntimeException | LinkageError e) {
                return new GattReader.GattInfo(null, Map.of(), List.of(),
                        Text.of("gatt.err.failed", String.valueOf(e.getMessage())));
            }
        }, gattExecutor);
    }

    @Override
    public synchronized void stop() {
        super.stop();
        gattExecutor.shutdownNow();
    }

    private void received(long address, int rssi) {
        if (address != trackedAddress || address == 0) {
            return;
        }
        Instant now = Instant.now();
        Instant oldest = now.minus(TRACK_WINDOW);
        synchronized (trackSamples) {
            if (address != trackedAddress) {
                return; // another device was selected in the meantime
            }
            trackSamples.addLast(new RssiSample(now, rssi));
            while (!trackSamples.isEmpty()
                    && (trackSamples.size() > MAX_TRACK_SAMPLES || trackSamples.peekFirst().time().isBefore(oldest))) {
                trackSamples.removeFirst();
            }
        }
    }

    @Override
    protected void work() throws InterruptedException {
        try (BleSource scanner = sources.apply(this::received)) {
            while (!Thread.currentThread().isInterrupted()) {
                if (takeWake()) {
                    scanner.clear();
                }
                publish(scanner.snapshot(VISIBLE_FOR));
                pause(INTERVAL_MS);
            }
        }
    }

    @Override
    protected BluetoothSnapshot failure(String message) {
        return BluetoothSnapshot.error(Text.of("ble.err.unavailable", message));
    }

    @Override
    protected void published(BluetoothSnapshot result) {
        if (result.error() == null) {
            int beacons = (int) result.devices().stream().filter(BleDevice::beacon).count();
            addHistory(new BluetoothSample(result.time(), result.devices().size(), beacons));
            recordSightings(result);
        }
    }

    /**
     * Remembers the position with the strongest signal for recognizable devices (beacons, fixed addresses).
     * Changing privacy addresses are skipped; they would only fill the map with one-off points.
     */
    private void recordSightings(BluetoothSnapshot result) {
        Fix fix = position.get();
        if (!SightingLog.usable(fix)) {
            return;
        }
        for (BleDevice d : result.devices()) {
            if (!d.beacon() && !d.stableAddress()) {
                continue;
            }
            if (d.lastSeen().isBefore(result.time().minusSeconds(INTERVAL_MS / 1000 + 1))) {
                continue; // not received in this pass
            }
            Text label = d.name() != null ? Text.literal(d.name()) : d.kind() != null ? d.kind()
                    : Text.literal(d.address());
            sightings.record(d.address(), label, d.kind(), d.beacon(), d.rssi(), fix, result.time());
        }
    }
}
