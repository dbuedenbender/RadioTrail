package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Places contacts on the radar: the distance from the centre is the estimated distance on a logarithmic scale. A
 * laptop cannot measure the direction of a Bluetooth signal; the angle only spreads the devices and stays the same for
 * each of them. Coordinates are relative to the radius, the centre is 0/0.
 */
public final class RadarLayout {

    /** Rings in metres. */
    public static final List<Integer> RINGS = List.of(1, 3, 10, 30);
    static final double MIN_METERS = 0.3;
    static final double MAX_METERS = 50;
    /** Successive numbers are spread evenly by the golden angle. */
    private static final double GOLDEN_ANGLE = Math.toRadians(137.50776);
    /** The tail shows where the device was this long ago. */
    static final Duration TAIL = Duration.ofSeconds(30);
    private static final double FADE_SECONDS = 60;
    /** This many of the nearest devices get a label. */
    static final int LABELLED = 8;

    /**
     * @param x       right
     * @param y       down
     * @param tailX   position {@link #TAIL} ago, NaN if there is no tail
     * @param nearby  one of the nearest devices; the others are only labelled if they are important
     * @param opacity 1 = just received, less with increasing age
     */
    public record Blip(int number, String label, ContactPresenter.Status status, boolean beacon, double x, double y,
            double tailX, double tailY, boolean nearby, double opacity) {
    }

    private RadarLayout() {
    }

    /** @return important devices last, so that they are drawn on top */
    public static List<Blip> layout(List<BleContact> contacts, Instant now) {
        Set<Integer> nearest = contacts.stream().filter(BleContact::visible)
                .sorted(Comparator.comparing((BleContact c) -> c.device().estimatedDistanceMeters()))
                .limit(LABELLED).map(BleContact::number).collect(Collectors.toSet());
        return contacts.stream().filter(BleContact::visible)
                .sorted(Comparator.comparing(ContactPresenter::status).reversed()
                        .thenComparing(BleContact::number))
                .map(c -> blip(c, nearest.contains(c.number()), now)).toList();
    }

    private static Blip blip(BleContact c, boolean nearby, Instant now) {
        double angle = angle(c.number());
        double radius = radius(c.device().estimatedDistanceMeters());
        double before = ContactPresenter.status(c) == ContactPresenter.Status.OTHER ? Double.NaN
                : radius(ContactPresenter.distanceBefore(c, now, TAIL));
        double age = Math.max(0, Duration.between(c.lastSeen(), now).toMillis() / 1000.0);
        return new Blip(c.number(), ContactPresenter.label(c), ContactPresenter.status(c), c.device().beacon(),
                radius * Math.sin(angle), -radius * Math.cos(angle), before * Math.sin(angle),
                -before * Math.cos(angle), nearby, 1 - 0.7 * Math.min(1, age / FADE_SECONDS));
    }

    /** 0 (centre) to 1 (edge); NaN stays NaN. */
    public static double radius(double meters) {
        return radius(meters, MIN_METERS, MAX_METERS);
    }

    /** As {@link #radius(double)}, for a scale from {@code min} to {@code max} metres. */
    static double radius(double meters, double min, double max) {
        if (Double.isNaN(meters)) {
            return Double.NaN;
        }
        double clamped = Math.clamp(meters, min, max);
        // begins outside the centre, which is the position of the laptop
        return 0.08 + 0.92 * Math.log(clamped / min) / Math.log(max / min);
    }

    /** Always the same for a number; clockwise from the top. */
    static double angle(int number) {
        return number * GOLDEN_ANGLE;
    }
}
