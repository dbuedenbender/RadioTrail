package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;

/** Shared UI helpers: tooltips, key/value rows and formatting. */
public final class Ui {

    private Ui() {
    }

    public static Tooltip tooltip(String text) {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(380);
        return tooltip;
    }

    /** Sets the tooltip from the key if there is a text for it. */
    public static void tip(Node node, String key) {
        String text = I18n.opt(key);
        if (text == null) {
            return;
        }
        if (node instanceof Control control) {
            control.setTooltip(tooltip(text));
        } else {
            Tooltip.install(node, tooltip(text));
        }
    }

    /** Row "label  value"; label and tooltip ({@code key + ".tip"}) come from the translation. */
    public static void keyValueRow(GridPane grid, String key, String value) {
        Label name = new Label(I18n.t(key));
        name.setUserData(key);
        name.getStyleClass().add("kv-key");
        name.setMinWidth(Region.USE_PREF_SIZE);
        tip(name, key + ".tip");
        Label text = new Label(value);
        text.getStyleClass().add("kv-value");
        text.setWrapText(true);
        // grow with the wrapped text at the actual width; otherwise long values are cut off with "…"
        text.widthProperty().addListener(o -> fitHeight(text));
        text.textProperty().addListener(o -> fitHeight(text));
        grid.addRow(grid.getRowCount(), name, text);
    }

    /**
     * Shows the rows (key → value). If the keys are the same as before, only the values change: new labels would
     * start with one line and jump to their wrapped height on every update.
     */
    public static void keyValueRows(GridPane grid, List<Map.Entry<String, String>> rows) {
        List<Node> children = grid.getChildren();
        boolean sameKeys = children.size() == 2 * rows.size();
        for (int i = 0; sameKeys && i < rows.size(); i++) {
            sameKeys = rows.get(i).getKey().equals(children.get(2 * i).getUserData());
        }
        if (sameKeys) {
            for (int i = 0; i < rows.size(); i++) {
                ((Label) children.get(2 * i + 1)).setText(rows.get(i).getValue());
            }
        } else {
            children.clear();
            rows.forEach(row -> keyValueRow(grid, row.getKey(), row.getValue()));
        }
    }

    private static void fitHeight(Label label) {
        if (label.getWidth() > 0) {
            label.setMinHeight(label.prefHeight(label.getWidth()));
        }
    }

    public static String duration(Duration d) {
        if (d == null) {
            return "-";
        }
        long seconds = d.getSeconds();
        if (seconds < 60) {
            return I18n.t("fmt.seconds", String.format("%.1f", d.toMillis() / 1000.0));
        }
        if (seconds < 3600) {
            return I18n.t("fmt.minutes", Long.toString(seconds / 60), String.format("%02d", seconds % 60));
        }
        return I18n.t("fmt.hours", Long.toString(seconds / 3600), String.format("%02d", seconds / 60 % 60),
                String.format("%02d", seconds % 60));
    }

    /** Date/time in local time with the pattern from the translation (e.g. "fmt.dateTime"). */
    public static String dateTime(Instant instant, String patternKey) {
        return instant == null ? "-"
                : DateTimeFormatter.ofPattern(I18n.t(patternKey), I18n.locale()).withZone(ZoneId.systemDefault()).format(instant);
    }
}
