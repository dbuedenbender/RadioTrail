package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.ui.present.SatellitePresenter;
import io.github.dbuedenbender.radiotrail.gnss.Satellite;
import io.github.dbuedenbender.radiotrail.gnss.SatelliteTracker;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.List;
import java.util.Map;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/**
 * Sky plot: top view of the sky with north at the top. The edge is the horizon, the centre the zenith.
 * Filled dots are used for the position, rings are only visible; the dot size follows the SNR.
 */
public final class SkyPlot extends Region {

    public static final Map<String, Color> COLORS = Map.of(
            Satellite.GPS, Color.web("#2563eb"),
            Satellite.GLONASS, Color.web("#dc2626"),
            Satellite.GALILEO, Color.web("#16a34a"),
            Satellite.BEIDOU, Color.web("#ca8a04"),
            Satellite.QZSS, Color.web("#9333ea"),
            Satellite.SBAS, Color.web("#64748b"),
            Satellite.NAVIC, Color.web("#0891b2"),
            Satellite.OTHER, Color.web("#475569"));
    private static final String[] ORDER = {Satellite.GPS, Satellite.GALILEO, Satellite.GLONASS, Satellite.BEIDOU,
        Satellite.QZSS, Satellite.SBAS, Satellite.NAVIC, Satellite.OTHER};

    private final Canvas canvas = new Canvas();
    private List<Satellite> satellites = List.of();
    private SatelliteTracker.Cell[][] mask;
    /** About 20 s of observation at one-second intervals before a cell is coloured. */
    private static final int MASK_MIN_OBSERVATIONS = 20;

    public SkyPlot() {
        getChildren().add(canvas);
        setMinSize(220, 220);
        widthProperty().addListener(o -> draw());
        heightProperty().addListener(o -> draw());
    }

    public void show(List<Satellite> list) {
        satellites = List.copyOf(list);
        draw();
    }

    /** Shadowing profile behind the satellites; null hides it. */
    public void showMask(SatelliteTracker.Cell[][] cells) {
        if (cells == null) {
            mask = null;
        } else {
            mask = new SatelliteTracker.Cell[cells.length][];
            for (int i = 0; i < cells.length; i++) {
                mask[i] = cells[i].clone();
            }
        }
        draw();
    }

    /** Colours sky cells with enough observations: red = never received, yellow = partly, green = mostly. */
    private void drawMask(GraphicsContext g, double cx, double cy, double r) {
        for (int a = 0; a < mask.length; a++) {
            for (int e = 0; e < mask[a].length; e++) {
                SatelliteTracker.Cell cell = mask[a][e];
                if (cell.observed() < MASK_MIN_OBSERVATIONS) {
                    continue;
                }
                double share = cell.share();
                g.setFill(share < 0.1 ? Color.web("#dc2626", 0.28) : share < 0.5 ? Color.web("#f59e0b", 0.26)
                        : Color.web("#16a34a", 0.16));
                double outer = r * (90 - e * SatelliteTracker.ELEVATION_STEP) / 90.0;
                double inner = r * (90 - (e + 1) * SatelliteTracker.ELEVATION_STEP) / 90.0;
                // canvas angles run counter-clockwise from east, azimuth clockwise from north
                double start = 90 - a * SatelliteTracker.AZIMUTH_STEP;
                g.beginPath();
                g.arc(cx, cy, outer, outer, start, -SatelliteTracker.AZIMUTH_STEP);
                g.arc(cx, cy, inner, inner, start - SatelliteTracker.AZIMUTH_STEP, SatelliteTracker.AZIMUTH_STEP);
                g.closePath();
                g.fill();
            }
        }
    }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        draw();
    }

    private void draw() {
        double w = getWidth();
        double h = getHeight();
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        double legendHeight = 24;
        double r = Math.max(10, Math.min(w, h - legendHeight) / 2 - 22);
        double cx = w / 2;
        double cy = (h - legendHeight) / 2;

        g.setFill(Color.web("#f8fafc"));
        g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
        if (mask != null) {
            drawMask(g, cx, cy, r);
        }
        g.setStroke(Color.web("#cbd5e1"));
        g.setLineWidth(1);
        for (int elevation : new int[] {0, 30, 60}) {
            double rr = r * (90 - elevation) / 90.0;
            g.strokeOval(cx - rr, cy - rr, 2 * rr, 2 * rr);
        }
        g.strokeLine(cx - r, cy, cx + r, cy);
        g.strokeLine(cx, cy - r, cx, cy + r);

        g.setFill(Color.web("#94a3b8"));
        g.setFont(Font.font(10));
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.BOTTOM);
        g.fillText("30°", cx + 3, cy - r * 60 / 90.0);
        g.fillText("60°", cx + 3, cy - r * 30 / 90.0);

        g.setFill(Color.web("#334155"));
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(I18n.t("dir.0"), cx, cy - r - 11);
        g.fillText(I18n.t("dir.2"), cx + r + 12, cy);
        g.fillText(I18n.t("dir.4"), cx, cy + r + 11);
        g.fillText(I18n.t("dir.6"), cx - r - 12, cy);

        g.setFont(Font.font(10));
        for (Satellite s : satellites) {
            if (!s.hasPosition()) {
                continue;
            }
            double rr = r * (90 - s.elevation()) / 90.0;
            double a = Math.toRadians(s.azimuth());
            double x = cx + rr * Math.sin(a);
            double y = cy - rr * Math.cos(a);
            double size = 4 + Math.min(1, s.snr() / 50.0) * 6;
            Color color = COLORS.getOrDefault(s.constellation(), Color.GRAY);
            if (s.used()) {
                g.setFill(color);
                g.fillOval(x - size, y - size, 2 * size, 2 * size);
            } else {
                g.setStroke(s.snr() > 0 ? color : color.deriveColor(0, 0.4, 1.3, 0.7));
                g.setLineWidth(2);
                g.strokeOval(x - size, y - size, 2 * size, 2 * size);
            }
            g.setFill(Color.web("#0f172a"));
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(SatellitePresenter.shortName(s), x + size + 2, y);
        }

        // legend of the systems present
        double lx = 8;
        double ly = h - legendHeight / 2;
        g.setFont(Font.font(11));
        g.setTextAlign(TextAlignment.LEFT);
        for (String c : ORDER) {
            if (satellites.stream().noneMatch(s -> s.constellation().equals(c))) {
                continue;
            }
            g.setFill(COLORS.get(c));
            g.fillOval(lx, ly - 5, 10, 10);
            g.setFill(Color.web("#334155"));
            String label = Satellite.OTHER.equals(c) ? I18n.t("gnss.constellation.other") : c;
            g.fillText(label, lx + 14, ly);
            lx += 22 + label.length() * 6.5;
        }
    }
}
