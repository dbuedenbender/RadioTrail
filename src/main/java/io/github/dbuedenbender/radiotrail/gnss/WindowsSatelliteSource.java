package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot.State;
import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.List;

/**
 * Satellite data directly from the GNSS driver ({@link GnssDriver}). A dedicated fix session runs in parallel to the
 * Windows location service: first as a continuous session, and if the driver does not accept a second continuous
 * session, as repeated single-shot sessions (according to Microsoft every driver must accept sessions of different
 * types at the same time).
 * All calls from one thread.
 */
public final class WindowsSatelliteSource implements SatelliteSource {

    /** Own session IDs well above those of the Windows location service. */
    private static final int SESSION_BASE = 0x5A10_0000;
    private static int nextSession = SESSION_BASE + (int) (ProcessHandle.current().pid() & 0xFFF) * 16;

    private GnssDriver driver;

    @Override
    public GnssSnapshot start() {
        String path = GnssDriver.findDevice();
        if (path == null) {
            return GnssSnapshot.of(State.NO_DEVICE, null);
        }
        try {
            driver = GnssDriver.open(path);
        } catch (GnssDriver.AccessDeniedException e) {
            return GnssSnapshot.of(State.ACCESS_DENIED, null);
        }
        int continuous = driver.startSession(session(), GnssDriver.SESSION_CONTINUOUS);
        if (continuous == 0) {
            return GnssSnapshot.of(State.WAITING, null);
        }
        int single = driver.startSession(session(), GnssDriver.SESSION_SINGLE_SHOT);
        if (single == 0) {
            return GnssSnapshot.of(State.WAITING, null);
        }
        return GnssSnapshot.of(State.SESSION_REJECTED,
                Text.of("gnss.err.codes", Integer.toString(continuous), Integer.toString(single)));
    }

    @Override
    public GnssSnapshot next(int timeoutMillis) throws InterruptedException {
        byte[] event = driver.nextEvent(timeoutMillis);
        GnssDriver.ParsedFix fix = event == null ? null : GnssDriver.parse(event);
        if (fix == null) {
            return null;
        }
        Text type = Text.of(driver.sessionType() == GnssDriver.SESSION_CONTINUOUS
                ? "gnss.session.continuous" : "gnss.session.single");
        GnssSnapshot result = new GnssSnapshot(Instant.now(), State.RUNNING, type, List.copyOf(fix.satellites()),
                fix.status() >= 0 && !Double.isNaN(fix.latitude()), fix.latitude(), fix.longitude(),
                fix.accuracyMeters(), fix.pdop(), fix.hdop(), fix.vdop(), fix.details(), null);
        if (driver.sessionType() == GnssDriver.SESSION_SINGLE_SHOT && fix.isFinal()) {
            // single shot completed: new session so that the data keeps flowing
            driver.stopSession();
            Thread.sleep(1_000);
            int rc = driver.startSession(session(), GnssDriver.SESSION_SINGLE_SHOT);
            if (rc != 0) {
                throw new IllegalStateException("IOCTL_GNSS_START_FIXSESSION: " + rc);
            }
        }
        return result;
    }

    private static synchronized int session() {
        return nextSession++;
    }

    @Override
    public void close() {
        if (driver != null) {
            driver.close();
            driver = null;
        }
    }
}
