package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import java.time.Instant;
import java.util.Optional;
import javafx.scene.Node;
import javafx.scene.control.TextInputDialog;

/** Marks the current position with an optional note. */
public final class WaypointDialog {

    private WaypointDialog() {
    }

    /** For views that show the running measurement. */
    public static void run(Node anchor, PositionModel position) {
        run(anchor, position, null);
    }

    /**
     * @param anchor any node in the window (for the dialog owner)
     * @param opened recording shown instead of the running measurement, null if there is none: the user is then told
     *               where the waypoint went, because it does not appear on the map
     */
    public static void run(Node anchor, PositionModel position, Recording opened) {
        // Before the dialog: the user keeps moving while typing, and the position may get lost
        Fix here = position.currentFix();
        Instant time = Instant.now();
        if (here == null) {
            Dialogs.inform(anchor, I18n.t("waypoint.title"), I18n.t("waypoint.noPosition"));
            return;
        }
        Optional<String> note = askNote(anchor);
        if (note.isEmpty()) {
            return;
        }
        position.addWaypoint(here, time, note.get());
        if (opened != null) {
            Dialogs.inform(anchor, I18n.t("waypoint.title"), I18n.t("waypoint.addedToRunning", opened.name()));
        }
    }

    private static Optional<String> askNote(Node anchor) {
        TextInputDialog dialog = new TextInputDialog();
        dialog.initOwner(anchor.getScene().getWindow());
        dialog.setTitle(I18n.t("waypoint.title"));
        dialog.setHeaderText(null);
        dialog.setContentText(I18n.t("waypoint.note"));
        dialog.getDialogPane().getButtonTypes().setAll(Dialogs.ok(), Dialogs.cancel());
        return dialog.showAndWait();
    }
}
