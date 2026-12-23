package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.events.Event;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/** Hint for one event: text and close button; takes no keyboard focus. */
public final class EventNotice extends HBox {

    public EventNotice(Event event, Runnable onClose) {
        String kind = event.problem() ? "problem" : "all-clear";
        getStyleClass().addAll("event-notice", kind);
        Region dot = new Region();
        dot.getStyleClass().addAll("event-dot", kind);
        Label message = new Label(I18n.t(event.message()));
        message.setWrapText(true);
        message.setMaxWidth(Double.MAX_VALUE);
        message.setMinHeight(USE_PREF_SIZE);
        HBox.setHgrow(message, Priority.ALWAYS);
        Button close = new Button("✕");
        close.getStyleClass().add("event-notice-close");
        close.setFocusTraversable(false);
        close.setMinWidth(USE_PREF_SIZE);
        close.setAccessibleText(I18n.t("events.notice.close"));
        close.setOnAction(e -> onClose.run());
        Ui.tip(close, "events.notice.close.tip");
        getChildren().addAll(dot, message, close);
    }
}
