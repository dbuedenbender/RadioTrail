package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.List;

/**
 * Satellite status from the GNSS driver.
 *
 * @param state          what the query is currently doing or why it is not running
 * @param sessionType    type of our own fix session (continuous or single-shot measurements)
 * @param fixValid       the driver reports a valid position
 * @param latitude       position according to the driver, NaN if none
 * @param hdop           NaN if not reported
 * @param accuracyMeters horizontal accuracy (95 %), NaN if not reported
 * @param details        altitude, motion and error ellipse according to the driver
 */
public record GnssSnapshot(
        Instant time,
        State state,
        Text sessionType,
        List<Satellite> satellites,
        boolean fixValid,
        double latitude,
        double longitude,
        double accuracyMeters,
        double pdop,
        double hdop,
        double vdop,
        FixDetails details,
        Text message) {

    public GnssSnapshot {
        satellites = List.copyOf(satellites);
    }

    public enum State {
        /** App runs without admin rights. */
        NOT_ELEVATED,
        /** No GNSS driver with the Windows GNSS interface found. */
        NO_DEVICE,
        /** Driver denies access despite admin rights. */
        ACCESS_DENIED,
        /** Driver does not accept a dedicated fix session. */
        SESSION_REJECTED,
        /** Session running, waiting for data. */
        WAITING,
        /** Data received. */
        RUNNING,
        /** other error, see message. */
        ERROR
    }

    static GnssSnapshot of(State state, Text message) {
        return new GnssSnapshot(Instant.now(), state, null, List.of(), false, Double.NaN, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, FixDetails.NONE, message);
    }

    public long usedCount() {
        return satellites.stream().filter(Satellite::used).count();
    }

    public long receivedCount() {
        return satellites.stream().filter(s -> s.snr() > 0).count();
    }

    /** Mean SNR of the four strongest used satellites (common metric for reception quality). */
    public double topFourSnr() {
        return satellites.stream().filter(Satellite::used).mapToDouble(Satellite::snr).boxed()
                .sorted((a, b) -> Double.compare(b, a)).limit(4).mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
    }
}
