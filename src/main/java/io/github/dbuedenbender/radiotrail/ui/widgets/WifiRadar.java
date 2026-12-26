package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.ui.present.WifiRadarLayout;
import io.github.dbuedenbender.radiotrail.ui.present.WifiRadarLayout.Blip;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.LegendEntry;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.Look;
import io.github.dbuedenbender.radiotrail.ui.widgets.RadarCanvas.Ring;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

/** Radar of the access points around the laptop. */
public final class WifiRadar extends StackPane {

    private final RadarCanvas canvas;

    /**
     * @param onSelect number of the clicked access point
     * @param onOpen   number of the double-clicked access point
     */
    public WifiRadar(IntConsumer onSelect, IntConsumer onOpen) {
        canvas = new RadarCanvas(WifiRadarLayout.RINGS.stream()
                .map(meters -> new Ring(meters + " m", WifiRadarLayout.radius(meters))).toList(), onSelect, onOpen);
        getChildren().add(canvas);
    }

    /**
     * @param shown      access points to draw; those not visible are left out
     * @param connection null without a connection
     * @param selected   number of the selected access point, 0 = none
     */
    public void show(List<WifiContact> shown, WifiConnection connection, int selected, Instant now) {
        List<Blip> blips = WifiRadarLayout.layout(shown, connection, now);
        canvas.show(blips.stream().map(WifiRadar::blip).toList(),
                legend(blips.stream().anyMatch(b -> !b.distanceKnown())), selected);
    }

    private static RadarCanvas.Blip blip(Blip b) {
        double size = switch (b.status()) {
            case CONNECTED -> 8;
            case OWN_NETWORK -> 6;
            case OTHER -> 4.5;
        };
        Look look = new Look(color(b.status()), size, b.insecure(), b.status() == Status.CONNECTED, !b.distanceKnown());
        return new RadarCanvas.Blip(b.number(), b.label(), look, b.x(), b.y(), Double.NaN, Double.NaN, b.opacity(),
                b.labelled(), b.status() != Status.OTHER);
    }

    private static List<LegendEntry> legend(boolean unknownDistance) {
        List<LegendEntry> legend = new ArrayList<>(List.of(
                new LegendEntry(I18n.t("wifi.radar.legend.connected"),
                        new Look(color(Status.CONNECTED), 3, false, true, false)),
                new LegendEntry(I18n.t("wifi.radar.legend.own"),
                        new Look(color(Status.OWN_NETWORK), 5.5, false, false, false)),
                new LegendEntry(I18n.t("wifi.radar.legend.other"),
                        new Look(color(Status.OTHER), 4, false, false, false)),
                new LegendEntry(I18n.t("wifi.radar.legend.insecure"),
                        new Look(color(Status.OTHER), 5, true, false, false))));
        if (unknownDistance) {
            legend.add(new LegendEntry(I18n.t("wifi.radar.legend.unknown"),
                    new Look(color(Status.OTHER), 4.5, false, false, true)));
        }
        return legend;
    }

    private static Color color(Status status) {
        return switch (status) {
            case CONNECTED -> Color.web("#4ade80");
            case OWN_NETWORK -> Color.web("#60a5fa");
            case OTHER -> Color.web("#94a3b8");
        };
    }
}
