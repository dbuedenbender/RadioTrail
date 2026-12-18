package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.cellular.Cell;
import io.github.dbuedenbender.radiotrail.cellular.CellularSnapshot;
import io.github.dbuedenbender.radiotrail.cellular.ModemInfo;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

/** Display values for the cellular page: state texts, signal rating and summary. */
public final class CellularPresenter {

    private CellularPresenter() {
    }

    /** Hint or summary below the cards; empty as long as the modem is missing. */
    public static String summary(CellularSnapshot s, int sightings) {
        if (s.modem() == null) {
            return "";
        }
        if (s.modem().simIccId() == null) {
            // some modems report cells without SIM; the count belongs to them as well
            return s.cellsReported() && !s.cells().isEmpty()
                    ? I18n.t("cell.hint.noSim") + "\n" + cellSummary(s, sightings)
                    : I18n.t("cell.hint.noSim");
        }
        if (Boolean.FALSE.equals(s.modem().radioOn())) {
            return I18n.t("cell.hint.radioOff");
        }
        if (!s.cellsReported()) {
            return I18n.t("cell.hint.noCells");
        }
        return cellSummary(s, sightings);
    }

    private static String cellSummary(CellularSnapshot s, int sightings) {
        long serving = s.cells().stream().filter(Cell::serving).count();
        long technologies = s.cells().stream().map(Cell::technology).distinct().count();
        return I18n.t("cell.summary", Integer.toString(s.cells().size()), Long.toString(serving),
                Long.toString(technologies)) + I18n.t("summary.sightings", Integer.toString(sightings));
    }

    /** Measured quantity for "Signal" per technology. */
    public static String signalName(String technology) {
        return switch (technology) {
            case Cell.LTE, Cell.NR -> "RSRP";
            case Cell.UMTS, Cell.TDSCDMA -> "RSCP";
            case Cell.CDMA -> "Pilot";
            default -> "RSSI";
        };
    }

    /** Rating (translation key) with the usual thresholds for RSRP or RSSI/RSCP. */
    public static String rating(Cell c) {
        if (c.signalDbm() == null) {
            return "common.unknown";
        }
        double v = c.signalDbm();
        boolean lte = Cell.LTE.equals(c.technology()) || Cell.NR.equals(c.technology());
        double[] limits = lte ? new double[] {-80, -90, -100, -110} : new double[] {-70, -85, -95, -105};
        return v >= limits[0] ? "cell.rating.excellent" : v >= limits[1] ? "cell.rating.good"
                : v >= limits[2] ? "cell.rating.fair" : v >= limits[3] ? "cell.rating.poor" : "cell.rating.none";
    }

    /** Traffic-light level for the rating: 0 very good/good, 1 fair, 2 weak, 3 barely any reception. */
    public static int ratingLevel(Cell c) {
        return switch (rating(c)) {
            case "cell.rating.excellent", "cell.rating.good" -> 0;
            case "cell.rating.fair" -> 1;
            case "cell.rating.poor" -> 2;
            default -> 3;
        };
    }

    /** NetworkDeviceStatus: 0 not ready, 1 ready, 2 no SIM … */
    public static String modemStatus(int status) {
        return switch (status) {
            case 0 -> I18n.t("cell.status.notReady");
            case ModemInfo.STATUS_READY -> I18n.t("cell.status.ready");
            case ModemInfo.STATUS_NO_SIM -> I18n.t("cell.status.noSim");
            case 3 -> I18n.t("cell.status.badSim");
            case 4 -> I18n.t("cell.status.hardware");
            case 5 -> I18n.t("cell.status.notActivated");
            case 6 -> I18n.t("cell.status.locked");
            case 7 -> I18n.t("cell.status.blocked");
            default -> I18n.t("common.unknown");
        };
    }

    /** NetworkRegistrationState: 0 none, 1 deregistered, 2 searching, 3 home, 4 roaming, 5 partner, 6 denied. */
    public static String registration(int state) {
        return switch (state) {
            case 0 -> I18n.t("cell.reg.none");
            case 1 -> I18n.t("cell.reg.deregistered");
            case 2 -> I18n.t("cell.reg.searching");
            case 3 -> I18n.t("cell.reg.home");
            case 4 -> I18n.t("cell.reg.roaming");
            case 5 -> I18n.t("cell.reg.partner");
            case 6 -> I18n.t("cell.reg.denied");
            default -> I18n.t("common.unknown");
        };
    }

    /** Radio technologies for the DataClasses bitmask; "unknown" if no known one is set. */
    public static String technologies(int mask) {
        String names = ModemInfo.dataClasses(mask);
        return names != null ? names : I18n.t("common.unknown");
    }
}
