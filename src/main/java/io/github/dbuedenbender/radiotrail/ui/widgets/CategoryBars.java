package io.github.dbuedenbender.radiotrail.ui.widgets;

import java.util.Map;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Horizontal two-part bars per category with label and count.
 * Replaces the StackedBarChart, whose CategoryAxis loses its labels
 * when it is updated in a tab that is not visible.
 */
public final class CategoryBars extends VBox {

    private static final double LABEL_WIDTH = 180;
    private static final double TOTAL_WIDTH = 40;

    private final VBox rows = new VBox(6);
    private final Label legendFirst = new Label();
    private final Label legendSecond = new Label();

    public CategoryBars(String title) {
        setSpacing(10);
        getStyleClass().addAll("card", "category-bars");
        Label heading = new Label(title);
        heading.getStyleClass().add("card-title");
        HBox legend = new HBox(16, legendItem(legendFirst, "bar-first"), legendItem(legendSecond, "bar-second"));
        legend.setAlignment(Pos.CENTER_LEFT);
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        getChildren().addAll(heading, rows, spacer, legend);
    }

    private static HBox legendItem(Label label, String styleClass) {
        Region swatch = new Region();
        swatch.getStyleClass().addAll("bar-swatch", styleClass);
        HBox item = new HBox(6, swatch, label);
        item.setAlignment(Pos.CENTER_LEFT);
        return item;
    }

    /**
     * @param counts category → {first share, second share}, in display order
     */
    public void show(Map<String, int[]> counts, String firstName, String secondName) {
        legendFirst.setText(firstName);
        legendSecond.setText(secondName);
        int max = counts.values().stream().mapToInt(v -> v[0] + v[1]).max().orElse(1);
        rows.getChildren().clear();
        counts.forEach((name, values) -> rows.getChildren().add(row(name, values, Math.max(1, max))));
    }

    private static HBox row(String name, int[] values, int max) {
        Label label = new Label(name);
        label.setMinWidth(LABEL_WIDTH);
        label.setPrefWidth(LABEL_WIDTH);
        label.setMaxWidth(LABEL_WIDTH);
        label.setAlignment(Pos.CENTER_RIGHT);
        label.setTextOverrun(OverrunStyle.ELLIPSIS);
        label.setTooltip(Ui.tooltip(name));

        HBox track = new HBox();
        track.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(track, Priority.ALWAYS);
        track.setMinWidth(0);
        Region first = segment("bar-first");
        Region second = segment("bar-second");
        // keep room for the count at the end of the bar
        first.prefWidthProperty().bind(track.widthProperty().subtract(TOTAL_WIDTH).multiply(values[0] / (double) max));
        second.prefWidthProperty().bind(track.widthProperty().subtract(TOTAL_WIDTH).multiply(values[1] / (double) max));
        Label total = new Label(Integer.toString(values[0] + values[1]));
        total.getStyleClass().add("bar-total");
        total.setPadding(new javafx.geometry.Insets(0, 0, 0, 6));
        total.setMinWidth(Region.USE_PREF_SIZE);
        track.getChildren().addAll(first, second, total);

        HBox row = new HBox(10, label, track);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Region segment(String styleClass) {
        Region r = new Region();
        r.getStyleClass().addAll("bar-segment", styleClass);
        r.setMinWidth(0);
        r.setPrefHeight(18);
        r.setMinHeight(18);
        return r;
    }
}
