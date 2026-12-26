package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Turns the list of received addresses into contacts that keep their number and name when the address changes.
 *
 * <p>A new address belongs to an existing contact if both send the same lasting identifier ({@link ContactIdentity}),
 * or, without one, if exactly one contact fell silent when the new address appeared, sends the same kind of data and
 * was received about equally strongly. If several devices qualify, nothing is linked: a new contact is less harmful
 * than a wrong one. In both cases the previous address must have been silent for {@link #SILENCE}; otherwise these are
 * two devices.
 *
 * <p>Time comes from the caller. Thread-safe.
 */
final class ContactTracker {

    /** Without a packet for this long a contact counts as gone. */
    static final Duration LOST_AFTER = Duration.ofSeconds(60);
    /** What appears this soon after the start was already there. */
    static final Duration INVENTORY = Duration.ofSeconds(60);
    /** A new device stays highlighted for this long. */
    static final Duration FRESH_FOR = Duration.ofMinutes(2);
    /** The previous address must have been silent for this long before a new one replaces it. */
    static final Duration SILENCE = Duration.ofSeconds(10);
    /** Packets of old and new address may overlap this much. */
    static final Duration OVERLAP = Duration.ofSeconds(2);
    /** Longest pause between the old and the new address when linking by similarity. */
    static final Duration MAX_GAP = Duration.ofSeconds(30);
    /** Largest difference of the signal when linking by similarity. */
    static final int MAX_RSSI_DIFFERENCE = 12;
    /** Weaker devices are received so irregularly that silence means nothing. */
    static final int MIN_RSSI = -88;
    /** Gone contacts without a name or mark are forgotten after this time. */
    static final Duration KEEP = Duration.ofHours(1);
    static final int MAX_CONTACTS = 1_000;
    /** 1 h at a 3 s interval. */
    static final int MAX_SIGNAL = 1_200;
    static final int MAX_ADDRESSES = 50;
    static final int MAX_NAME_LENGTH = 60;

    private static final class Entry {
        private final int number;
        private final Instant firstSeen;
        private final boolean inventory;
        private final Set<String> addresses = new LinkedHashSet<>();
        private final Deque<SignalPoint> signal = new ArrayDeque<>();
        private ContactIdentity identity = ContactIdentity.SESSION;
        private String key;
        private boolean guessed;
        private String customName;
        private boolean watched;
        /** Was the user's name or mark already known when the contact appeared? */
        private boolean known;
        private BleDevice device;
        /** First packet of the current address. */
        private Instant addressSince;
        private Instant lastSeen;
        /** It is settled that this is a contact of its own; only then does it appear in the log. */
        private boolean settled;
        private boolean visible = true;

        Entry(int number, BleDevice device, boolean inventory) {
            this.number = number;
            this.device = device;
            this.firstSeen = device.firstSeen();
            this.addressSince = device.firstSeen();
            this.lastSeen = device.lastSeen();
            this.inventory = inventory;
            addresses.add(device.address());
        }

        /** Not heard again after the other address appeared, and silent long enough to be sure. */
        boolean silentSince(Instant otherAppeared, Instant now) {
            return !lastSeen.isAfter(otherAppeared.plus(OVERLAP)) && !lastSeen.isAfter(now.minus(SILENCE));
        }
    }

    private final ContactNames names;
    private final Map<Integer, Entry> entries = new LinkedHashMap<>();
    private final Map<Long, Entry> byAddress = new HashMap<>();
    private final Map<String, Entry> byKey = new HashMap<>();
    /** Replaced addresses with their last packet: the scanner keeps listing them for a while. */
    private final Map<Long, Instant> retired = new HashMap<>();
    /** Numbers of merged contacts → number of the contact they belong to. */
    private final Map<Integer, Integer> merged = new HashMap<>();
    private final List<ContactEvent> pendingEvents = new ArrayList<>();
    /** Start of the current phase of uninterrupted reception. */
    private Instant receivingSince;
    private boolean receiving;
    private Instant now;
    private Fix fix;
    private int lastNumber;
    private long lastSequence;

    ContactTracker(ContactNames names) {
        this.names = names;
    }

    /**
     * Evaluates one scan pass.
     *
     * @param position own position for the log, null if unknown
     * @return new log entries, oldest first
     */
    synchronized List<ContactEvent> update(Instant time, List<BleDevice> devices, Fix position) {
        now = time;
        fix = position;
        if (!receiving) {
            receiving = true;
            receivingSince = time;
        }
        names.retry();
        devices.stream().filter(d -> d.rawAddress() != 0).sorted(Comparator.comparing(BleDevice::firstSeen))
                .forEach(this::observe);
        linkBySimilarity();
        entries.values().forEach(this::updateVisibility);
        forget();
        return takeEvents();
    }

    /** Nothing can be received at the moment: silence says nothing about the devices until reception resumes. */
    synchronized void receptionLost() {
        receiving = false;
    }

    synchronized boolean namesSaved() {
        return names.saved();
    }

    private void observe(BleDevice d) {
        Entry entry = byAddress.get(d.rawAddress());
        if (entry == null) {
            Instant replacedAt = retired.get(d.rawAddress());
            if (replacedAt != null && !d.lastSeen().isAfter(replacedAt.plus(OVERLAP))) {
                return;
            }
            retired.remove(d.rawAddress());
            entry = new Entry(++lastNumber, d, d.firstSeen().isBefore(receivingSince.plus(INVENTORY)));
            entries.put(entry.number, entry);
            byAddress.put(d.rawAddress(), entry);
        }
        boolean heard = entry.signal.isEmpty() || d.lastSeen().isAfter(entry.lastSeen);
        entry.device = d;
        if (heard) {
            entry.lastSeen = d.lastSeen();
            addSignal(entry, new SignalPoint(d.lastSeen(), d.rssi()));
        }
        identify(entry);
    }

    private static void addSignal(Entry entry, SignalPoint point) {
        entry.signal.addLast(point);
        while (entry.signal.size() > MAX_SIGNAL) {
            entry.signal.removeFirst();
        }
    }

    /** Uses a better identifier as soon as one was received; that may reveal an already known contact. */
    private void identify(Entry entry) {
        ContactIdentity.Key best = ContactIdentity.of(entry.device);
        if (best.value() == null || best.identity().compareTo(entry.identity) >= 0) {
            return;
        }
        Entry owner = byKey.get(best.value());
        if (owner == null) {
            String previous = entry.key;
            byKey.remove(previous, entry);
            entry.identity = best.identity();
            entry.key = best.value();
            byKey.put(entry.key, entry);
            applyStoredName(entry);
            forgetStored(previous, entry);
            settle(entry);
        } else if (owner.silentSince(entry.addressSince, now)) {
            merge(entry, owner, false);
        }
        // otherwise two devices send the same identifier at the same time: each stays on its own
    }

    private void applyStoredName(Entry entry) {
        String stored = names.name(entry.key);
        boolean storedWatch = names.watched(entry.key);
        entry.known = stored != null || storedWatch;
        if (entry.customName == null) {
            entry.customName = stored;
        }
        entry.watched |= storedWatch;
        store(entry);
    }

    /** The name has moved to the better identifier; under the old one it would come back after being removed. */
    private void forgetStored(String previous, Entry entry) {
        if (previous != null && !previous.equals(entry.key)) {
            names.put(previous, null, false);
        }
    }

    private void store(Entry entry) {
        if (entry.key != null) {
            names.put(entry.key, entry.customName, entry.watched);
        }
    }

    /** Decides for contacts without an identifier whether they continue one that has just fallen silent. */
    private void linkBySimilarity() {
        List<Entry> undecided = entries.values().stream().filter(e -> !e.settled
                && !e.addressSince.isAfter(now.minus(SILENCE.plus(OVERLAP)))).toList();
        Map<Entry, Entry> links = new LinkedHashMap<>();
        for (Entry entry : undecided) {
            List<Entry> previous = entries.values().stream().filter(old -> continues(entry, old)).toList();
            if (previous.size() == 1
                    && entries.values().stream().filter(other -> continues(other, previous.get(0))).count() == 1) {
                links.put(entry, previous.get(0));
            }
        }
        // the old one can itself have been merged a moment ago
        links.forEach((entry, old) -> merge(entry, find(old.number), true));
        undecided.stream().filter(e -> !links.containsKey(e)).forEach(this::settle);
    }

    private boolean continues(Entry entry, Entry old) {
        String data = fingerprint(entry.device);
        return entry != old && data != null && data.equals(fingerprint(old.device))
                && entry.identity == ContactIdentity.SESSION && old.identity == ContactIdentity.SESSION
                && old.silentSince(entry.addressSince, now)
                && !old.lastSeen.isBefore(entry.addressSince.minus(MAX_GAP))
                && Math.min(entry.device.rssi(), old.device.rssi()) >= MIN_RSSI
                && Math.abs(entry.device.rssi() - old.device.rssi()) <= MAX_RSSI_DIFFERENCE;
    }

    /** What a device sends regardless of its address, null if that says nothing. */
    static String fingerprint(BleDevice d) {
        if (d.manufacturer() == null && d.services() == null) {
            return null;
        }
        Set<String> services = d.services() == null ? Set.of() : new TreeSet<>(List.of(d.services().split(", ")));
        // Apple devices change the message type all the time, so their type is not a characteristic
        Text kind = "Apple".equals(d.manufacturer()) ? null : d.kind();
        return d.manufacturer() + "|" + services + "|" + (kind == null ? "" : kind.key() + kind.args()) + "|"
                + d.beacon() + "|" + d.connectable() + "|" + d.name();
    }

    /** The contact continues under the address of the newer entry. */
    private void merge(Entry entry, Entry contact, boolean guess) {
        String before = contact.device.address();
        boolean changed = contact.device.rawAddress() != entry.device.rawAddress();
        byAddress.remove(contact.device.rawAddress(), contact);
        if (changed) {
            retired.put(contact.device.rawAddress(), contact.lastSeen);
        }
        byKey.remove(entry.key, entry);
        entries.remove(entry.number);
        merged.put(entry.number, contact.number);
        contact.device = entry.device;
        contact.addressSince = entry.addressSince;
        contact.lastSeen = entry.lastSeen;
        contact.guessed |= guess || entry.guessed;
        contact.addresses.removeAll(entry.addresses);
        contact.addresses.addAll(entry.addresses);
        while (contact.addresses.size() > MAX_ADDRESSES) {
            contact.addresses.remove(contact.addresses.iterator().next());
        }
        entry.signal.forEach(point -> addSignal(contact, point));
        if (contact.customName == null) {
            contact.customName = entry.customName;
        }
        contact.watched |= entry.watched;
        store(contact);
        forgetStored(entry.key, contact);
        byAddress.put(contact.device.rawAddress(), contact);
        if (changed) {
            log(contact, ContactEvent.Type.ADDRESS_CHANGED, false,
                    Text.of(guess ? "ble.log.address.guessed" : "ble.log.address.detail", before,
                            contact.device.address()));
        }
    }

    private void settle(Entry entry) {
        if (!entry.settled) {
            entry.settled = true;
            log(entry, ContactEvent.Type.APPEARED, !entry.inventory && !entry.known,
                    entry.inventory ? Text.of("ble.log.inventory") : entry.known ? Text.of("ble.log.known") : null);
        }
    }

    private void updateVisibility(Entry entry) {
        // after an interruption every device first gets the time to be heard again
        boolean heard = !entry.lastSeen.isBefore(now.minus(LOST_AFTER))
                || entry.visible && now.isBefore(receivingSince.plus(LOST_AFTER));
        if (heard == entry.visible) {
            return;
        }
        entry.visible = heard;
        if (entry.settled) {
            log(entry, heard ? ContactEvent.Type.RETURNED : ContactEvent.Type.LOST, false, null);
        }
    }

    private void forget() {
        retired.values().removeIf(last -> last.isBefore(now.minus(LOST_AFTER.multipliedBy(2))));
        List<Entry> gone = entries.values().stream()
                .filter(e -> !e.visible && e.customName == null && !e.watched)
                .sorted(Comparator.comparing(e -> e.lastSeen)).toList();
        int excess = entries.size() - MAX_CONTACTS;
        for (Entry entry : gone) {
            if (excess <= 0 && !entry.lastSeen.isBefore(now.minus(KEEP))) {
                break;
            }
            entries.remove(entry.number);
            byAddress.remove(entry.device.rawAddress(), entry);
            byKey.remove(entry.key, entry);
            excess--;
        }
        merged.values().removeIf(number -> !entries.containsKey(number) && !merged.containsKey(number));
    }

    private Entry find(int number) {
        Integer current = number;
        while (merged.containsKey(current)) {
            current = merged.get(current);
        }
        return entries.get(current);
    }

    /** The contact, also under the number of one that was merged into it; null if it is not known (any more). */
    synchronized BleContact contact(int number) {
        Entry entry = find(number);
        return entry == null ? null : view(entry);
    }

    /** All contacts in the order in which they appeared, including those that are gone. */
    synchronized List<BleContact> contacts() {
        return entries.values().stream().map(this::view).toList();
    }

    private BleContact view(Entry e) {
        boolean fresh = !e.inventory && !e.known && e.customName == null
                && !e.firstSeen.isBefore(now.minus(FRESH_FOR));
        return new BleContact(e.number, e.identity, e.guessed, e.customName, e.watched, fresh, e.visible && receiving, e.device,
                e.firstSeen, e.lastSeen, List.copyOf(e.addresses), List.copyOf(e.signal));
    }

    /** @param name blank or null = remove the name */
    synchronized List<ContactEvent> rename(int number, String name, Instant time) {
        Entry entry = find(number);
        String cleaned = clean(name);
        if (entry == null || java.util.Objects.equals(cleaned, entry.customName)) {
            return List.of();
        }
        entry.customName = cleaned;
        store(entry);
        now = time;
        log(entry, ContactEvent.Type.NAMED, false,
                cleaned == null ? Text.of("ble.log.nameRemoved") : Text.literal(cleaned));
        return takeEvents();
    }

    private static String clean(String name) {
        String text = name == null ? "" : name.codePoints().filter(c -> !Character.isISOControl(c))
                .limit(MAX_NAME_LENGTH)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
        return text.isEmpty() ? null : text;
    }

    synchronized List<ContactEvent> watch(int number, boolean watched, Instant time) {
        Entry entry = find(number);
        if (entry == null || entry.watched == watched) {
            return List.of();
        }
        entry.watched = watched;
        store(entry);
        now = time;
        log(entry, watched ? ContactEvent.Type.WATCHED : ContactEvent.Type.UNWATCHED, false, null);
        return takeEvents();
    }

    /** Current values of all visible contacts, for the regular entries of the log file. */
    synchronized List<ContactEvent> measurements() {
        entries.values().stream().filter(e -> e.visible && e.settled)
                .forEach(e -> log(e, ContactEvent.Type.SIGNAL, false, null));
        return takeEvents();
    }

    private void log(Entry e, ContactEvent.Type type, boolean newDevice, Text detail) {
        pendingEvents.add(new ContactEvent(++lastSequence, now, type, newDevice, e.number, e.customName, e.identity,
                e.key, e.device, fix == null ? Double.NaN : fix.latitude(), fix == null ? Double.NaN : fix.longitude(),
                detail));
    }

    private List<ContactEvent> takeEvents() {
        List<ContactEvent> events = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return events;
    }
}
