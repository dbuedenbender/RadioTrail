package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BluetoothServiceTest {

    private static final long PUBLIC = 0x00_1A_7D_DA_71_13L;
    /** Resolvable private address: changes every few minutes, not suitable for a sighting. */
    private static final long PRIVATE = 0x5A_00_00_00_00_01L;

    private static BleDevice device(long address, boolean random, boolean beacon, int rssi) {
        Instant now = Instant.now();
        return new BleDevice(Long.toHexString(address), address, random, Text.literal("-"), null, null, beacon, null,
                rssi, null, 1, true, null, Map.of(), 1, now, now);
    }

    /** Returns the given devices on every pass and hands the advertisement listener to the test. */
    private static final class FakeSource implements BleSource {
        private final List<BleDevice> devices;
        private final AtomicReference<Listener> listener;

        FakeSource(List<BleDevice> devices, AtomicReference<Listener> listener, Listener l) {
            this.devices = devices;
            this.listener = listener;
            listener.set(l);
        }

        @Override
        public BluetoothSnapshot snapshot(Duration maxAge) {
            return new BluetoothSnapshot(Instant.now(), null, true, devices, List.of(), null);
        }

        @Override
        public void clear() {
        }

        @Override
        public void close() {
        }
    }

    @Test
    void sightingsOnlyWithCurrentPositionAndRecognizableDevices() throws Exception {
        AtomicReference<Fix> position = new AtomicReference<>();
        AtomicReference<BleSource.Listener> listener = new AtomicReference<>();
        List<BleDevice> devices = List.of(device(PUBLIC, false, false, -60), device(PRIVATE, true, false, -50),
                device(PRIVATE + 1, true, true, -70));
        BluetoothService service = new BluetoothService(l -> new FakeSource(devices, listener, l),
                (address, random) -> null, position::get);
        BlockingQueue<BluetoothSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            assertEquals(0, service.sightings().size(), "no position: no sightings");

            position.set(TestFixes.at(50, 8, 5, Instant.now()));
            service.rescan();
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            assertEquals(List.of(Long.toHexString(PUBLIC), Long.toHexString(PRIVATE + 1)),
                    service.sightings().all().stream().map(s -> s.key()).toList(),
                    "public address and beacon, not the changing private address");
            assertEquals(3, service.history().getLast().deviceCount());
            assertEquals(1, service.history().getLast().beaconCount());
        } finally {
            service.stop();
        }
    }

    @Test
    void liveSignalBelongsToTheSelectedDevice() throws Exception {
        AtomicReference<BleSource.Listener> listener = new AtomicReference<>();
        BluetoothService service = new BluetoothService(l -> new FakeSource(List.of(), listener, l),
                (address, random) -> null, () -> null);
        BlockingQueue<BluetoothSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            service.track(1);
            listener.get().received(1, -50);
            listener.get().received(2, -60);
            assertEquals(List.of(-50), service.trackSamples().stream().map(BluetoothService.RssiSample::rssi).toList());

            service.track(2);
            assertTrue(service.trackSamples().isEmpty(), "values of the previous device are discarded");
            listener.get().received(1, -55);
            listener.get().received(2, -65);
            assertEquals(List.of(-65), service.trackSamples().stream().map(BluetoothService.RssiSample::rssi).toList());

            service.track(0);
            listener.get().received(0, -40);
            assertTrue(service.trackSamples().isEmpty());
        } finally {
            service.stop();
        }
    }

    @Test
    void failingGattReadIsReportedNotThrown() throws Exception {
        BluetoothService service = new BluetoothService(l -> new FakeSource(List.of(), new AtomicReference<>(), l),
                (address, random) -> {
                    throw new IllegalStateException("device gone");
                }, () -> null);
        try {
            GattReader.GattInfo info = service.readGatt(device(PUBLIC, false, false, -60)).get(5, TimeUnit.SECONDS);
            assertEquals(I18n.t("gatt.err.failed", "device gone"), I18n.t(info.error()));
        } finally {
            service.stop();
        }
    }
}
