package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Help page: sections help.1 ... help.n from the translation. */
public class HelpController {

    @FXML
    private VBox sections;

    @FXML
    private Button copyDiagnostics;

    @FXML
    private void initialize() {
        for (int i = 1; I18n.opt("help." + i + ".title") != null; i++) {
            Label title = new Label(I18n.t("help." + i + ".title"));
            title.getStyleClass().add("help-title");
            Label text = new Label(I18n.t("help." + i + ".text"));
            text.getStyleClass().add("help-text");
            text.setWrapText(true);
            VBox card = new VBox(8, title, text);
            card.getStyleClass().add("card");
            sections.getChildren().add(card);
        }
    }

    @FXML
    private void copyDiagnostics() {
        ClipboardContent content = new ClipboardContent();
        content.putString(Diagnostics.report());
        Clipboard.getSystemClipboard().setContent(content);
        copyDiagnostics.setText(I18n.t("help.diagnostics.copied"));
        PauseTransition pause = new PauseTransition(Duration.seconds(2));
        pause.setOnFinished(event -> copyDiagnostics.setText(I18n.t("help.diagnostics.copy")));
        pause.play();
    }
}
