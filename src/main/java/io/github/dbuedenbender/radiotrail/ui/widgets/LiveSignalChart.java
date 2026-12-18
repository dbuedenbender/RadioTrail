package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.LiveSignal;

import java.util.List;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/**
 * Live signal of a BLE device: single values as dots in the background, the smoothed curve on top.
 * Drawn on a canvas because the chart is rebuilt several times per second with up to a few thousand points.
 */
public final class LiveSignalChart extends Pane {

    private static final double MIN_DBM = -100;
    private static final double MAX_DBM = -20;
    private static final Color RAW = Color.web("#2563eb", 0.35);
    private static final Color CURVE = Color.web("#16a34a");
    private static final Color GRID = Color.web("#e5e7eb");
    private static final Color AXIS = Color.web("#6b7280");
    private static final double LEFT = 48;
    private static final double RIGHT = 12;
    private static final double TOP = 28;
    private static final double BOTTOM = 40;

    private final Canvas canvas = new Canvas();
    private final double windowSeconds;
    private List<LiveSignal.Point> raw = List.of();
    private List<double[]> curve = List.of();

    public LiveSignalChart(double windowSeconds) {
        this.windowSeconds = windowSeconds;
        canvas.setManaged(false);
        getChildren().add(canvas);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
        setMinSize(200, 160);
    }

    /** @param curve {seconds before now, dBm}; NaN interrupts the curve */
    public void setData(List<LiveSignal.Point> raw, List<double[]> curve) {
        this.raw = List.copyOf(raw);
        List<double[]> copy = new java.util.ArrayList<>(curve.size());
        for (double[] point : curve) {
            copy.add(point.clone());
        }
        this.curve = List.copyOf(copy);
        redraw();
    }

    public void clear() {
        setData(List.of(), List.of());
    }

    private double x(double seconds, double width) {
        return LEFT + (seconds + windowSeconds) / windowSeconds * (width - LEFT - RIGHT);
    }

    private double y(double dbm, double height) {
        double clamped = Math.max(MIN_DBM, Math.min(MAX_DBM, dbm));
        return TOP + (MAX_DBM - clamped) / (MAX_DBM - MIN_DBM) * (height - TOP - BOTTOM);
    }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        if (w < LEFT + RIGHT + 20 || h < TOP + BOTTOM + 20) {
            return;
        }
        drawGrid(g, w, h);

        g.setFill(RAW);
        for (LiveSignal.Point p : raw) {
            g.fillOval(x(p.seconds(), w) - 2.5, y(p.rssi(), h) - 2.5, 5, 5);
        }

        g.setStroke(CURVE);
        g.setLineWidth(2.5);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        boolean drawing = false;
        for (double[] p : curve) {
            if (Double.isNaN(p[1])) {
                if (drawing) {
                    g.stroke();
                }
                drawing = false;
                continue;
            }
            if (!drawing) {
                g.beginPath();
                g.moveTo(x(p[0], w), y(p[1], h));
                drawing = true;
            } else {
                g.lineTo(x(p[0], w), y(p[1], h));
            }
        }
        if (drawing) {
            g.stroke();
        }
        drawLegend(g, w);
    }

    private void drawGrid(GraphicsContext g, double w, double h) {
        g.setFont(Font.font(11));
        g.setLineWidth(1);
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(TextAlignment.RIGHT);
        int dbmLines = (int) Math.round((MAX_DBM - MIN_DBM) / 10);
        for (int i = 0; i <= dbmLines; i++) {
            double dbm = MIN_DBM + i * 10;
            double py = Math.round(y(dbm, h)) + 0.5;
            g.setStroke(GRID);
            g.strokeLine(LEFT, py, w - RIGHT, py);
            g.setFill(AXIS);
            g.fillText(I18n.format("%.0f", dbm), LEFT - 6, py);
        }
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.TOP);
        int secondLines = (int) Math.floor(windowSeconds / 10);
        for (int i = 0; i <= secondLines; i++) {
            double s = -windowSeconds + i * 10;
            double px = Math.round(x(s, w)) + 0.5;
            g.setStroke(GRID);
            g.strokeLine(px, TOP, px, h - BOTTOM);
            g.setFill(AXIS);
            g.fillText(I18n.format("%.0f", s), px, h - BOTTOM + 4);
        }
        g.fillText(I18n.t("chart.seconds"), (LEFT + w - RIGHT) / 2, h - BOTTOM + 20);
        g.setStroke(AXIS);
        g.strokeRect(LEFT + 0.5, TOP + 0.5, w - LEFT - RIGHT - 1, h - TOP - BOTTOM - 1);
    }

    private void drawLegend(GraphicsContext g, double w) {
        g.setFont(Font.font(11));
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(TextAlignment.LEFT);
        double y = TOP / 2;
        String rawText = I18n.t("series.bleRaw");
        String curveText = I18n.t("series.bleSmooth");
        double x = LEFT;
        g.setFill(RAW);
        g.fillOval(x, y - 3, 6, 6);
        g.setFill(AXIS);
        g.fillText(rawText, x + 10, y);
        javafx.scene.text.Text measure = new javafx.scene.text.Text(rawText);
        measure.setFont(g.getFont());
        x += 10 + measure.getLayoutBounds().getWidth() + 16;
        g.setStroke(CURVE);
        g.setLineWidth(2.5);
        g.strokeLine(x, y, x + 16, y);
        g.setFill(AXIS);
        g.fillText(curveText + "  ·  dBm", x + 22, y);
    }
}
