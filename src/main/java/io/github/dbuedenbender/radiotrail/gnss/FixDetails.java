package io.github.dbuedenbender.radiotrail.gnss;

import java.time.Instant;

/**
 * Additional values of a fix from the GNSS driver (GNSS_FIXDATA_BASIC and _ACCURACY); NaN = not reported.
 *
 * @param time       timestamp of the fix according to the driver (UTC), null if not reported
 * @param altitude   altitude above sea level in m
 * @param speed      speed in m/s
 * @param heading    heading in degrees (0 = north)
 * @param errorMajor semi-major axis of the error ellipse (95 %) in m
 * @param errorMinor semi-minor axis of the error ellipse in m
 * @param errorAngle orientation of the error ellipse in degrees
 */
public record FixDetails(Instant time, double altitude, double speed, double heading, double errorMajor,
        double errorMinor, double errorAngle) {

    public static final FixDetails NONE = new FixDetails(null, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
            Double.NaN, Double.NaN);
}
