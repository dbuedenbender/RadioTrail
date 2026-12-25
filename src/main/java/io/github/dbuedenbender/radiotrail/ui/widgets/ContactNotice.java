package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/** Hint for a new Bluetooth device: text, "Show" and close; takes no keyboard focus. */
public final class ContactNotice extends HBox {

    public ContactNotice(String text, Runnable onShow, Runnable onClose) {
        getStyleClass().addAll("event-notice", "contact-new");
        Region dot = new Region();
        dot.getStyleClass().addAll("contact-dot", "fresh");
        Label message = new Label(text);
        message.setWrapText(true);
        message.setMaxWidth(Double.MAX_VALUE);
        message.setMinHeight(USE_PREF_SIZE);
        HBox.setHgrow(message, Priority.ALWAYS);
        Button show = new Button(I18n.t("ble.notice.show"));
        show.setFocusTraversable(false);
        show.setMinWidth(USE_PREF_SIZE);
        show.setOnAction(e -> onShow.run());
        Button close = new Button("✕");
        close.getStyleClass().add("event-notice-close");
        close.setFocusTraversable(false);
        close.setMinWidth(USE_PREF_SIZE);
        close.setAccessibleText(I18n.t("events.notice.close"));
        close.setOnAction(e -> onClose.run());
        getChildren().addAll(dot, message, show, close);
    }
}
