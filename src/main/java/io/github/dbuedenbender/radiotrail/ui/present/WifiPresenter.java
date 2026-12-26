package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.SecurityLevel;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Display values for the Wi-Fi page: list, radar and card of the access points, and the summary. */
public final class WifiPresenter {

    public static final int VERY_STRONG_SIGNAL_DBM = -60;
    /** From this RSSI on, an access point counts as a strong signal; below it, video calls get critical. */
    public static final int STRONG_SIGNAL_DBM = -70;
    /** Below this RSSI, a signal counts as very weak. */
    public static final int WEAK_SIGNAL_DBM = -80;

    /** How an access point relates to the user; the first that applies counts. */
    public enum Status { CONNECTED, OWN_NETWORK, OTHER }

    /** What the list and the radar show. */
    public enum Scope { NETWORKS, ALL, OWN }

    /**
     * A row of the list and a mark on the radar.
     *
     * @param contact the access point itself, or for a network the one in use, otherwise its strongest
     * @param status  of the shown access point, as on the radar
     * @param mark    tells entries of the same name apart: number of access points or end of the address, else empty
     * @param numbers all access points the entry stands for, ascending
     */
    public record Entry(WifiContact contact, Status status, String mark, List<Integer> numbers) {
        public Entry {
            numbers = List.copyOf(numbers);
        }
    }

    /** Signals averaged for list and card, as for the distance: single scans vary by several dB. */
    private static final int SIGNAL_POINTS = 3;
    private static final int SHORT_NAME = 12;

    /** The own network first, then by signal; in steps, so that the rows do not keep swapping places. */
    private static final Comparator<Entry> ORDER = Comparator.comparing(Entry::status)
            .thenComparing(e -> -ContactPresenter.bars(signal(e.contact())))
            .thenComparing(e -> e.numbers().getFirst());

    private static final Comparator<WifiContact> BY_SIGNAL = Comparator.comparingInt(WifiPresenter::signal)
            .thenComparing(WifiContact::number, Comparator.reverseOrder());

    private WifiPresenter() {
    }

    /**
     * The connection decides and not {@link AccessPoint#connected()}: an access point missed by the latest scan still
     * has the flag of an earlier one.
     *
     * @param connection null without a connection
     */
    public static Status status(AccessPoint ap, WifiConnection connection) {
        if (connection == null) {
            return Status.OTHER;
        }
        return ap.bssid().equalsIgnoreCase(connection.bssid()) ? Status.CONNECTED
                : sameName(ap, connection) && open(ap.security()) == open(connection.security()) ? Status.OWN_NETWORK
                : Status.OTHER;
    }

    private static boolean sameName(AccessPoint ap, WifiConnection connection) {
        return !ap.ssid().isEmpty() && ap.ssid().equals(connection.ssid());
    }

    private static boolean open(Text security) {
        return SecurityLevel.of(security) == SecurityLevel.OPEN;
    }

    /** Anyone can use the name of the user's encrypted network for an open one. */
    static boolean openWithOwnName(AccessPoint ap, WifiConnection connection) {
        return connection != null && status(ap, connection) == Status.OTHER && sameName(ap, connection)
                && open(ap.security());
    }

    /** Network name; hidden networks can only be told apart by the end of their address. */
    public static String label(AccessPoint ap) {
        return ap.ssid().isEmpty() ? I18n.t(ap.name()) + " " + addressEnd(ap) : ap.ssid();
    }

    public static String summary(List<AccessPoint> aps) {
        if (aps.isEmpty()) {
            return I18n.t("wifi.summary.none");
        }
        long band24 = aps.stream().filter(ap -> ap.band().startsWith("2")).count();
        long band5 = aps.stream().filter(ap -> ap.band().startsWith("5")).count();
        long band6 = aps.stream().filter(ap -> ap.band().startsWith("6")).count();
        long networks = aps.stream().map(WifiPresenter::network).distinct().count();
        long ftm = aps.stream().filter(AccessPoint::ftm).count();
        AccessPoint strongest = aps.stream().max(Comparator.comparingInt(AccessPoint::rssi)).orElseThrow();
        return I18n.t("wifi.summary", Integer.toString(aps.size()), Long.toString(networks), Long.toString(band24),
                Long.toString(band5), Long.toString(band6), Integer.toString(strongest.rssi()),
                I18n.t(strongest.name()))
                + (ftm > 0 ? I18n.t("wifi.summary.ftm", Long.toString(ftm)) : "");
    }

    /** Manufacturer and broadcast name, as far as known. */
    public static String device(AccessPoint ap) {
        return Stream.of(ap.vendor(), ap.deviceName()).filter(Objects::nonNull).collect(Collectors.joining("  ·  "));
    }

