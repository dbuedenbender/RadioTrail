package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.location.PositionSource;
import javafx.scene.Node;

/** Shared helpers for the CSS classes from app.css. */
public final class Styles {

    private Styles() {
    }

    /** Sets exactly one of the given classes; the others are removed. */
    public static void exclusive(Node node, String active, String... all) {
        node.getStyleClass().removeAll(all);
        if (active != null) {
            node.getStyleClass().add(active);
        }
    }

    /** Traffic-light colours for signal levels: 0 very good, 1 fair, 2 weak, 3 poor. */
    public static final String GOOD = "#388e3c";
    public static final String FAIR = "#c79100";
    public static final String WEAK = "#f57c00";
    public static final String BAD = "#d32f2f";

    public static String levelColor(int level) {
        return switch (level) {
            case 0 -> GOOD;
            case 1 -> FAIR;
            case 2 -> WEAK;
            default -> BAD;
        };
    }

    /** RSSI (Wi-Fi, Bluetooth): green from -60 dBm, yellow down to -70, orange down to -80, otherwise red. */
    public static String rssiColor(int dBm) {
        return levelColor(dBm >= -60 ? 0 : dBm >= -70 ? 1 : dBm >= -80 ? 2 : 3);
    }

    /** GNSS signal-to-noise ratio: green from 40 dB-Hz, yellow from 30, orange from 20, otherwise red. */
    public static String snrColor(double dbHz) {
        return levelColor(dbHz >= 40 ? 0 : dbHz >= 30 ? 1 : dbHz >= 20 ? 2 : 3);
    }

    /** Colour code by position source: "satellite", "wifi" or "other". */
    public static String sourceKind(PositionSource source) {
        if (source == PositionSource.SATELLITE) {
            return "satellite";
        }
        return source == PositionSource.WIFI ? "wifi" : "other";
    }
}
