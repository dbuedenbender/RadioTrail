package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.track.ScatterStatistics;

import io.github.dbuedenbender.radiotrail.track.Sample;

import java.util.List;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/**
 * Scatter plot of the positions around the mean, with CEP50 and 2DRMS circle.
 * Only meaningful when stationary.
 */
public final class ScatterPlot extends Pane {

    private static final Color POINT = Color.web("#1976d2");
    private static final Color CEP_COLOR = Color.web(Styles.GOOD);
    private static final Color DRMS_COLOR = Color.web(Styles.WEAK);
    private static final Color GRID = Color.web("#bdbdbd");
    /** Below this, all points count as equal (rounding of the coordinates). */
    private static final double IDENTICAL_M = 0.01;

    private final Canvas canvas = new Canvas();
    private List<Sample> samples = List.of();

    /** Result of the last calculation, NaN if there is too little data. */
    private double cep50 = Double.NaN;
    private double drms2 = Double.NaN;
    private double meanLat = Double.NaN;
    private double meanLon = Double.NaN;

    public ScatterPlot() {
        canvas.setManaged(false);
        getChildren().add(canvas);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
        setMinSize(200, 200);
    }

    public void setSamples(List<Sample> samples) {
        this.samples = List.copyOf(samples);
        redraw();
    }

    public double cep50() { return cep50; }
    public double drms2() { return drms2; }
    public double meanLatitude() { return meanLat; }
    public double meanLongitude() { return meanLon; }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        g.setFont(javafx.scene.text.Font.font(12));
        g.setTextBaseline(VPos.CENTER);

        ScatterStatistics stats = ScatterStatistics.of(samples);
        cep50 = stats.cep50();
        drms2 = stats.drms2();
        meanLat = stats.meanLatitude();
        meanLon = stats.meanLongitude();
        int n = stats.count();
        if (!stats.isValid()) {
            g.setFill(Color.GRAY);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(I18n.t("scatter.tooFew"), w / 2, h / 2);
            return;
        }
        double[] x = stats.east();
        double[] y = stats.north();
        double maxR = stats.maxRadius();

        if (w < 50 || h < 50) {
            return;
        }
        double range = Math.max(1.0, Math.max(drms2 * 1.15, maxR * 1.05));
        double cx = w / 2;
        double cy = h / 2;
        double scale = (Math.min(w, h) / 2 - 24) / range;

        // grid: rings with a round step size
        double step = niceStep(range / 4);
        g.setStroke(GRID);
        g.setLineWidth(1);
        g.setLineDashes();
        g.setFill(Color.GRAY);
        g.setTextAlign(TextAlignment.LEFT);
        for (double ring = step; ring <= range; ring += step) {
            double pr = ring * scale;
            g.strokeOval(cx - pr, cy - pr, 2 * pr, 2 * pr);
            g.fillText(format(ring) + " m", cx + pr * 0.707 + 3, cy - pr * 0.707);
        }
        g.strokeLine(cx - range * scale, cy, cx + range * scale, cy);
        g.strokeLine(cx, cy - range * scale, cx, cy + range * scale);
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(I18n.t("scatter.north"), cx, cy - range * scale - 10);

        // points: older ones paler
        for (int i = 0; i < n; i++) {
            g.setFill(POINT.deriveColor(0, 1, 1, 0.2 + 0.8 * (i + 1) / n));
            g.fillOval(cx + x[i] * scale - 2.5, cy - y[i] * scale - 2.5, 5, 5);
        }

        g.setLineWidth(2);
        g.setLineDashes(6, 4);
        g.setStroke(CEP_COLOR);
        g.strokeOval(cx - cep50 * scale, cy - cep50 * scale, 2 * cep50 * scale, 2 * cep50 * scale);
        g.setStroke(DRMS_COLOR);
        g.strokeOval(cx - drms2 * scale, cy - drms2 * scale, 2 * drms2 * scale, 2 * drms2 * scale);
        g.setLineDashes();

        g.setTextAlign(TextAlignment.LEFT);
        g.setFill(CEP_COLOR);
        g.fillText(I18n.t("scatter.cep", format(cep50)), 8, 14);
        g.setFill(DRMS_COLOR);
        g.fillText(I18n.t("scatter.drms", format(drms2)), 8, 32);
        g.setFill(Color.GRAY);
        g.fillText(I18n.t("scatter.points", Integer.toString(n)), 8, 50);

        if (maxR < IDENTICAL_M) {
            // otherwise the single point in the middle looks as if the measurement points were missing
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(I18n.t("scatter.identical", sources(samples)), cx, cy + Math.min(60, range * scale / 2));
        }
    }

    /** Sources of the measurement points, e.g. "WLAN" or "WLAN, Satellit". */
    static String sources(List<Sample> samples) {
        return samples.stream()
                .map(s -> s.fix().positionSource() == null ? I18n.t("common.unknown") : I18n.t(s.fix().positionSource().label()))
                .distinct().sorted().reduce((a, b) -> a + ", " + b).orElse(I18n.t("common.unknown"));
    }

    private static double niceStep(double raw) {
        double pow10 = Math.pow(10, Math.floor(Math.log10(raw)));
        for (double m : new double[] {1, 2, 5, 10}) {
            if (m * pow10 >= raw) {
                return m * pow10;
            }
        }
        return 10 * pow10;
    }

    private static String format(double meters) {
        return meters < 10 ? I18n.format("%.1f", meters) : I18n.format("%.0f", meters);
    }
}
