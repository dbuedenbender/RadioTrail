package io.github.dbuedenbender.radiotrail.ui.widgets;

import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.shape.Polygon;
import javafx.scene.paint.Color;

/**
 * Colour bar red - yellow - green with a marker for a DOP value.
 * Logarithmic scale: DOP 1 = far right (green), DOP 5 = middle (yellow), DOP 20 = far left (red).
 */
public final class DopIndicator extends Pane {

    private static final double WIDTH = 120;
    private static final double BAR_HEIGHT = 10;

    private final Polygon marker = new Polygon(0, 0, -5, -6, 5, -6);

    public DopIndicator() {
        Region bar = new Region();
        bar.setPrefSize(WIDTH, BAR_HEIGHT);
        bar.setLayoutY(6);
        bar.setStyle("-fx-background-color: linear-gradient(to right, #d32f2f 0%, #fbc02d 50%, #388e3c 100%);"
                + " -fx-background-radius: 3;");
        marker.setFill(Color.web("#212121"));
        marker.setLayoutY(6);
        getChildren().addAll(bar, marker);
        setPrefSize(WIDTH, 6 + BAR_HEIGHT);
        setMinSize(WIDTH, 6 + BAR_HEIGHT);
        setValue(Double.NaN);
    }

    /** Sets the DOP value; NaN hides the bar. */
    public void setValue(double dop) {
        if (Double.isNaN(dop) || dop <= 0) {
            setVisible(false);
            return;
        }
        setVisible(true);
        marker.setLayoutX(WIDTH * DopScale.position(dop));
    }
}
