package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot;
import io.github.dbuedenbender.radiotrail.gnss.Satellite;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Display values for the satellite page: status, systems, signal rating, bars and short names. */
public final class SatellitePresenter {

    private SatellitePresenter() {
    }

    /**
     * True only while the snapshot contains current satellite data. In every other state the live views
     * (table, sky plot, summary and bars) must be cleared instead of keeping the last values on screen.
     */
    public static boolean hasLiveData(GnssSnapshot snapshot) {
        return snapshot != null && snapshot.state() == GnssSnapshot.State.RUNNING;
    }

    /** Translation key of the status line for a GNSS state. */
    public static String stateKey(GnssSnapshot.State state) {
        return switch (state) {
            case RUNNING -> "gnss.state.running";
            case WAITING -> "gnss.state.waiting";
            case NOT_ELEVATED -> "gnss.state.notElevated";
            case NO_DEVICE -> "gnss.state.noDevice";
            case ACCESS_DENIED -> "gnss.state.accessDenied";
            case SESSION_REJECTED -> "gnss.state.rejected";
            case ERROR -> "gnss.state.error";
        };
    }

    /** Translation key of the hint below the status line; null hides the hint. */
    public static String hintKey(GnssSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        return switch (snapshot.state()) {
            case NOT_ELEVATED -> "gnss.hint.notElevated";
            case SESSION_REJECTED -> "gnss.hint.rejected";
            case WAITING -> "gnss.hint.waiting";
            case RUNNING -> snapshot.satellites().isEmpty() ? "gnss.hint.noSatellites" : null;
            default -> null;
        };
    }

    /** Used/received per system, e.g. "GPS 6/9  ·  Galileo 4/7"; "–" without satellites. */
    public static String systems(List<Satellite> satellites) {
        Map<String, int[]> perSystem = new TreeMap<>();
        for (Satellite sat : satellites) {
            int[] c = perSystem.computeIfAbsent(sat.constellation(), k -> new int[2]);
            c[0]++;
            if (sat.used()) {
                c[1]++;
            }
        }
        StringBuilder systems = new StringBuilder();
        perSystem.forEach((name, c) -> systems.append(systems.length() == 0 ? "" : "  ·  ")
                .append(Satellite.OTHER.equals(name) ? I18n.t("gnss.constellation.other") : name)
                .append(' ').append(c[1]).append('/').append(c[0]));
        return systems.length() == 0 ? "–" : systems.toString();
    }

    public enum Status {
        USED, RECEIVED, NO_SIGNAL, LOW, UNKNOWN
    }

    /** Below this elevation missing reception is normal (horizon, buildings, terrain). */
    static final double LOW_ELEVATION = 10;

    /** Separates "high in the sky but not getting through" from "too low to be received". */
    public static Status status(Satellite s) {
        if (s.used()) {
            return Status.USED;
        }
        if (s.snr() > 0) {
            return Status.RECEIVED;
        }
        if (!s.hasPosition()) {
            return Status.UNKNOWN;
        }
        return s.elevation() >= LOW_ELEVATION ? Status.NO_SIGNAL : Status.LOW;
    }

    public static String statusKey(Status status) {
        return switch (status) {
            case USED -> "gnss.status.used";
            case RECEIVED -> "gnss.status.received";
            case NO_SIGNAL -> "gnss.status.noSignal";
            case LOW -> "gnss.status.low";
            case UNKNOWN -> "gnss.status.unknown";
        };
    }

    /**
     * Row of the system overview.
     *
     * @param system  name of the system, null = total over all
     * @param meanSnr mean of the received satellites in dB-Hz, NaN without reception
     */
    public record SystemRow(String system, int visible, int received, int used, double meanSnr) {
    }

    /** Visible, received, used and mean SNR per system, followed by the total row. */
    public static List<SystemRow> systemRows(List<Satellite> satellites) {
        Map<String, List<Satellite>> perSystem = new TreeMap<>();
        satellites.forEach(s -> perSystem.computeIfAbsent(s.constellation(), k -> new ArrayList<>()).add(s));
        List<SystemRow> rows = new ArrayList<>();
        perSystem.forEach((name, list) -> rows.add(systemRow(name, list)));
        if (!rows.isEmpty()) {
            rows.add(systemRow(null, satellites));
        }
        return rows;
    }

    private static SystemRow systemRow(String name, List<Satellite> list) {
        return new SystemRow(name, list.size(), (int) list.stream().filter(s -> s.snr() > 0).count(),
                (int) list.stream().filter(Satellite::used).count(),
                list.stream().filter(s -> s.snr() > 0).mapToDouble(Satellite::snr).average().orElse(Double.NaN));
    }

    /** Usual classification of the C/N0 of the strongest satellites (translation key). */
    public static String snrRating(double snr) {
        return snr >= 40 ? "gnss.rating.excellent" : snr >= 33 ? "gnss.rating.good"
                : snr >= 25 ? "gnss.rating.fair" : "gnss.rating.poor";
    }

    /** Bar per satellite with signal, strongest first: {used, received only} in dB-Hz. */
    public static Map<String, int[]> bars(List<Satellite> satellites) {
        Map<String, int[]> bars = new LinkedHashMap<>();
        satellites.stream().filter(s -> s.snr() > 0)
                .sorted(Comparator.comparingDouble(Satellite::snr).reversed())
                .forEach(s -> {
                    int snr = (int) Math.round(s.snr());
                    bars.put(shortName(s) + "  (" + s.constellation() + ")", s.used() ? new int[] {snr, 0}
                            : new int[] {0, snr});
                });
        return bars;
    }

    /** Short name as in NMEA/RINEX: G05, R12, E19, C21, J02, S36, I03. */
    public static String shortName(Satellite s) {
        int id = s.id();
        return switch (s.constellation()) {
            case Satellite.GPS -> String.format("G%02d", id);
            case Satellite.GLONASS -> String.format("R%02d", id - 64);
            case Satellite.GALILEO -> String.format("E%02d", id - 300);
            case Satellite.BEIDOU -> String.format("C%02d", id > 400 ? id - 400 : id - 200);
            case Satellite.QZSS -> String.format("J%02d", id - 192);
            case Satellite.SBAS -> String.format("S%02d", id < 100 ? id + 87 - 100 : id >= 500 ? id - 500 : id - 100);
            case Satellite.NAVIC -> String.format("I%02d", id - 500);
            default -> "#" + id;
        };
    }
}
