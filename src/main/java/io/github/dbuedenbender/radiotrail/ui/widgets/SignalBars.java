package io.github.dbuedenbender.radiotrail.ui.widgets;

import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** Four bars of increasing height, as known from phones. */
public final class SignalBars extends HBox {

    private static final int COUNT = 4;
    private static final String EMPTY = "#dbe2ea";

    public SignalBars() {
        super(2);
        setAlignment(Pos.BOTTOM_LEFT);
        setMaxHeight(USE_PREF_SIZE);
        for (int i = 0; i < COUNT; i++) {
            Region bar = new Region();
            double height = 5 + 3.0 * i;
            bar.setMinSize(4, height);
            bar.setMaxSize(4, height);
            getChildren().add(bar);
        }
    }

    /** @param filled 0 to 4 */
    public void show(int filled, String color) {
        for (int i = 0; i < COUNT; i++) {
            getChildren().get(i).setStyle("-fx-background-radius: 1; -fx-background-color: "
                    + (i < filled ? color : EMPTY) + ";");
        }
    }
}
