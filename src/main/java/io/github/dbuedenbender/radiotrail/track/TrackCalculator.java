package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.location.Fix;

import java.util.ArrayList;
import java.util.List;

/**
 * Calculates speed, heading and distance from consecutive fixes.
 * Movements smaller than the measurement uncertainty count as standstill
 * so that GNSS noise is not summed up as distance. A point is only
 * accepted once a second, new fix confirms the movement in the same direction.
 * If the receiver measures the speed itself and reports standstill, a changed position is a correction
 * (e.g. the first fixes after the start, which can be 100 m off) and not a distance.
 */
public final class TrackCalculator {

    private static final double EARTH_RADIUS_M = 6_371_008.8;
    private static final double MIN_MOVE_M = 5.0;
    private static final double MAX_DIRECTION_DEVIATION_DEG = 45.0;
    private static final double ANCHOR_SMOOTHING = 0.2;
    private static final int MAX_TRACK_POINTS = 10_000;
    private static final double STANDSTILL_AFTER_S = 5.0;
    /** Below this sensor speed the receiver is standing. Single values are higher even at standstill. */
    private static final double SENSOR_STANDSTILL_KMH = 1.5;
    /** Share of a movement that the sensor speed must account for; a jump of the position has next to none. */
    private static final double MIN_SENSOR_SHARE = 0.5;
    /** After a longer gap (standby, tunnel) the sensor speed says nothing about the way in between. */
    private static final double MAX_SENSOR_GAP_S = 5.0;

    private Fix anchor;
    // Anchor position averaged while stationary, so that a single outlier does not become the reference point
    private double anchorLat;
    private double anchorLon;
    private long anchorNanos;
    // Set once the averaged anchor has moved half the threshold away from the accepted fix: the fixes do not
    // scatter around one point but drift away (slow walk with poor accuracy), so averaging stops and it is no standstill
    private boolean drifting;
    private Fix lastSeen;
    // Last fix inside the standstill zone; after a standstill the speed is measured from here, not from the anchor
    private double stillLat;
    private double stillLon;
    private long stillNanos;
    private boolean standing;
    private Fix pending;
    /** Highest sensor speed since the anchor, infinite after a gap. */
    private double maxSensorKmh;
    /** Distance according to the sensor speed since the anchor, infinite after a gap. */
    private double sensorMeters;
    private double lastSensorKmh;
    private long lastNewFixNanos;
    /** Some drivers always report 0; the sensor only counts once it has reported a movement, however small. */
    private boolean sensorMeasures;
    private double speedKmh = Double.NaN;
    private double headingDegrees = Double.NaN;
    private double distanceMeters;
    private final List<double[]> track = new ArrayList<>();

    public synchronized Motion update(Fix fix, long nowNanos) {
        if (anchor == null) {
            accept(fix, nowNanos);
            return snapshot();
        }
        double d = distance(anchorLat, anchorLon, fix.latitude(), fix.longitude());
        double dt = (nowNanos - anchorNanos) / 1e9;
        double threshold = Math.max(MIN_MOVE_M, 0.5 * (anchor.errorRadiusMeters() + fix.errorRadiusMeters()));

        boolean newFix = isNewFix(lastSeen, fix);
        lastSeen = fix;
        if (newFix) {
            observeSensor(fix, nowNanos);
        }

        if (d < threshold) {
            pending = null;
            // a fix delivered again by the poller must not pull the anchor a second time
            if (d < 0.5 * threshold && newFix && !drifting) {
                double lat = anchorLat + ANCHOR_SMOOTHING * (fix.latitude() - anchorLat);
                double lon = anchorLon + ANCHOR_SMOOTHING * (fix.longitude() - anchorLon);
                if (distance(anchor.latitude(), anchor.longitude(), lat, lon) < 0.5 * threshold) {
                    anchorLat = lat;
                    anchorLon = lon;
                } else {
                    // Without this the anchor would follow a slow walker forever and the movement would never count
                    drifting = true;
                }
            }
            if (dt >= STANDSTILL_AFTER_S && !drifting) {
                speedKmh = 0.0;
                standing = true;
            }
            stillLat = fix.latitude();
            stillLon = fix.longitude();
            stillNanos = nowNanos;
        } else if (pending == null || !isNewFix(pending, fix)) {
            pending = fix;
        } else {
            double pendingBearing = bearing(anchorLat, anchorLon, pending.latitude(), pending.longitude());
            double fixBearing = bearing(anchorLat, anchorLon, fix.latitude(), fix.longitude());
            if (angleDiff(pendingBearing, fixBearing) <= MAX_DIRECTION_DEVIATION_DEG && dt > 0) {
                // The averaged anchor only decides whether there is movement; the distance is counted from the
                // accepted fix, otherwise the part by which the average followed the movement would be lost
                double moved = distance(anchor.latitude(), anchor.longitude(), fix.latitude(), fix.longitude());
                if (sensorContradicts(moved, fix)) {
                    correctAnchor(fix, nowNanos);
                    return snapshot();
                }
                speedKmh = speedKmh(moved, dt, fix, nowNanos);
                headingDegrees = fixBearing;
                distanceMeters += moved;
                accept(fix, nowNanos);
            } else {
                pending = fix;
            }
        }
        return snapshot();
    }