    /** Mean of the latest signals in dBm. */
    public static int signal(WifiContact c) {
        return (int) Math.round(SignalPoint.latest(c.signal(), SIGNAL_POINTS).stream().mapToInt(SignalPoint::rssi)
                .average().orElse(c.accessPoint().rssi()));
    }

    /**
     * What access points of the same network have in common. Hidden ones have no name, so each counts on its own. An
     * open and an encrypted network are never the same.
     */
    private static List<Object> network(AccessPoint ap) {
        return ap.ssid().isEmpty() ? List.of(ap.bssid()) : List.of(ap.ssid(), open(ap.security()));
    }

    private static Collection<List<WifiContact>> networks(List<WifiContact> contacts) {
        return contacts.stream().filter(WifiContact::visible)
                .collect(Collectors.groupingBy(c -> network(c.accessPoint()), LinkedHashMap::new, Collectors.toList()))
                .values();
    }

    /**
     * Visible access points for the list and the radar.
     *
     * @param connection null without a connection
     * @param search     part of name, address, manufacturer or device name; blank = all
     */
    public static List<Entry> select(List<WifiContact> contacts, WifiConnection connection, Scope scope,
            String search) {
        String text = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        Stream<Entry> entries = networks(contacts).stream().flatMap(network -> scope == Scope.NETWORKS
                ? Stream.of(network).filter(n -> n.stream().anyMatch(c -> matches(c, text)))
                        .map(n -> entry(n, connection))
                : network.stream().filter(c -> matches(c, text))
                        .map(c -> entry(c, network.size() > 1 ? "…" + addressEnd(c.accessPoint()) : "",
                                List.of(c.number()), connection)));
        return entries.filter(e -> scope != Scope.OWN || e.status() != Status.OTHER).sorted(ORDER).toList();
    }

    private static Entry entry(List<WifiContact> network, WifiConnection connection) {
        WifiContact shown = network.stream().filter(c -> status(c.accessPoint(), connection) == Status.CONNECTED)
                .findFirst().orElseGet(() -> network.stream().max(BY_SIGNAL).orElseThrow());
        return entry(shown, network.size() > 1 ? "×" + network.size() : "",
                network.stream().map(WifiContact::number).sorted().toList(), connection);
    }

    /** The check mark tells the access point in use from the others of the network without relying on the colour. */
    private static Entry entry(WifiContact c, String mark, List<Integer> numbers, WifiConnection connection) {
        Status status = status(c.accessPoint(), connection);
        return new Entry(c, status, status == Status.CONNECTED ? ("✓ " + mark).strip() : mark, numbers);
    }

    private static boolean matches(WifiContact c, String text) {
        AccessPoint ap = c.accessPoint();
        return text.isEmpty() || String.join("\n", label(ap), ap.bssid(), device(ap)).toLowerCase(Locale.ROOT)
                .contains(text);
    }

    private static String addressEnd(AccessPoint ap) {
        return ap.bssid().substring(Math.max(0, ap.bssid().length() - 5));
    }

    /** Explains the row in words, because name and mark may be shortened. */
    public static String tooltip(Entry e) {
        String relation = switch (e.status()) {
            case CONNECTED -> I18n.t("wifi.page.relation.connected") + "\n";
            case OWN_NETWORK -> I18n.t("wifi.page.relation.own") + "\n";
            case OTHER -> "";
        };
        AccessPoint ap = e.contact().accessPoint();
        return label(ap) + "\n" + relation + (e.numbers().size() > 1
                ? I18n.t(e.status() == Status.CONNECTED ? "wifi.page.row.network.connected" : "wifi.page.row.network",
                        Integer.toString(e.numbers().size()))
                : I18n.t("wifi.page.row.accessPoint", ap.bssid()));
    }

    /** Name for places where all access points appear together: with band and address if others have the same. */
    public static String uniqueLabel(WifiContact c, List<WifiContact> all) {
        AccessPoint ap = c.accessPoint();
        boolean shared = !ap.ssid().isEmpty()
                && all.stream().anyMatch(o -> o.number() != c.number() && o.accessPoint().ssid().equals(ap.ssid()));
        // a long name must not push out what makes the label unique
        String name = ap.ssid().length() <= SHORT_NAME ? ap.ssid() : ap.ssid().substring(0, SHORT_NAME - 1) + "…";
        return shared ? name + "  " + band(ap) + "  …" + addressEnd(ap) : label(ap);
    }

    /** Numbers for the colours of the signal chart: the own network first, then the strongest. */
    public static List<Integer> byImportance(List<WifiContact> contacts, WifiConnection connection) {
        return contacts.stream().sorted(Comparator
                .comparing((WifiContact c) -> status(c.accessPoint(), connection))
                .thenComparing(BY_SIGNAL.reversed())).map(WifiContact::number).toList();
    }

