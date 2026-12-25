package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent.Type;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContactTrackerTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final long FIXED = 0x00_1A_7D_DA_71_13L;
    /** Resolvable private addresses. */
    private static final long A = 0x5A_00_00_00_00_01L;
    private static final long B = 0x5B_00_00_00_00_02L;
    private static final long C = 0x5C_00_00_00_00_03L;

    /** A transmitter that sends from one second to another. */
    private record Sender(long address, String name, String manufacturer, Map<Text, Text> readings, int rssi,
            int from, int to) {

        /** The scanner lists a device for 30 s after its last packet. */
        boolean listed(int second) {
            return second >= from && second <= to + 30;
        }

        BleDevice at(int second) {
            return new BleDevice(BluetoothScanner.mac(address), address, address != FIXED, Text.literal("-"), name, null,
                    false, manufacturer, rssi, null, 2, true, null, readings, 1, START.plusSeconds(from),
                    START.plusSeconds(Math.min(second, to)));
        }
    }

    private static Sender phone(long address, int rssi, int from, int to) {
        return new Sender(address, null, "Apple", Map.of(), rssi, from, to);
    }

    private static Sender named(long address, int from, int to) {
        return new Sender(address, "Watch", null, Map.of(), -60, from, to);
    }

    private final ContactTracker tracker = new ContactTracker(new ContactNames(null));
    private final List<ContactEvent> events = new ArrayList<>();

    /** One pass every 3 s, like the service. */
    private void run(int from, int to, Sender... senders) {
        for (int second = from; second <= to; second += 3) {
            int now = second;
            List<BleDevice> devices = new ArrayList<>();
            for (Sender s : senders) {
                if (s.listed(now)) {
                    devices.add(s.at(now));
                }
            }
            events.addAll(tracker.update(START.plusSeconds(now), devices, null));
        }
    }

    private List<Type> types() {
        return events.stream().map(ContactEvent::type).toList();
    }

    @Test
    void changedAddressOfTheOnlyMatchingDeviceIsTheSameContact() {
        run(0, 120, phone(A, -60, 0, 60), phone(B, -63, 61, 120));
        assertEquals(1, tracker.contacts().size());
        BleContact contact = tracker.contacts().get(0);
        assertEquals(B, contact.device().rawAddress());
        assertEquals(2, contact.addresses().size());
        assertTrue(contact.guessed(), "without an identifier the link is only an assumption");
        assertEquals(List.of(Type.APPEARED, Type.ADDRESS_CHANGED), types());
    }

    @Test
    void ambiguousAddressChangeIsNotLinked() {
        run(0, 120, phone(A, -60, 0, 60), phone(B, -61, 0, 60), phone(C, -60, 61, 120));
        assertEquals(3, tracker.contacts().size());
        assertFalse(types().contains(Type.ADDRESS_CHANGED));
    }

    @Test
    void twoNewDevicesForOneSilentDeviceAreNotLinked() {
        run(0, 120, phone(A, -60, 0, 60), phone(B, -61, 61, 120), phone(C, -60, 61, 120));
        assertEquals(3, tracker.contacts().size());
    }

    @Test
    void deviceThatKeepsSendingIsNotReplaced() {
        run(0, 120, phone(A, -60, 0, 120), phone(B, -60, 61, 120));
        assertEquals(2, tracker.contacts().size());
    }

    @Test
    void veryDifferentSignalIsAnotherDevice() {
        run(0, 120, phone(A, -50, 0, 60), phone(B, -80, 61, 120));
        assertEquals(2, tracker.contacts().size());
    }

    @Test
    void weakDevicesAreNotLinked() {
        run(0, 120, phone(A, -97, 0, 60), phone(B, -97, 61, 120));
        assertEquals(2, tracker.contacts().size());
    }

    @Test
    void addressOfAFindMyTagIsNotAnIdentityAlthoughItLooksStatic() {
        BleDevice tag = new BleDevice("D2:7B:15:D9:BD:97", 1, false, Text.literal("static"), null,
                Text.literal("Apple Find My"), true, "Apple", -60, null, 2, true, null, Map.of(), 1, START, START);
        assertEquals(ContactIdentity.SESSION, ContactIdentity.of(tag).identity());
    }

    @Test
    void sameNameContinuesTheContactEvenAfterALongBreak() {
        run(0, 600, named(A, 0, 60), named(B, 500, 600));
        assertEquals(1, tracker.contacts().size());
        BleContact contact = tracker.contacts().get(0);
        assertEquals(ContactIdentity.NAME, contact.identity());
        assertFalse(contact.guessed());
        assertEquals(List.of(Type.APPEARED, Type.LOST, Type.ADDRESS_CHANGED, Type.RETURNED), types());
    }

    @Test
    void sameNameAtTheSameTimeAreTwoDevices() {
        run(0, 120, named(A, 0, 120), named(B, 40, 120));
        assertEquals(2, tracker.contacts().size());
        assertEquals(List.of(ContactIdentity.NAME, ContactIdentity.SESSION),
                tracker.contacts().stream().map(BleContact::identity).toList());
    }

    @Test
    void beaconIdentifierSurvivesAddressChange() {
        Map<Text, Text> id = Map.of(Text.of("ble.read.uuid"), Text.literal("u"), Text.of("ble.read.major"),
                Text.literal("1"), Text.of("ble.read.minor"), Text.literal("2"));
        run(0, 120, new Sender(A, null, "Apple", id, -40, 0, 50), new Sender(B, null, "Apple", id, -80, 70, 120));
        assertEquals(1, tracker.contacts().size());
        assertEquals(ContactIdentity.BEACON, tracker.contacts().get(0).identity());
    }

    @Test
    void onlyDevicesAfterTheInitialInventoryAreNew() {
        run(0, 90, new Sender(FIXED, null, null, Map.of(), -60, 0, 90), phone(A, -60, 63, 90));
        assertEquals(List.of(false, true), events.stream().map(ContactEvent::newDevice).toList());
        assertEquals(List.of(false, true), tracker.contacts().stream().map(BleContact::fresh).toList());
    }

    @Test
    void mergedNumberStillLeadsToTheContact() {
        run(0, 63, phone(A, -60, 0, 60), phone(B, -60, 61, 90));
        assertEquals(2, tracker.contacts().size(), "not decided yet");
        tracker.rename(2, "Phone", START.plusSeconds(64));
        run(66, 90, phone(A, -60, 0, 60), phone(B, -60, 61, 90));
        assertEquals(1, tracker.contact(2).number());
        assertEquals("Phone", tracker.contact(2).customName());
    }

    @Test
    void unnamedContactsAreForgottenAndNamedOnesKept() {
        run(0, 3, phone(A, -60, 0, 3), phone(B, -90, 0, 3));
        tracker.rename(1, "  Mine\n ", START.plusSeconds(4));
        run(3700, 3703);
        assertEquals(List.of("Mine"), tracker.contacts().stream().map(BleContact::customName).toList());
        assertNull(tracker.contact(2));
    }

    @Test
    void nameAndMarkOfARecognizableDeviceSurviveARestart(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("bluetooth").resolve("names.properties");
        Sender device = new Sender(FIXED, null, null, Map.of(), -60, 0, 90);
        ContactTracker first = new ContactTracker(new ContactNames(file));
        first.update(START, List.of(device.at(0)), null);
        first.rename(1, "Schlüssel = ä", START);
        first.watch(1, true, START);

        ContactTracker second = new ContactTracker(new ContactNames(file));
        List<ContactEvent> found = second.update(START, List.of(device.at(0)), null);
        assertEquals("Schlüssel = ä", second.contact(1).customName());
        assertTrue(second.contact(1).watched());
        assertFalse(found.get(0).newDevice());

        second.rename(1, " ", START);
        second.watch(1, false, START);
        assertFalse(Files.readString(file).contains("address"));
    }

    @Test
    void nameOfAChangingAddressIsNotSaved(@TempDir Path folder) {
        Path file = folder.resolve("names.properties");
        ContactTracker t = new ContactTracker(new ContactNames(file));
        t.update(START, List.of(phone(A, -60, 0, 0).at(0)), null);
        t.rename(1, "Phone", START);
        assertFalse(Files.exists(file));
    }

    /** A day with 40 phones that change their address every 15 minutes: nothing may pile up. */
    @Test
    void staysBoundedOverADay() {
        int most = 0;
        for (int second = 0; second < 24 * 3600; second += 3) {
            int now = second;
            List<BleDevice> devices = new ArrayList<>();
            for (int phone = 0; phone < 40; phone++) {
                int period = (now + phone * 20) / 900;
                int from = Math.max(0, period * 900 - phone * 20);
                long address = 0x5A_00_00_00_00_00L + phone * 1000L + period;
                devices.add(phone(address, -40 - phone, from, Integer.MAX_VALUE).at(now));
            }
            tracker.update(START.plusSeconds(now), devices, null);
            most = Math.max(most, tracker.contacts().size());
        }
        assertTrue(most <= ContactTracker.MAX_CONTACTS, "most contacts at a time: " + most);
        assertTrue(tracker.contacts().stream().allMatch(c -> c.signal().size() <= ContactTracker.MAX_SIGNAL
                && c.addresses().size() <= ContactTracker.MAX_ADDRESSES));
        assertEquals(40, tracker.contacts().stream().filter(BleContact::visible).count());
    }

    @Test
    void interruptedReceptionIsNotADisappearance() {
        run(0, 90, phone(A, -60, 0, 90));
        tracker.receptionLost();
        assertFalse(tracker.contacts().get(0).visible(), "nothing is in range while Bluetooth is off");
        // back after five minutes: A still there, B has been around as well
        run(390, 450, phone(A, -60, 392, 450), phone(B, -80, 395, 450));
        assertFalse(types().contains(Type.LOST));
        assertTrue(events.stream().noneMatch(ContactEvent::newDevice));
    }

    @Test
    void chainOfAddressChangesInOnePassKeepsTheDevice() {
        run(0, 102, phone(A, -50, 0, 87), phone(B, -60, 88, 89), phone(C, -70, 90, 120));
        run(105, 120, phone(A, -50, 0, 87), phone(B, -60, 88, 89), phone(C, -70, 90, 120));
        assertTrue(tracker.contacts().stream().anyMatch(c -> c.device().rawAddress() == C && c.visible()));
    }

    @Test
    void removedNameDoesNotComeBackUnderTheOldIdentifier(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("names.properties");
        ContactTracker t = new ContactTracker(new ContactNames(file));
        t.update(START, List.of(named(A, 0, 9).at(0)), null);
        t.rename(1, "Keys", START);
        assertTrue(Files.readString(file).contains("Keys"));
        Map<Text, Text> id = Map.of(Text.of("ble.read.uuid"), Text.literal("u"), Text.of("ble.read.major"),
                Text.literal("1"), Text.of("ble.read.minor"), Text.literal("2"));
        t.update(START.plusSeconds(3), List.of(new Sender(A, "Watch", null, id, -60, 0, 9).at(3)), null);
        assertEquals("Keys", t.contact(1).customName());
        t.rename(1, null, START.plusSeconds(4));
        assertFalse(Files.readString(file).contains("Keys"));
    }

    @Test
    void twoInstancesKeepEachOthersNames(@TempDir Path folder) {
        Path file = folder.resolve("names.properties");
        ContactNames first = new ContactNames(file);
        ContactNames second = new ContactNames(file);
        first.put("a", "Keys", false);
        second.put("b", null, true);
        ContactNames later = new ContactNames(file);
        assertEquals("Keys", later.name("a"));
        assertTrue(later.watched("b"));
    }

    @Test
    void damagedNamesAreSetAsideAndFailedWritesRepeated(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("names.properties");
        Files.writeString(file, "name.a=\\uXYZ");
        ContactNames names = new ContactNames(file);
        names.put("b", "Bag", false);
        assertTrue(names.saved());
        assertEquals("Bag", new ContactNames(file).name("b"));
        try (var files = Files.list(folder)) {
            assertEquals(1, files.filter(f -> f.toString().endsWith(".damaged")).count());
        }

        Path blocked = folder.resolve("blocked");
        Files.writeString(blocked, "a file instead of the folder");
        ContactNames waiting = new ContactNames(blocked.resolve("names.properties"));
        waiting.put("c", "Cup", false);
        assertFalse(waiting.saved());
        Files.delete(blocked);
        waiting.retry();
        assertTrue(waiting.saved());
        assertEquals("Cup", new ContactNames(blocked.resolve("names.properties")).name("c"));
    }
}
