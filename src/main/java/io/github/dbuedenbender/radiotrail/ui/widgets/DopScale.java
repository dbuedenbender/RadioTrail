package io.github.dbuedenbender.radiotrail.ui.widgets;

/** Logarithmic scale for DOP values: 1 = very good (1.0), 5 = usable (middle), 20 = poor (0.0). */
public final class DopScale {

    private static final double MAX_DOP = 20.0;

    private DopScale() {
    }

    /** 0 = poor (left, red), 1 = very good (right, green). */
    public static double position(double dop) {
        double clamped = Math.max(1.0, Math.min(MAX_DOP, dop));
        return 1.0 - Math.log(clamped) / Math.log(MAX_DOP);
    }
}
