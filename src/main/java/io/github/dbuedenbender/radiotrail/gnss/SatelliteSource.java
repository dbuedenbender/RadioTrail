package io.github.dbuedenbender.radiotrail.gnss;

/**
 * Source of satellite data. The Windows implementation is {@link WindowsSatelliteSource}
 * (directly at the GNSS driver, admin rights only).
 */
public interface SatelliteSource extends AutoCloseable {

    /**
     * Opens the source and starts the measurement.
     *
     * @return {@link GnssSnapshot.State#WAITING} if the measurement is running; otherwise the reason why not
     */
    GnssSnapshot start() throws InterruptedException;

    /** @return next result or null if none arrived within the time */
    GnssSnapshot next(int timeoutMillis) throws InterruptedException;

    @Override
    void close();
}
