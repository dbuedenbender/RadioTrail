package io.github.dbuedenbender.radiotrail.cellular;

import java.util.Map;

/**
 * Conversions for cells: channel number → band and frequency (3GPP TS 36.101, 38.104, 25.101, 45.005),
 * timing advance → distance, MCC/MNC → country and network operator.
 */
public final class CellMath {

    /** LTE downlink: band, F_DL_low [MHz], N_Offs-DL, last EARFCN of the band. */
    private static final int[][] LTE_BANDS = {
        {1, 21100, 0, 599}, {2, 19300, 600, 1199}, {3, 18050, 1200, 1949}, {4, 21100, 1950, 2399},
        {5, 8690, 2400, 2649}, {7, 26200, 2750, 3449}, {8, 9250, 3450, 3799}, {12, 7290, 5010, 5179},
        {13, 7460, 5180, 5279}, {14, 7580, 5280, 5379}, {17, 7340, 5730, 5849}, {20, 7910, 6150, 6449},
        {25, 19300, 8040, 8689}, {26, 8590, 8690, 9039}, {28, 7580, 9210, 9659}, {29, 7170, 9660, 9769},
        {30, 23500, 9770, 9869}, {32, 14520, 9920, 10359}, {38, 25700, 37750, 38249}, {40, 23000, 38650, 39649},
        {41, 24960, 39650, 41589}, {42, 34000, 41590, 43589}, {43, 36000, 43590, 45589}, {46, 51500, 46790, 54539},
        {48, 35500, 55240, 56739}, {66, 21100, 66436, 67335}, {71, 6170, 68586, 68935},
    };

    /** Common name per LTE band. */
    private static final Map<Integer, String> LTE_NAMES = Map.ofEntries(
            Map.entry(1, "2100"), Map.entry(3, "1800"), Map.entry(7, "2600"), Map.entry(8, "900"),
            Map.entry(20, "800"), Map.entry(28, "700"), Map.entry(32, "1500"), Map.entry(38, "2600 TDD"),
            Map.entry(40, "2300 TDD"), Map.entry(41, "2500 TDD"), Map.entry(42, "3500"), Map.entry(43, "3700"));

    /** NR downlink: band, lower and upper limit [MHz]; on overlap the first (European) entry wins. */
    private static final int[][] NR_BANDS = {
        {1, 2110, 2170}, {3, 1805, 1880}, {7, 2620, 2690}, {8, 925, 960}, {20, 791, 821}, {28, 758, 803},
        {38, 2570, 2620}, {78, 3300, 3800}, {77, 3300, 4200}, {41, 2496, 2690}, {40, 2300, 2400},
        {75, 1432, 1517}, {258, 24250, 27500}, {257, 26500, 29500},
    };

    private static final Map<String, String> COUNTRIES = Map.ofEntries(
            Map.entry("204", "NL"), Map.entry("206", "BE"), Map.entry("208", "FR"), Map.entry("214", "ES"),
            Map.entry("222", "IT"), Map.entry("228", "CH"), Map.entry("230", "CZ"), Map.entry("232", "AT"),
            Map.entry("234", "GB"), Map.entry("235", "GB"), Map.entry("238", "DK"), Map.entry("240", "SE"),
            Map.entry("242", "NO"), Map.entry("244", "FI"), Map.entry("260", "PL"), Map.entry("262", "DE"),
            Map.entry("270", "LU"), Map.entry("272", "IE"), Map.entry("310", "US"), Map.entry("311", "US"));

    private static final Map<String, String> OPERATORS = Map.ofEntries(
            Map.entry("26201", "Telekom"), Map.entry("26206", "Telekom"), Map.entry("26202", "Vodafone"),
            Map.entry("26204", "Vodafone"), Map.entry("26209", "Vodafone"), Map.entry("26203", "o2"),
            Map.entry("26207", "o2"), Map.entry("26208", "o2"), Map.entry("26223", "1&1"),
            Map.entry("23201", "A1"), Map.entry("23203", "Magenta"), Map.entry("23205", "Drei"),
            Map.entry("23210", "Drei"), Map.entry("22801", "Swisscom"), Map.entry("22802", "Sunrise"),
            Map.entry("22803", "Salt"), Map.entry("20404", "Vodafone"), Map.entry("20408", "KPN"),
            Map.entry("20416", "Odido"), Map.entry("27001", "POST"), Map.entry("27077", "Tango"),
            Map.entry("27099", "Orange"));

    private CellMath() {
    }

    /** Downlink frequency in MHz from the channel number; NaN if unknown. */
    public static double downlinkMHz(String technology, Integer channel) {
        if (channel == null || channel < 0) {
            return Double.NaN;
        }
        int n = channel;
        return switch (technology) {
            case Cell.LTE -> {
                for (int[] b : LTE_BANDS) {
                    if (n >= b[2] && n <= b[3]) {
                        yield b[1] / 10.0 + 0.1 * (n - b[2]);
                    }
                }
                yield Double.NaN;
            }
            case Cell.NR -> n < 600_000 ? 0.005 * n
                    : n < 2_016_667 ? 3000 + 0.015 * (n - 600_000)
                    : n <= 3_279_165 ? 24_250.08 + 0.06 * (n - 2_016_667) : Double.NaN;
            case Cell.UMTS -> n >= 10_562 && n <= 10_838 ? n / 5.0 // Band I
                    : n >= 2937 && n <= 3088 ? 340 + n / 5.0       // Band VIII
                    : n >= 1162 && n <= 1513 ? 1575 + n / 5.0      // Band III
                    : Double.NaN;
            case Cell.GSM -> n <= 124 ? 935 + 0.2 * n
                    : n >= 975 && n <= 1023 ? 935 + 0.2 * (n - 1024)
                    : n >= 512 && n <= 885 ? 1805.2 + 0.2 * (n - 512) : Double.NaN;
            default -> Double.NaN;
        };
    }

