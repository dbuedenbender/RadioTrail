package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;
import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent;
import io.github.dbuedenbender.radiotrail.bluetooth.SignalPoint;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Display values of the followed Bluetooth devices for list, radar and log. */
public final class ContactPresenter {

    /** Which devices the list and the radar show. */
    public enum Filter { ALL, FRESH, WATCHED }

    /** How a device is highlighted; the first that applies counts. */
    public enum Status { FRESH, WATCHED, KNOWN, OTHER }

    /** The user's own choice first, then by proximity; in steps, so that the rows do not keep swapping places. */
    private static final Comparator<BleContact> ORDER = Comparator
            .comparing((BleContact c) -> !c.visible())
            .thenComparing(c -> !c.watched())
            .thenComparing(c -> -bars(c.device().rssi()))
            .thenComparing(BleContact::number);

    private ContactPresenter() {
    }

    /** Given name, transmitted name, or type with callsign so that equal devices can be told apart. */
    public static String label(BleContact c) {
        return label(c.customName(), c.device(), c.callsign());
    }

    public static String label(ContactEvent e) {
        return label(e.customName(), e.device(), e.callsign());
    }

    private static String label(String customName, BleDevice d, String callsign) {
        if (customName != null) {
            return customName;
        }
        if (d.name() != null) {
            return d.name();
        }
        return type(d) + " " + callsign;
    }

    /** Everyday name for the kind of device; the technical type is in the details. */
    public static String type(BleDevice d) {
        String kind = d.kind() == null ? "" : I18n.t(d.kind());
        if (kind.equals("Apple Find My")) {
            return I18n.t("ble.type.findMy");
        }
        if (kind.equals("Apple AirPods") || kind.equals("iBeacon")) {
            return kind;
        }
        if (kind.startsWith("Apple")) {
            return I18n.t("ble.type.maker", "Apple");
        }
        if (kind.startsWith("Microsoft CDP: ")) {
            return kind.substring("Microsoft CDP: ".length());
        }
        if (kind.startsWith("Microsoft")) {
            return I18n.t("ble.type.windows");
        }
        if (!kind.isEmpty()) {
            return kind;
        }
        // an unknown manufacturer is only a hexadecimal number
        return d.manufacturer() == null || d.manufacturer().startsWith("0x") ? I18n.t("ble.type.unknown")
                : I18n.t("ble.type.maker", d.manufacturer());
    }

    /** Signal in 0 to 4 bars, like on a phone. */
    public static int bars(int rssi) {
        return rssi >= -60 ? 4 : rssi >= -70 ? 3 : rssi >= -80 ? 2 : rssi >= -90 ? 1 : 0;
    }

    public static Status status(BleContact c) {
        return c.watched() ? Status.WATCHED : c.fresh() ? Status.FRESH
                : c.customName() != null ? Status.KNOWN : Status.OTHER;
    }

    /**
     * Devices for the list. Gone devices only appear if the user follows them; otherwise the list would fill up with
     * everything that ever passed by.
     *
     * @param search part of name, callsign, address, type or manufacturer; blank = all
     */
    public static List<BleContact> select(List<BleContact> contacts, Filter filter, String search) {
        String text = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        return contacts.stream()
                .filter(c -> c.visible() || c.watched())
                .filter(c -> switch (filter) {
                    case ALL -> true;
                    case FRESH -> c.fresh();
                    case WATCHED -> c.watched();
                })
                .filter(c -> text.isEmpty() || searchText(c).contains(text))
                .sorted(ORDER).toList();
    }

    private static String searchText(BleContact c) {
        BleDevice d = c.device();
        return String.join("\n", label(c), String.valueOf(d.name()), c.callsign(), d.address(),
                type(d), d.kind() == null ? "" : I18n.t(d.kind()), d.manufacturer() == null ? "" : d.manufacturer())
                .toLowerCase(Locale.ROOT);
    }

    public static String summary(List<BleContact> contacts) {
        long visible = contacts.stream().filter(BleContact::visible).count();
        long fresh = contacts.stream().filter(c -> c.visible() && c.fresh()).count();
        long watched = contacts.stream().filter(BleContact::watched).count();
        return I18n.t("ble.radar.summary", Long.toString(visible), Long.toString(fresh), Long.toString(watched));
    }

    /** "now", "12 s", "5 min" since the last packet. */
    public static String age(Instant lastSeen, Instant now) {
        long seconds = Math.max(0, Duration.between(lastSeen, now).getSeconds());
        return seconds < 5 ? I18n.t("ble.age.now") : seconds < 60 ? I18n.t("ble.age.seconds", Long.toString(seconds))
                : seconds < 3600 ? I18n.t("ble.age.minutes", Long.toString(seconds / 60))
                : I18n.t("ble.age.hours", Long.toString(seconds / 3600));
    }

    /** Explains how reliably the device is recognized. */
    public static String recognition(BleContact c) {
        String text = I18n.t(c.identity().explanation());
        int changes = c.addresses().size() - 1;
        if (changes > 0) {
            text += " " + I18n.t(c.guessed() ? "ble.id.changes.guessed" : "ble.id.changes", Integer.toString(changes));
        }
        return text;
    }

    /** Estimated distance {@code ago} before now, with the calibration of the current value; NaN if unknown. */
    static double distanceBefore(BleContact c, Instant now, Duration ago) {
        Instant at = now.minus(ago);
        SignalPoint match = null;
        for (SignalPoint p : c.signal()) {
            if (p.time().isAfter(at)) {
                break;
            }
            match = p;
        }
        return match == null || match.time().isBefore(at.minus(ago)) ? Double.NaN
                : LiveSignal.distance(match.rssi(), c.device().rssi(), c.device().estimatedDistanceMeters());
    }
}
