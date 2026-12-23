package io.github.dbuedenbender.radiotrail.track;

/** Receives every new entry of the running measurement; called in the service thread or the caller's thread. */
public interface TrackListener {

    void sample(Sample sample);

    void waypoint(Waypoint waypoint);

    /** Distance, samples and waypoints were discarded; a new measurement begins. */
    void reset();
}
