package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;

import java.time.Duration;
import java.time.Instant;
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

/** Signal of the own connection in the last hour in front of named quality zones. */
final class SignalQualityChart extends Pane {

    private static final int MAX_DBM = -30;
    private static final int MIN_DBM = -95;
    /** Upper limits of the zones, best first. */
    private static final int[] ZONES =
            {MAX_DBM, WifiPresenter.VERY_STRONG_SIGNAL_DBM, WifiPresenter.STRONG_SIGNAL_DBM,
                    WifiPresenter.WEAK_SIGNAL_DBM, MIN_DBM};
    private static final int MINUTES = 60;
    /** Longer pauses are gaps, not straight lines. */
    private static final Duration MAX_GAP = Duration.ofSeconds(30);
    private static final Color LINE = Color.web("#1d4ed8");
    private static final Color AXIS = Color.web("#6b7280");
    private static final Color ZONE_NAME = Color.web("#475467");
    private static final double LEFT = 34;
    private static final double RIGHT = 78;
    private static final double TOP = 6;
    private static final double BOTTOM = 36;

    private final Canvas canvas = new Canvas();
    private List<WifiSample> history = List.of();
    private Instant now = Instant.now();

    SignalQualityChart() {
        canvas.setManaged(false);
        getChildren().add(canvas);
        setMinSize(200, 210);
        setPrefHeight(210);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
    }

    /** @param samples oldest first */
    void show(List<WifiSample> samples, Instant time) {
        history = List.copyOf(samples);
        now = time;
        redraw();
    }

    private double x(Instant time) {
        double age = Duration.between(time, now).toMillis() / 60_000.0;
        return LEFT + (1 - age / MINUTES) * (getWidth() - LEFT - RIGHT);
    }

    private double y(double dbm) {
        return TOP + (MAX_DBM - Math.clamp(dbm, MIN_DBM, MAX_DBM)) / (MAX_DBM - MIN_DBM)
                * (getHeight() - TOP - BOTTOM);
    }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        if (w < 120 || h < 100) {
            return;
        }
        drawZones(g, w);
        drawTimes(g, w, h);
        drawLine(g, w, h);
    }

    private void drawZones(GraphicsContext g, double w) {
        g.setFont(Font.font(11));
        g.setTextBaseline(VPos.CENTER);
        for (int i = 0; i < ZONES.length - 1; i++) {
            double top = y(ZONES[i]);
            double bottom = y(ZONES[i + 1]);
            g.setFill(Color.web(Styles.levelColor(i), 0.2));
            g.fillRect(LEFT, top, w - LEFT - RIGHT, bottom - top);
            g.setFill(ZONE_NAME);
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(I18n.t(WifiPresenter.quality(ZONES[i + 1])), w - RIGHT + 7, (top + bottom) / 2);
            g.setFill(AXIS);
            g.setTextAlign(TextAlignment.RIGHT);
            if (i > 0) {
                g.fillText(I18n.format("%d", ZONES[i]), LEFT - 5, top);
            }
        }
    }

    private void drawTimes(GraphicsContext g, double w, double h) {
        g.setFill(AXIS);
        g.setTextBaseline(VPos.TOP);
        g.setTextAlign(TextAlignment.CENTER);
        for (int minute = -MINUTES; minute <= 0; minute += 15) {
            g.fillText(I18n.format("%d", minute), x(now.plusSeconds(minute * 60L)), h - BOTTOM + 4);
        }
        g.fillText(I18n.t("wifi.check.chart.axes"), (LEFT + w - RIGHT) / 2, h - BOTTOM + 19);
    }

    private void drawLine(GraphicsContext g, double w, double h) {
        g.save();
        g.beginPath();
        g.rect(LEFT, TOP, w - LEFT - RIGHT, h - TOP - BOTTOM);
        g.clip();
        g.setStroke(LINE);
        g.setFill(LINE);
        g.setLineWidth(2);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        g.beginPath();
        WifiSample previous = null;
        for (WifiSample sample : history) {
            if (Double.isNaN(sample.rssi())) {
                previous = null;
                continue;
            }
            double px = x(sample.time());
            double py = y(sample.rssi());
            if (previous == null || Duration.between(previous.time(), sample.time()).compareTo(MAX_GAP) > 0) {
                g.moveTo(px, py);
                // a value without neighbours would be invisible as a line
                g.fillOval(px - 1.5, py - 1.5, 3, 3);
            } else {
                g.lineTo(px, py);
            }
            previous = sample;
        }
        g.stroke();
        if (previous != null) {
            g.fillOval(x(previous.time()) - 4, y(previous.rssi()) - 4, 8, 8);
        }
        g.restore();
    }
}
