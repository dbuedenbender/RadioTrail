package io.github.dbuedenbender.radiotrail.ui.widgets;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.Locale;
import javafx.scene.control.ButtonBar.ButtonData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DialogsTest {

    private final Locale original = I18n.locale();

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    @Test
    void buttonsFollowTheLanguageOfTheUi() {
        I18n.use(Locale.ENGLISH);
        assertEquals("Cancel", Dialogs.cancel().getText());
        I18n.use(Locale.GERMAN);
        assertEquals("Abbrechen", Dialogs.cancel().getText());
    }

    @Test
    void buttonsKeepTheirRole() {
        assertEquals(ButtonData.OK_DONE, Dialogs.ok().getButtonData());
        assertEquals(ButtonData.CANCEL_CLOSE, Dialogs.cancel().getButtonData());
    }
}
