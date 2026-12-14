package io.github.dbuedenbender.radiotrail.gnss;

/** Orbit type of a satellite: determines whether it moves across the sky or stays (almost) in one place. */
public enum Orbit {
    /** Medium Earth orbit: crosses the sky within a few hours. */
    MEO,
    /** Inclined geosynchronous orbit: traces a daily figure eight over a region. */
    IGSO,
    /** Geostationary: fixed in the sky. */
    GEO,
    UNKNOWN;

    /**
     * Orbit type from system and number. GPS, GLONASS and Galileo only use medium orbits, SBAS is
     * geostationary. For BeiDou the PRN assignment as of 2025 applies; numbers that cannot be assigned reliably
     * remain {@link #UNKNOWN}.
     */
    public static Orbit of(Satellite s) {
        return switch (s.constellation()) {
            case Satellite.GPS, Satellite.GLONASS, Satellite.GALILEO -> MEO;
            case Satellite.SBAS -> GEO;
            case Satellite.BEIDOU -> beidou(s.id() > 400 ? s.id() - 400 : s.id() - 200);
            default -> UNKNOWN;
        };
    }

    private static Orbit beidou(int prn) {
        if (prn >= 1 && prn <= 5 || prn >= 59 && prn <= 63) {
            return GEO;
        }
        if (prn >= 6 && prn <= 10 || prn == 13 || prn == 16 || prn >= 38 && prn <= 40) {
            return IGSO;
        }
        if (prn == 11 || prn == 12 || prn == 14 || prn >= 19 && prn <= 30 || prn >= 32 && prn <= 37
                || prn >= 41 && prn <= 46) {
            return MEO;
        }
        return UNKNOWN;
    }
}
