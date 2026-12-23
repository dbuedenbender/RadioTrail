package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;

/**
 * Buttons and short messages in the language of the UI. JavaFX takes the texts of {@link ButtonType#OK} and
 * {@link ButtonType#CANCEL} and the default titles from the JVM locale, which the language switch does not change.
 */
final class Dialogs {

    private Dialogs() {
    }

    static ButtonType ok() {
        return new ButtonType(I18n.t("dialog.ok"), ButtonData.OK_DONE);
    }

    static ButtonType cancel() {
        return new ButtonType(I18n.t("dialog.cancel"), ButtonData.CANCEL_CLOSE);
    }

    /** @param anchor any node in the window (for the dialog owner) */
    static void inform(Node anchor, String title, String text) {
        alert(Alert.AlertType.INFORMATION, anchor, title, text, ok()).showAndWait();
    }

    /**
     * @param anchor any node in the window (for the dialog owner)
     * @return true if the user agrees
     */
    static boolean confirm(Node anchor, String title, String text) {
        ButtonType ok = ok();
        return alert(Alert.AlertType.CONFIRMATION, anchor, title, text, ok, cancel())
                .showAndWait().filter(ok::equals).isPresent();
    }

    private static Alert alert(Alert.AlertType type, Node anchor, String title, String text, ButtonType... buttons) {
        Alert alert = new Alert(type, text, buttons);
        alert.initOwner(anchor.getScene().getWindow());
        alert.setTitle(title);
        alert.setHeaderText(null);
        return alert;
    }
}
