package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;

/** A classic Bluetooth device known to Windows (paired or remembered). */
public record PairedDevice(
        String name,
        String address,
        Text deviceClass,
        boolean connected,
        boolean authenticated,
        Instant lastSeen,
        Instant lastUsed) {
}
