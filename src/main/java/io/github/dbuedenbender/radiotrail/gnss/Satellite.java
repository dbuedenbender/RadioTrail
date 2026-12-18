package io.github.dbuedenbender.radiotrail.gnss;

/**
 * A satellite from the fix data of the GNSS driver.
 *
 * @param id            identifier according to the driver (PRN or NMEA numbering)
 * @param constellation system, derived from the number range (see {@link #constellationOf})
 * @param used          is used for the position calculation
 * @param elevation     elevation above the horizon in degrees, NaN if unknown
 * @param azimuth       direction in degrees (0 = north), NaN if unknown
 * @param snr           signal-to-noise ratio in dB-Hz, 0 = not received
 */
public record Satellite(int id, String constellation, boolean used, double elevation, double azimuth, double snr) {

    public static final String GPS = "GPS";
    public static final String SBAS = "SBAS";
    public static final String GLONASS = "GLONASS";
    public static final String GALILEO = "Galileo";
    public static final String BEIDOU = "BeiDou";
    public static final String QZSS = "QZSS";
    public static final String NAVIC = "NavIC";
    public static final String OTHER = "?";

    /**
     * System from the number. Windows does not prescribe a numbering; the ranges follow the common
     * NMEA/chip vendor convention (GPS 1-32, SBAS 33-64 and 120-158, GLONASS 65-96, QZSS 193-202,
     * BeiDou 201-263 or 401-463, Galileo 301-336). Depending on the driver the mapping may differ.
     * 520-558 as SBAS (400 + PRN) is derived from observed sky positions, not documented.
     */
    public static String constellationOf(int id) {
        if (id >= 1 && id <= 32) {
            return GPS;
        }
        if ((id >= 33 && id <= 64) || (id >= 120 && id <= 158) || (id >= 520 && id <= 558)) {
            return SBAS;
        }
        if (id >= 65 && id <= 96) {
            return GLONASS;
        }
        if (id >= 193 && id <= 200) {
            return QZSS;
        }
        if ((id >= 201 && id <= 263) || (id >= 401 && id <= 463)) {
            return BEIDOU;
        }
        if (id >= 301 && id <= 336) {
            return GALILEO;
        }
        if (id >= 501 && id <= 514) {
            return NAVIC;
        }
        return OTHER;
    }

    /**
     * Has a valid position in the sky. Elevation 0 and azimuth 0 is the driver's placeholder for "position unknown",
     * also for satellites it already receives (a real satellite is practically never exactly there).
     */
    public boolean hasPosition() {
        if (elevation == 0 && azimuth == 0) {
            return false;
        }
        return !Double.isNaN(elevation) && !Double.isNaN(azimuth) && elevation >= 0 && elevation <= 90;
    }
}
