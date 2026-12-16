package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.Motion;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** Display texts for the current position: time, speed, heading, DOP, distance and altitude. */
public final class PositionTexts {

    private PositionTexts() {
    }

    public static String formatTimestamp(Fix fix, Instant now) {
        if (fix == null || fix.timestamp() == null) {
            return "-";
        }
        long age = Math.max(0, Duration.between(fix.timestamp(), now).getSeconds());
        String time = I18n.t(Text.date(fix.timestamp(), "fmt.dateTimeZone", ZoneId.systemDefault()));
        return age > 1 ? I18n.t("primary.timeAge", time, Long.toString(age)) : time;
    }

    /** Sensor value, otherwise calculated from the track. */
    public static String formatSpeed(Fix fix, Motion m) {
        if (fix != null && !Double.isNaN(fix.speedMps())) {
            return I18n.t("primary.speedValue", String.format("%.1f", fix.speedMps() * 3.6), I18n.t("primary.sensor"));
        }
        if (m == null || Double.isNaN(m.speedKmh())) {
            return "-";
        }
        return I18n.t("primary.speedValue", String.format("%.1f", m.speedKmh()), I18n.t("primary.calculated"));
    }

    /** Sensor value, otherwise calculated from the track; with compass direction. */
    public static String formatHeading(Fix fix, Motion m) {
        if (fix != null && !Double.isNaN(fix.headingDegrees())) {
            return direction(fix.headingDegrees(), I18n.t("primary.sensor"));
        }
        if (m == null || Double.isNaN(m.headingDegrees())) {
            return "-";
        }
        return direction(m.headingDegrees(), I18n.t("primary.calculated"));
    }

    private static String direction(double degrees, String origin) {
        String dir = I18n.t("dir." + ((int) Math.round(degrees / 45.0) % 8));
        return I18n.t("primary.headingValue", String.format("%.0f", degrees), dir, origin);
    }

    public static String formatDop(Fix fix) {
        if (fix == null || (Double.isNaN(fix.pdop()) && Double.isNaN(fix.hdop()) && Double.isNaN(fix.vdop()))) {
            return "-";
        }
        String text = String.format("P %s / H %s / V %s", dop(fix.pdop()), dop(fix.hdop()), dop(fix.vdop()));
        if (!Double.isNaN(fix.gdop())) {
            text += " / G " + dop(fix.gdop());
        }
        return Double.isNaN(fix.tdop()) ? text : text + " / T " + dop(fix.tdop());
    }

    /** PDOP, HDOP as fallback; NaN without fix. */
    public static double qualityDop(Fix fix) {
        if (fix == null) {
            return Double.NaN;
        }
        return Double.isNaN(fix.pdop()) ? fix.hdop() : fix.pdop();
    }

    private static String dop(double value) {
        return Double.isNaN(value) ? "-" : String.format("%.1f", value);
    }

    public static String formatDistance(Motion m) {
        if (m == null) {
            return "-";
        }
        double d = m.distanceMeters();
        return d < 1000 ? String.format("%.0f m", d) : String.format("%.2f km", d / 1000.0);
    }

    public static String formatAltitude(Fix fix) {
        if (fix == null || !fix.hasAltitude()) {
            return I18n.t("common.na");
        }
        String reference = fix.altitudeReference() == null ? "-" : I18n.t(fix.altitudeReference().label());
        if (Double.isNaN(fix.altitudeErrorMeters())) {
            return I18n.t("primary.altitudeValue", String.format("%.1f", fix.altitude()), reference);
        }
        return I18n.t("primary.altitudeValueErr", String.format("%.1f", fix.altitude()),
                String.format("%.0f", fix.altitudeErrorMeters()), reference);
    }
}