    private void observeSensor(Fix fix, long nowNanos) {
        double kmh = fix.speedMps() * 3.6;
        if (kmh > 0) {
            sensorMeasures = true;
        }
        double seconds = (nowNanos - lastNewFixNanos) / 1e9;
        if (seconds > MAX_SENSOR_GAP_S) {
            maxSensorKmh = Double.POSITIVE_INFINITY;
            sensorMeters = Double.POSITIVE_INFINITY;
        } else if (!Double.isNaN(kmh)) {
            maxSensorKmh = Math.max(maxSensorKmh, kmh);
            // the higher of both speeds, so that braking and starting do not lose any distance
            sensorMeters += Math.max(lastSensorKmh, kmh) / 3.6 * seconds;
        }
        lastSensorKmh = Double.isNaN(kmh) ? 0.0 : kmh;
        lastNewFixNanos = nowNanos;
    }

    /** The position moved, but according to the speed measured by the receiver the device did not. */
    private boolean sensorContradicts(double moved, Fix fix) {
        return sensorMeasures && !Double.isNaN(pending.speedMps()) && !Double.isNaN(fix.speedMps())
                && (maxSensorKmh < SENSOR_STANDSTILL_KMH || sensorMeters < MIN_SENSOR_SHARE * moved);
    }

    /** Same place, better known: the fix replaces the last track point instead of extending the track. */
    private void correctAnchor(Fix fix, long nowNanos) {
        track.remove(track.size() - 1);
        accept(fix, nowNanos);
        speedKmh = 0.0;
        standing = true;
        stillLat = fix.latitude();
        stillLon = fix.longitude();
        stillNanos = nowNanos;
    }

    /**
     * Speed of a confirmed movement. While moving, distance and time since the anchor. After a standstill the anchor
     * time lies minutes back, which would give a speed near zero; the movement then counts from the last fix that
     * was still inside the standstill zone. Its position (not the anchor) is used, so that a slow walk that needed
     * a long time to leave the zone is not overestimated either.
     */
    private double speedKmh(double d, double dt, Fix fix, long nowNanos) {
        double stillSeconds = (nowNanos - stillNanos) / 1e9;
        if (standing && stillSeconds > 0) {
            return distance(stillLat, stillLon, fix.latitude(), fix.longitude()) / stillSeconds * 3.6;
        }
        return d / dt * 3.6;
    }

    public synchronized Motion reset() {
        anchor = null;
        standing = false;
        drifting = false;
        lastSeen = null;
        pending = null;
        speedKmh = Double.NaN;
        headingDegrees = Double.NaN;
        distanceMeters = 0.0;
        track.clear();
        return snapshot();
    }

    private void accept(Fix fix, long nowNanos) {
        anchor = fix;
        anchorLat = fix.latitude();
        anchorLon = fix.longitude();
        pending = null;
        anchorNanos = nowNanos;
        double sensorKmh = fix.speedMps() * 3.6;
        lastSensorKmh = Double.isNaN(sensorKmh) ? 0.0 : sensorKmh;
        maxSensorKmh = lastSensorKmh;
        sensorMeters = 0.0;
        lastNewFixNanos = nowNanos;
        standing = false;
        drifting = false;
        track.add(new double[] {fix.latitude(), fix.longitude(), fix.errorRadiusMeters()});
        if (track.size() > MAX_TRACK_POINTS) {
            // trim in one block so that the map redraws the whole track once
            track.subList(0, MAX_TRACK_POINTS / 5).clear();
        }
    }

    private Motion snapshot() {
        return new Motion(speedKmh, headingDegrees, distanceMeters, new ArrayList<>(track));
    }

    /** The poller delivers the same fix repeatedly while no new position is available. */
    private static boolean isNewFix(Fix previous, Fix current) {
        if (previous == null) {
            return true;
        }
        if (previous == current) {
            return false;
        }
        return previous.timestamp() == null || current.timestamp() == null
                || !previous.timestamp().equals(current.timestamp());
    }

    private static double angleDiff(double a, double b) {
        double diff = Math.abs(a - b) % 360.0;
        return diff > 180.0 ? 360.0 - diff : diff;
    }

    static double distance(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dPhi = phi2 - phi1;
        double dLambda = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dPhi / 2) * Math.sin(dPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(dLambda / 2) * Math.sin(dLambda / 2);
        return 2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dLambda = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLambda) * Math.cos(phi2);
        double x = Math.cos(phi1) * Math.sin(phi2) - Math.sin(phi1) * Math.cos(phi2) * Math.cos(dLambda);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }
}