    public static String radarSummary(List<WifiContact> contacts) {
        Collection<List<WifiContact>> networks = networks(contacts);
        long open = networks.stream().filter(n -> n.stream()
                .anyMatch(c -> SecurityLevel.of(c.accessPoint().security()) == SecurityLevel.OPEN)).count();
        return I18n.t("wifi.page.summary", Integer.toString(networks.size()),
                Integer.toString(networks.stream().mapToInt(List::size).sum()), Long.toString(open));
    }

    /**
     * Why the list is empty.
     *
     * @param snapshot null before the first scan
     */
    public static String emptyList(WifiSnapshot snapshot, Scope scope, String search) {
        if (snapshot == null) {
            return I18n.t("wifi.waiting");
        }
        if (snapshot.error() != null) {
            return I18n.t(snapshot.error());
        }
        if (scope == Scope.OWN && snapshot.connection() == null) {
            return I18n.t("wifi.page.notConnected");
        }
        return I18n.t(search == null || search.isBlank() ? "wifi.summary.none" : "wifi.page.noMatch");
    }

    /** Signal in words, the same on the whole page; the limits are those of the bars and colours. */
    public static Text quality(int rssi) {
        return Text.of(rssi >= VERY_STRONG_SIGNAL_DBM ? "wifi.quality.veryStrong"
                : rssi >= STRONG_SIGNAL_DBM ? "wifi.quality.strong"
                : rssi >= WEAK_SIGNAL_DBM ? "wifi.quality.weak" : "wifi.quality.veryWeak");
    }

    /** In steps that do not pretend an accuracy the estimate does not have. */
    public static String distance(double meters) {
        if (Double.isNaN(meters)) {
            return I18n.t("common.unknown");
        }
        if (meters > 100) {
            return I18n.t("wifi.page.distance.far");
        }
        long rounded = meters < 10 ? Math.max(1, Math.round(meters)) : Math.round(meters / 5) * 5;
        return I18n.t("wifi.page.distance", Long.toString(rounded));
    }

    public static String band(AccessPoint ap) {
        return ap.frequencyMHz() <= 0 ? I18n.t("common.unknown")
                : ap.band().startsWith("2") ? I18n.t("wifi.page.band.24") : ap.band();
    }

    /** Band and channel with what they mean in everyday use. */
    public static String channel(AccessPoint ap) {
        if (ap.frequencyMHz() <= 0) {
            return I18n.t("wifi.page.channel.unknown");
        }
        String hint = switch (ap.band().charAt(0)) {
            case '2' -> I18n.t("wifi.page.band.24.hint");
            case '5' -> I18n.t("wifi.page.band.5.hint");
            default -> ap.band().equals("6 GHz") ? I18n.t("wifi.page.band.6.hint") : "";
        };
        String channel = ap.channel() == 0 ? band(ap)
                : I18n.t("wifi.page.channel", band(ap), Integer.toString(ap.channel()));
        return hint.isEmpty() ? channel : channel + "  ·  " + hint;
    }

    public static String security(AccessPoint ap) {
        return switch (SecurityLevel.of(ap.security())) {
            case OPEN -> I18n.t("wifi.page.security.open");
            case OUTDATED -> I18n.t("wifi.page.security.outdated", I18n.t(ap.security()));
            case SECURE -> I18n.t("wifi.page.security.secure", I18n.t(ap.security()));
        };
    }

    /** What the protection means for the user. */
    public static String securityHint(AccessPoint ap) {
        return I18n.t(switch (SecurityLevel.of(ap.security())) {
            case OPEN -> "wifi.page.security.open.tip";
            case OUTDATED -> "wifi.page.security.outdated.tip";
            case SECURE -> "wifi.page.security.secure.tip";
        });
    }

    /** Manufacturer and name; the manufacturer of a virtual access point is only an assumption. */
    public static String maker(AccessPoint ap) {
        String device = device(ap);
        return device.isEmpty() ? I18n.t("wifi.page.maker.unknown")
                : I18n.t(ap.locallyAdministered() && ap.vendor() != null ? "wifi.page.maker.assumed"
                        : "wifi.page.maker", device);
    }

    /** Relation of the access point to the user and how many others its network has. */
    public static String relation(WifiContact c, List<WifiContact> contacts, WifiConnection connection) {
        String relation = I18n.t(switch (status(c.accessPoint(), connection)) {
            case CONNECTED -> "wifi.page.relation.connected";
            case OWN_NETWORK -> "wifi.page.relation.own";
            case OTHER -> openWithOwnName(c.accessPoint(), connection) ? "wifi.page.relation.openTwin"
                    : "wifi.page.relation.other";
        });
        long same = contacts.stream().filter(o -> (o.visible() || o.number() == c.number())
                && network(o.accessPoint()).equals(network(c.accessPoint()))).count();
        return same < 2 ? relation : relation + "  ·  " + I18n.t("wifi.page.relation.oneOf", Long.toString(same));
    }
}
