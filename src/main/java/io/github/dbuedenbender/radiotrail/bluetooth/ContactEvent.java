package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;

/**
 * Entry of the Bluetooth log.
 *
 * @param sequence   running number, increasing by time
 * @param newDevice  a new device after the initial inventory
 * @param key        lasting identifier, null if there is none
 * @param latitude   own position at that time, NaN if unknown
 * @param detail     further information, null if none
 */
public record ContactEvent(
        long sequence,
        Instant time,
        Type type,
        boolean newDevice,
        int number,
        String customName,
        ContactIdentity identity,
        String key,
        BleDevice device,
        double latitude,
        double longitude,
        Text detail) {

    public enum Type {
        APPEARED(Text.of("ble.log.appeared")),
        RETURNED(Text.of("ble.log.returned")),
        LOST(Text.of("ble.log.lost")),
        ADDRESS_CHANGED(Text.of("ble.log.address")),
        NAMED(Text.of("ble.log.named")),
        WATCHED(Text.of("ble.log.watched")),
        UNWATCHED(Text.of("ble.log.unwatched")),
        /** Regular measured value; only written to the file. */
        SIGNAL(Text.of("ble.log.signal"));

        private final Text label;

        Type(Text label) {
            this.label = label;
        }

        public Text label() {
            return label;
        }
    }

    public String callsign() {
        return BleContact.callsign(number);
    }
}
