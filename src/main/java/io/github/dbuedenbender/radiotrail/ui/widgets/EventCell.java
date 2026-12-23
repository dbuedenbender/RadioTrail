package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.events.Event;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.text.Text;

/** One event in a list: dot, time and the message, wrapped to the width of the list. */
public final class EventCell extends ListCell<Event> {

    /** Dot, time, gaps, cell padding and scroll bar. */
    private static final double RESERVED_WIDTH = 210;

    private final Region dot = new Region();
    private final Label time = new Label();
    private final Text message = new Text();
    private final HBox row = new HBox(10, dot, time, message);

    public EventCell(ListView<Event> list) {
        dot.getStyleClass().add("event-dot");
        time.getStyleClass().add("kv-key");
        time.setMinWidth(Region.USE_PREF_SIZE);
        message.getStyleClass().add("event-message");
        message.wrappingWidthProperty().bind(list.widthProperty().subtract(RESERVED_WIDTH));
        row.setAlignment(Pos.CENTER_LEFT);
    }

    @Override
    protected void updateItem(Event event, boolean empty) {
        super.updateItem(event, empty);
        if (empty || event == null) {
            setGraphic(null);
            return;
        }
        Styles.exclusive(dot, event.problem() ? "problem" : "all-clear", "problem", "all-clear");
        time.setText(Ui.dateTime(event.time(), "fmt.dateTime"));
        message.setText(I18n.t(event.message()));
        setGraphic(row);
    }
}
