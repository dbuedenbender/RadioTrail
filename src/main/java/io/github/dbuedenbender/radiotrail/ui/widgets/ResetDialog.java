package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import javafx.scene.Node;

/** Resets the running measurement; asks first if that would delete waypoints, because their notes were typed by hand. */
public final class ResetDialog {

    private ResetDialog() {
    }

    /**
     * @param anchor any node in the window (for the dialog owner)
     * @return false if the user cancelled and nothing was reset
     */
    public static boolean run(Node anchor, PositionModel position) {
        int waypoints = position.waypoints().size();
        if (waypoints > 0
                && !Dialogs.confirm(anchor, I18n.t("primary.reset"), I18n.t("reset.confirm", waypoints))) {
            return false;
        }
        position.resetTrack();
        return true;
    }
}
