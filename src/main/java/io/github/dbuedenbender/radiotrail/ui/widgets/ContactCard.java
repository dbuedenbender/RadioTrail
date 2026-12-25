package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;
import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactIdentity;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter;

import java.time.Instant;
import java.util.StringJoiner;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The selected device: name it, follow it, find it. */
public final class ContactCard extends VBox {

    /** What the user can do with the selected device. */
    public interface Actions {
        void rename(int number, String name);

        void watch(int number, boolean watched);

        void find(int number);
    }

    private final Actions actions;
    private final Label title = new Label();
    private final Label facts = new Label();
    private final Label recognition = new Label();
    private final Tooltip recognitionTip = Ui.tooltip("");
    private final TextField name = new TextField();
    private final ToggleButton watch = new ToggleButton();
    private final Button find = new Button(I18n.t("ble.contact.find"));
    private final HBox buttons;
    private final HBox nameRow;
    private int number;
    /** Name as shown last; only a different text is a change by the user. */
    private String shownName = "";

    public ContactCard(Actions actions) {
        this.actions = actions;
        getStyleClass().add("card");
        setSpacing(9);
        // constant height: otherwise the list above would jump on the first click
        setMinHeight(212);
        title.getStyleClass().add("contact-title");
        facts.getStyleClass().add("hint");
        recognition.getStyleClass().add("hint");
        recognition.setTooltip(recognitionTip);
        for (Label label : new Label[] {facts, recognition}) {
            label.setWrapText(true);
            label.setMinHeight(Region.USE_PREF_SIZE);
        }
        name.setPromptText(I18n.t("ble.contact.name.prompt"));
        Ui.tip(name, "ble.contact.name.tip");
        name.setOnAction(e -> save());
        // clicking elsewhere saves as well: nobody expects a typed name to vanish
        name.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                save();
            }
        });
        HBox.setHgrow(name, Priority.ALWAYS);
        Button save = new Button(I18n.t("ble.contact.name.save"));
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(e -> save());
        nameRow = new HBox(8, name, save);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        watch.getStyleClass().add("watch-button");
        watch.setOnAction(e -> actions.watch(number, watch.isSelected()));
        Ui.tip(watch, "ble.contact.watch.tip");
        find.getStyleClass().add("primary");
        find.setOnAction(e -> actions.find(number));
        Ui.tip(find, "ble.contact.find.tip");
        buttons = new HBox(8, watch, find);
        getChildren().addAll(title, facts, nameRow, buttons, recognition);
        show(null, 0, true, Instant.now());
    }

    private void save() {
        String text = name.getText();
        if (number != 0 && !text.equals(shownName)) {
            shownName = text;
            actions.rename(number, text);
        }
    }

    /**
     * @param c        null = nothing selected
     * @param previous number under which {@code c} was selected; differs from its own if it was merged into another
     * @param saved    names given by the user are on disk
     */
    public void show(BleContact c, int previous, boolean saved, Instant now) {
        if (c != null && previous == number) {
            number = c.number(); // still the same device: a name being typed stays
        }
        boolean any = c != null;
        for (Region region : new Region[] {nameRow, buttons, recognition}) {
            region.setVisible(any);
            region.setManaged(any);
        }
        if (!any) {
            save();
            number = 0;
            title.setText(I18n.t("ble.detail.none"));
            facts.setText(I18n.t("ble.contact.noneHint"));
            return;
        }
        if (c.number() != number) {
            // a name being typed belongs to the previous device
            save();
            number = c.number();
            showName(c);
        } else if (name.getText().equals(shownName)) {
            showName(c);
        }
        title.setText(ContactPresenter.label(c));
        facts.setText(facts(c, now));
        watch.setSelected(c.watched());
        watch.setText(I18n.t(c.watched() ? "ble.contact.watching" : "ble.contact.watch"));
        recognition.setText(I18n.t(c.identity().label()) + ": "
                + I18n.t(c.identity() == ContactIdentity.SESSION ? "ble.contact.sessionName"
                : saved ? "ble.contact.savedName" : "ble.contact.unsavedName"));
        String explanation = ContactPresenter.recognition(c);
        if (!explanation.equals(recognitionTip.getText())) {
            recognitionTip.setText(explanation);
        }
    }

    private void showName(BleContact c) {
        shownName = c.customName() == null ? "" : c.customName();
        if (!shownName.equals(name.getText())) {
            name.setText(shownName);
        }
    }

    private static String facts(BleContact c, Instant now) {
        BleDevice d = c.device();
        StringJoiner line = new StringJoiner("  ·  ");
        line.add(c.callsign());
        line.add(ContactPresenter.type(d));
        if (d.manufacturer() != null && !ContactPresenter.type(d).contains(d.manufacturer())) {
            line.add(d.manufacturer());
        }
        return line + "\n" + I18n.t("ble.contact.facts", Integer.toString(d.rssi()),
                I18n.format("%.1f", d.estimatedDistanceMeters()), ContactPresenter.age(c.lastSeen(), now),
                Ui.dateTime(c.firstSeen(), "fmt.time"));
    }
}
