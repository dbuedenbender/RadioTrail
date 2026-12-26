package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;

import java.time.Instant;
import java.util.List;

/**
 * A device followed over time, even if its address changes; immutable view of an entry of the {@link ContactTracker}.
 *
 * @param number     running number of this program run, stays with the contact
 * @param identity   what the device is recognized by
 * @param guessed    at least one change of address was inferred from similarity, not from an identifier
 * @param customName name given by the user, null if none
 * @param watched    marked by the user for following
 * @param fresh      appeared recently and is not known yet
 * @param visible    received within {@link ContactTracker#LOST_AFTER}
 * @param device     latest received data
 * @param addresses  addresses used so far, latest last
 * @param signal     signal history, oldest first
 */
public record BleContact(
        int number,
        ContactIdentity identity,
        boolean guessed,
        String customName,
        boolean watched,
        boolean fresh,
        boolean visible,
        BleDevice device,
        Instant firstSeen,
        Instant lastSeen,
        List<String> addresses,
        List<SignalPoint> signal) {

    public BleContact {
        addresses = List.copyOf(addresses);
        signal = List.copyOf(signal);
    }

    /** Short identifier like a flight number, e.g. "#7". */
    public String callsign() {
        return callsign(number);
    }

    static String callsign(int number) {
        return "#" + number;
    }
}
