package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Band;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Advice;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Hump;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Kind;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.util.List;
import java.util.function.IntConsumer;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Shows which channels are busy and which one to choose in the router. */
public final class WifiChannelPane extends VBox {

    private final ToggleGroup bands = new ToggleGroup();
    private final HBox bandRow = new HBox(8);
    private final VBox adviceCard = new VBox(6);
    private final Label headline = new Label();
    private final Label reason = new Label();
    private final Label comparison = new Label(I18n.t("wifi.channel.note24"));
    private final Label note = new Label(I18n.t("wifi.channel.note"));
    private final WifiSpectrum spectrum;
    private List<Hump> humps = List.of();
    private WifiSnapshot snapshot;
    private int selected;
    /** null as long as the user has not chosen a band. */
    private Band chosen;

    /** @param onSelect number of the clicked access point */
    public WifiChannelPane(IntConsumer onSelect) {
        spectrum = new WifiSpectrum(onSelect);
        setSpacing(12);
        bandRow.setAlignment(Pos.CENTER_LEFT);
        for (Band band : Band.values()) {
            ToggleButton button = new ToggleButton();
            button.setUserData(band);
            button.setToggleGroup(bands);
            button.getStyleClass().add("segment");
            button.setMinWidth(USE_PREF_SIZE);
            button.setTooltip(Ui.tooltip(I18n.t("wifi.channel.band.tip", WifiChannels.bandName(band))));
            button.setOnAction(e -> {
                button.setSelected(true);
                chosen = band;
                update();
            });
            bandRow.getChildren().add(button);
        }
        Label title = new Label(I18n.t("wifi.channel.card"));
        title.getStyleClass().add("card-title");
        headline.getStyleClass().add("contact-title");
        comparison.getStyleClass().add("hint");
        note.getStyleClass().add("hint");
        bandRow.getChildren().add(note);
        for (Label label : List.of(headline, reason, comparison, note)) {
            label.setWrapText(true);
            label.setMinHeight(USE_PREF_SIZE);
        }
        adviceCard.getStyleClass().addAll("card", "channel-advice");
        adviceCard.getChildren().addAll(title, headline, reason, comparison);
        adviceCard.setMinHeight(USE_PREF_SIZE);
        StackPane spectrumCard = new StackPane(spectrum);
        spectrumCard.getStyleClass().addAll("card", "channel-spectrum");
        VBox.setVgrow(spectrumCard, Priority.ALWAYS);
        getChildren().addAll(bandRow, adviceCard, spectrumCard);
        update();
    }

    /**
     * @param snapshot latest scan, null before the first one
     * @param contacts access points of the last hour; only visible ones count
     * @param selected number of the selected access point, 0 = none
     */
    public void show(WifiSnapshot snapshot, List<WifiContact> contacts, int selected) {
        this.snapshot = snapshot;
        humps = WifiChannels.humps(contacts, snapshot == null ? null : snapshot.connection());
        this.selected = selected;
        update();
    }

    private void update() {
        Band band = chosen != null ? chosen : WifiChannels.defaultBand(humps);
        for (var toggle : bands.getToggles()) {
            Band b = (Band) toggle.getUserData();
            ((ToggleButton) toggle).setText(I18n.t("wifi.channel.band", WifiChannels.bandName(b),
                    Long.toString(WifiChannels.count(humps, b))));
            toggle.setSelected(b == band);
        }
        Advice advice = WifiChannels.advice(humps, band);
        boolean nothing = humps.isEmpty();
        headline.setText(nothing ? WifiChannels.nothingTitle(snapshot) : WifiChannels.headline(advice));
        reason.setText(nothing ? WifiChannels.nothingReason(snapshot) : WifiChannels.reason(advice));
        note.setVisible(advice.kind() != Kind.EMPTY);
        boolean compared = band == Band.GHZ_24 && advice.kind() != Kind.EMPTY;
        comparison.setVisible(compared);
        comparison.setManaged(compared);
        Styles.exclusive(adviceCard, switch (advice.kind()) {
            case KEEP -> advice.busy() ? "busy" : "good";
            case CHANGE, CHOOSE -> "better";
            case EMPTY -> null;
        }, "good", "busy", "better");
        spectrum.show(band, humps.stream().filter(h -> h.band() == band).toList(), WifiChannels.axis(humps, advice),
                advice.recommended(), selected);
    }
}
