package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.wifi.SecurityLevel;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Places access points on the radar, in the same way as {@link RadarLayout} does with Bluetooth devices. */
public final class WifiRadarLayout {

    /** Rings in metres. */
    public static final List<Integer> RINGS = List.of(3, 10, 30, 100);
    static final double MIN_METERS = 1;
    static final double MAX_METERS = 200;
    /** Every access point present is received again within this time; only older ones fade. */
    static final Duration FRESH = Duration.ofSeconds(10);
    private static final double FADE_SECONDS = 20;
    /** This many foreign networks get a label. */
    static final int LABELLED = 10;
    private static final int SIGNAL_POINTS = 3;

    /**
     * @param insecure      open or with outdated encryption
     * @param x             right
     * @param y             down
     * @param distanceKnown false: placed at the edge, although it may be anywhere
     * @param labelled      represents its network; the others are only labelled if they are selected
     * @param opacity       1 = just received, less with increasing age
     */
    public record Blip(int number, String label, Status status, boolean insecure, double x, double y,
            boolean distanceKnown, boolean labelled, double opacity) {
    }

    private WifiRadarLayout() {
    }

    /**
     * @param connection null without a connection
     * @return visible access points, important ones last, so that they are drawn on top
     */
    public static List<Blip> layout(List<WifiContact> contacts, WifiConnection connection, Instant now) {
        List<WifiContact> order = contacts.stream().filter(WifiContact::visible)
                .sorted(Comparator.comparing((WifiContact c) -> WifiPresenter.status(c.accessPoint(), connection))
                        .thenComparing(Comparator.comparingDouble(WifiRadarLayout::signal).reversed())
                        .thenComparing(WifiContact::number)).toList();
        Set<Integer> labelled = labelled(order, connection);
        return order.reversed().stream().map(c -> blip(c, connection, labelled.contains(c.number()), now)).toList();
    }

    /** 0 (centre) to 1 (edge); unknown distances (NaN) and all beyond the scale are at the edge. */
    public static double radius(double meters) {
        return Double.isNaN(meters) ? 1 : RadarLayout.radius(meters, MIN_METERS, MAX_METERS);
    }

    /** One access point for each network name: the connected one, otherwise the strongest. */
    private static Set<Integer> labelled(List<WifiContact> order, WifiConnection connection) {
        Set<String> names = new HashSet<>();
        Set<Integer> numbers = new HashSet<>();
        int others = 0;
        for (WifiContact c : order) {
            Status status = WifiPresenter.status(c.accessPoint(), connection);
            String ssid = c.accessPoint().ssid();
            // the replacement name of a hidden network says nothing to the user
            boolean first = ssid.isEmpty() ? status == Status.CONNECTED : names.add(ssid);
            if (first && (status != Status.OTHER || others++ < LABELLED)) {
                numbers.add(c.number());
            }
        }
        return numbers;
    }

    /** Mean of the latest scans, so that the labels do not jump with every scan. */
    private static double signal(WifiContact c) {
        return c.signal().reversed().stream().limit(SIGNAL_POINTS).mapToInt(SignalPoint::rssi).average()
                .orElse(c.accessPoint().rssi());
    }

    private static Blip blip(WifiContact c, WifiConnection connection, boolean labelled, Instant now) {
        double angle = RadarLayout.angle(c.number());
        double radius = radius(c.distanceMeters());
        double age = Math.max(0, Duration.between(c.lastSeen(), now).minus(FRESH).toMillis() / 1000.0);
        return new Blip(c.number(), WifiPresenter.label(c.accessPoint()),
                WifiPresenter.status(c.accessPoint(), connection),
                SecurityLevel.of(c.accessPoint().security()) != SecurityLevel.SECURE, radius * Math.sin(angle),
                -radius * Math.cos(angle), !Double.isNaN(c.distanceMeters()), labelled,
                1 - 0.7 * Math.min(1, age / FADE_SECONDS));
    }
}
