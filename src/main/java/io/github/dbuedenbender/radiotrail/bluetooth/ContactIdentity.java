package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.util.List;
import java.util.Set;

/**
 * What a device can be recognized by, strongest first. Bluetooth LE deliberately offers no identifier for devices with
 * a changing privacy address; only {@link #ADDRESS} is unique, the others are more or less good substitutes.
 */
public enum ContactIdentity {
    /** Public or static random address. */
    ADDRESS(Text.of("ble.id.address"), Text.of("ble.id.address.tip")),
    /** Identifier in the beacon content (iBeacon, AltBeacon, Eddystone-UID). */
    BEACON(Text.of("ble.id.beacon"), Text.of("ble.id.beacon.tip")),
    /** Transmitted device name; two devices of the same model can share it. */
    NAME(Text.of("ble.id.name"), Text.of("ble.id.name.tip")),
    /** Nothing lasting: recognized only as long as the address stays or a change of address can be followed. */
    SESSION(Text.of("ble.id.session"), Text.of("ble.id.session.tip"));

    /** Identity together with the key that stays the same across address changes; the key is null for SESSION. */
    record Key(ContactIdentity identity, String value) {
    }

    private static final Set<Text> ROTATING_TRACKERS = Set.of(Text.literal("Apple Find My"),
            Text.literal("Samsung SmartTag"));

    private final Text label;
    private final Text explanation;

    ContactIdentity(Text label, Text explanation) {
        this.label = label;
        this.explanation = explanation;
    }

    public Text label() {
        return label;
    }

    public Text explanation() {
        return explanation;
    }

    /** Best identity the received data allows. */
    static Key of(BleDevice d) {
        if (fixedAddress(d)) {
            return new Key(ADDRESS, "address:" + BluetoothScanner.mac(d.rawAddress()));
        }
        String uuid = reading(d, "ble.read.uuid");
        if (uuid != null) {
            return new Key(BEACON, "beacon:" + uuid + "/" + reading(d, "ble.read.major") + "/"
                    + reading(d, "ble.read.minor"));
        }
        String namespace = reading(d, "ble.read.namespace");
        if (namespace != null) {
            return new Key(BEACON, "eddystone:" + namespace + "/" + reading(d, "ble.read.instance"));
        }
        if (d.name() != null) {
            return new Key(NAME, "name:" + d.name());
        }
        return new Key(SESSION, null);
    }

    /**
     * An address of unknown type may be a changing one, so it does not count as fixed. Neither does that of trackers
     * whose address looks static but contains part of a key that is replaced regularly.
     */
    private static boolean fixedAddress(BleDevice d) {
        return d.stableAddress() && (d.kind() == null || !ROTATING_TRACKERS.contains(d.kind()))
                && !Text.of("common.unknown").equals(d.addressType());
    }

    private static String reading(BleDevice d, String key) {
        Text value = d.readings().get(Text.of(key));
        List<?> args = value == null ? List.of() : value.args();
        return args.isEmpty() ? null : args.get(0).toString();
    }
}