    /** Band as text, e.g. "B20 (800)", "n78 (3500)", "I (2100)"; null if unknown. */
    public static String band(String technology, Integer channel) {
        double f = downlinkMHz(technology, channel);
        if (Double.isNaN(f)) {
            return null;
        }
        switch (technology) {
            case Cell.LTE -> {
                for (int[] b : LTE_BANDS) {
                    if (channel >= b[2] && channel <= b[3]) {
                        String name = LTE_NAMES.get(b[0]);
                        return "B" + b[0] + " (" + (name != null ? name : Math.round(f)) + ")";
                    }
                }
                return null;
            }
            case Cell.NR -> {
                for (int[] b : NR_BANDS) {
                    if (f >= b[1] && f <= b[2]) {
                        return "n" + b[0] + " (" + Math.round(f) + ")";
                    }
                }
                return Math.round(f) + " MHz";
            }
            case Cell.UMTS -> {
                return f > 2000 ? "I (2100)" : f > 1700 ? "III (1800)" : "VIII (900)";
            }
            case Cell.GSM -> {
                return f > 1700 ? "DCS 1800" : "GSM 900";
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * Distance from the timing advance (round trip halved); NaN if not reported.
     * GSM: bit periods of 3.69 µs = 553.5 m; LTE: steps of 16 Ts = 78.12 m; NR: nanoseconds.
     */
    /**
     * The cell with placeholder and out-of-range values replaced by null. Modems report e.g. 0x0FFFFFFF as cell ID,
     * 65535 as area code or a maximum timing advance for neighbor cells and without registration.
     */
    public static Cell plausible(Cell c) {
        return new Cell(c.serving(), c.technology(), c.providerId(), identity(c.cellId()),
                c.areaCode() == null || identity(c.areaCode().longValue()) == null || c.areaCode() == 0xFFFE ? null
                        : c.areaCode(),
                physicalId(c.technology(), c.physicalId()),
                c.channel() == null || c.channel() < 0 || identity(c.channel().longValue()) == null ? null : c.channel(),
                within(c.signalDbm(), -160, -20), within(c.qualityDb(), -43, 20), within(c.snrDb(), -50, 50),
                timingAdvance(c.technology(), c.timingAdvance()), c.latitude(), c.longitude());
    }

    /** All bits set (16, 24, 28, 32 or 36 bits) or negative: no identity. */
    private static Long identity(Long id) {
        if (id == null || id < 0) {
            return null;
        }
        for (int bits : new int[] {16, 24, 28, 31, 32, 36}) {
            if (id == (1L << bits) - 1) {
                return null;
            }
        }
        return id;
    }

    private static Integer physicalId(String technology, Integer id) {
        int max = switch (technology) {
            case Cell.LTE -> 503;
            case Cell.NR -> 1007;
            case Cell.UMTS -> 511;
            case Cell.TDSCDMA -> 127;
            default -> Integer.MAX_VALUE - 1;
        };
        return id == null || id < 0 || id > max ? null : id;
    }

    /** Largest timing advance per 3GPP (GSM 63, LTE 1282, NR 3846); above that the value is a placeholder. */
    private static Integer timingAdvance(String technology, Integer ta) {
        int max = switch (technology) {
            case Cell.GSM -> 63;
            case Cell.LTE -> 1282;
            case Cell.NR -> 3846;
            default -> -1;
        };
        return ta == null || ta < 0 || ta > max ? null : ta;
    }

    private static Double within(Double value, double min, double max) {
        return value == null || Double.isNaN(value) || value < min || value > max ? null : value;
    }

    public static double timingAdvanceMeters(String technology, Integer ta) {
        if (ta == null || ta < 0) {
            return Double.NaN;
        }
        return switch (technology) {
            case Cell.GSM -> ta * 553.5;
            case Cell.LTE -> ta * 78.12;
            case Cell.NR -> ta * 0.149_896;
            default -> Double.NaN;
        };
    }

    /** "Telekom (DE)" or "26299 (DE)" or the ID itself; null for an empty ID. */
    public static String operator(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            return null;
        }
        String id = providerId.trim();
        String name = OPERATORS.get(id);
        String country = id.length() >= 3 ? COUNTRIES.get(id.substring(0, 3)) : null;
        return (name != null ? name : formatPlmn(id)) + (country != null ? " (" + country + ")" : "");
    }

    /** "26201" → "262-01"; a three-digit MNC stays three digits. */
    static String formatPlmn(String id) {
        return id.length() >= 5 && id.chars().allMatch(Character::isDigit) ? id.substring(0, 3) + "-" + id.substring(3) : id;
    }
}
