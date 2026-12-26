package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter.Status;
import io.github.dbuedenbender.radiotrail.ui.present.RadarLayout;
import io.github.dbuedenbender.radiotrail.ui.present.RadarLayout.Blip;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.LegendEntry;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.Look;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.Ring;

import java.util.List;
import java.util.function.IntConsumer;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

/** Radar of the devices around the laptop. A click selects a device; the meaning is explained by the legend. */
public final class ContactRadar extends StackPane {

    private final RadarCanvas canvas;

    /**
     * @param onSelect number of the clicked device
     * @param onOpen   number of the double-clicked device
     */
    public ContactRadar(IntConsumer onSelect, IntConsumer onOpen) {
        canvas = new RadarCanvas(RadarLayout.RINGS.stream()
                .map(meters -> new Ring(meters + " m", RadarLayout.radius(meters))).toList(), onSelect, onOpen);
        getChildren().add(canvas);
    }

    public void show(List<Blip> blips, int selected) {
        canvas.show(blips.stream().map(ContactRadar::blip).toList(), legend(), selected);
    }

    private static RadarCanvas.Blip blip(Blip b) {
        boolean important = b.status() != Status.OTHER;
        // beacons and trackers are diamonds, all others dots
        Look look = new Look(color(b.status()), important ? 6 : 4.5, b.beacon(), b.status() == Status.FRESH, false);
        return new RadarCanvas.Blip(b.number(), b.label(), look, b.x(), b.y(), b.tailX(), b.tailY(), b.opacity(),
                important || b.nearby(), important);
    }

    private static List<LegendEntry> legend() {
        return List.of(entry("ble.legend.new", Status.FRESH, false), entry("ble.legend.watched", Status.WATCHED, false),
                entry("ble.legend.named", Status.KNOWN, false), entry("ble.legend.other", Status.OTHER, false),
                entry("ble.legend.beacon", Status.OTHER, true));
    }

    private static LegendEntry entry(String key, Status status, boolean diamond) {
        return new LegendEntry(I18n.t(key), new Look(color(status), 5, diamond, false, false));
    }

    private static Color color(Status status) {
        return switch (status) {
            case FRESH -> Color.web("#fbbf24");
            case WATCHED -> Color.web("#60a5fa");
            case KNOWN -> Color.web("#5eead4");
            case OTHER -> Color.web("#94a3b8");
        };
    }
}
